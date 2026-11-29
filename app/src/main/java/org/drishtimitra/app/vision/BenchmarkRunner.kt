package org.drishtimitra.app.vision

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

data class DetectorBenchmarkMetrics(
    val modelId: String,
    val modelDescription: String,
    val framesTarget: Int,
    val framesMeasured: Int,
    val averageLatencyMs: Double,
    val p95LatencyMs: Double,
    val minLatencyMs: Long,
    val maxLatencyMs: Long,
    val effectiveFps: Double,
    val startHeapMb: Long,
    val peakHeapMb: Long,
    val peakNativeMb: Long,
    val startThermalStatus: String,
    val endThermalStatus: String,
    val startBatteryTempC: Float?,
    val endBatteryTempC: Float?
) {
    val temperatureDeltaC: Float?
        get() = if (startBatteryTempC != null && endBatteryTempC != null) {
            endBatteryTempC - startBatteryTempC
        } else {
            null
        }
}

data class SoakRunMetrics(
    val runLabel: String,
    val targetDurationSec: Long,
    val elapsedDurationSec: Long,
    val framesProcessed: Int,
    val errorCount: Int,
    val startBatteryPct: Int?,
    val endBatteryPct: Int?,
    val startMemoryMb: Long,
    val peakMemoryMb: Long,
    val endMemoryMb: Long,
    val startThermalStatus: String,
    val endThermalStatus: String,
    val startBatteryTempC: Float?,
    val endBatteryTempC: Float?,
    val mainThreadStallsOver500Ms: Int
) {
    val batteryDropPct: Int?
        get() = if (startBatteryPct != null && endBatteryPct != null) {
            startBatteryPct - endBatteryPct
        } else {
            null
        }

    val memoryGrowthMb: Long
        get() = endMemoryMb - startMemoryMb
}

data class DeviceBenchmarkBundle(
    val deviceManufacturer: String = Build.MANUFACTURER.orEmpty(),
    val deviceModel: String = Build.MODEL.orEmpty(),
    val androidVersion: String = Build.VERSION.RELEASE.orEmpty(),
    val sdkInt: Int = Build.VERSION.SDK_INT,
    val detectorResults: List<DetectorBenchmarkMetrics> = emptyList(),
    val soakResults: List<SoakRunMetrics> = emptyList(),
    val generatedAtEpochMs: Long = System.currentTimeMillis()
)

data class DeviceTelemetrySnapshot(
    val batteryPct: Int?,
    val batteryTempC: Float?,
    val thermalStatus: String,
    val usedHeapMb: Long,
    val nativeHeapMb: Long
)

object BenchmarkRunner {

    const val DEFAULT_DETECTOR_FRAMES = 300
    const val SOAK_10_MIN_SECONDS = 600L
    const val SOAK_30_MIN_SECONDS = 1_800L

    fun captureTelemetry(context: Context): DeviceTelemetrySnapshot {
        var batteryPct: Int? = null
        var batteryTempC: Float? = null
        try {
            val bm = context.getSystemService(BatteryManager::class.java)
            val cap = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (cap != null && cap in 0..100) {
                batteryPct = cap
            }
            val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (sticky != null) {
                val level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                if (batteryPct == null && level >= 0 && scale > 0) {
                    batteryPct = (level * 100) / scale
                }
                val tenthsC = sticky.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                if (tenthsC != Int.MIN_VALUE && tenthsC > -400 && tenthsC < 1500) {
                    batteryTempC = tenthsC / 10f
                }
            }
        } catch (_: Throwable) {
        }

        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val pm = context.getSystemService(PowerManager::class.java)
                pm?.let { SceneDiagnosticsCollector.thermalStatusToString(it.currentThermalStatus) }
                    ?: "UNAVAILABLE"
            }.getOrDefault("UNAVAILABLE")
        } else {
            "API_${Build.VERSION.SDK_INT}_NO_THERMAL_API"
        }

        val rt = Runtime.getRuntime()
        val usedHeapMb = ((rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)) / (1024L * 1024L)
        val nativeHeapMb = (Debug.getNativeHeapAllocatedSize().coerceAtLeast(0L)) / (1024L * 1024L)

        return DeviceTelemetrySnapshot(
            batteryPct = batteryPct,
            batteryTempC = batteryTempC,
            thermalStatus = thermal,
            usedHeapMb = usedHeapMb,
            nativeHeapMb = nativeHeapMb
        )
    }

    /**
     * Pure computation helper for computing N-frame detector benchmark statistics
     * from genuinely recorded frame latencies (ms) and telemetry snapshots.
     */
    fun summarizeDetectorRun(
        modelId: String,
        modelDescription: String,
        framesTarget: Int,
        latenciesMs: List<Long>,
        totalWallElapsedNs: Long,
        startTelemetry: DeviceTelemetrySnapshot,
        endTelemetry: DeviceTelemetrySnapshot,
        peakHeapMb: Long,
        peakNativeMb: Long
    ): DetectorBenchmarkMetrics {
        if (latenciesMs.isEmpty()) {
            return DetectorBenchmarkMetrics(
                modelId = modelId,
                modelDescription = modelDescription,
                framesTarget = framesTarget,
                framesMeasured = 0,
                averageLatencyMs = 0.0,
                p95LatencyMs = 0.0,
                minLatencyMs = 0L,
                maxLatencyMs = 0L,
                effectiveFps = 0.0,
                startHeapMb = startTelemetry.usedHeapMb,
                peakHeapMb = max(startTelemetry.usedHeapMb, peakHeapMb),
                peakNativeMb = max(startTelemetry.nativeHeapMb, peakNativeMb),
                startThermalStatus = startTelemetry.thermalStatus,
                endThermalStatus = endTelemetry.thermalStatus,
                startBatteryTempC = startTelemetry.batteryTempC,
                endBatteryTempC = endTelemetry.batteryTempC
            )
        }
        val sorted = latenciesMs.sorted()
        val avg = sorted.average()
        val p95Index = (ceil(sorted.size * 0.95).toInt() - 1).coerceIn(0, sorted.lastIndex)
        val p95 = sorted[p95Index].toDouble()
        val elapsedSec = max(0.001, totalWallElapsedNs / 1_000_000_000.0)
        val effectiveFps = sorted.size.toDouble() / elapsedSec

        return DetectorBenchmarkMetrics(
            modelId = modelId,
            modelDescription = modelDescription,
            framesTarget = framesTarget,
            framesMeasured = sorted.size,
            averageLatencyMs = avg,
            p95LatencyMs = p95,
            minLatencyMs = sorted.first(),
            maxLatencyMs = sorted.last(),
            effectiveFps = effectiveFps,
            startHeapMb = startTelemetry.usedHeapMb,
            peakHeapMb = max(startTelemetry.usedHeapMb, max(endTelemetry.usedHeapMb, peakHeapMb)),
            peakNativeMb = max(startTelemetry.nativeHeapMb, max(endTelemetry.nativeHeapMb, peakNativeMb)),
            startThermalStatus = startTelemetry.thermalStatus,
            endThermalStatus = endTelemetry.thermalStatus,
            startBatteryTempC = startTelemetry.batteryTempC,
            endBatteryTempC = endTelemetry.batteryTempC
        )
    }

    fun exportToJson(bundle: DeviceBenchmarkBundle): String {
        val root = JSONObject().apply {
            put("deviceManufacturer", bundle.deviceManufacturer)
            put("deviceModel", bundle.deviceModel)
            put("androidVersion", bundle.androidVersion)
            put("sdkInt", bundle.sdkInt)
            put("generatedAtEpochMs", bundle.generatedAtEpochMs)
        }

        val detArr = JSONArray()
        for (d in bundle.detectorResults) {
            detArr.put(JSONObject().apply {
                put("modelId", d.modelId)
                put("modelDescription", d.modelDescription)
                put("framesTarget", d.framesTarget)
                put("framesMeasured", d.framesMeasured)
                put("averageLatencyMs", d.averageLatencyMs)
                put("p95LatencyMs", d.p95LatencyMs)
                put("minLatencyMs", d.minLatencyMs)
                put("maxLatencyMs", d.maxLatencyMs)
                put("effectiveFps", d.effectiveFps)
                put("startHeapMb", d.startHeapMb)
                put("peakHeapMb", d.peakHeapMb)
                put("peakNativeMb", d.peakNativeMb)
                put("startThermalStatus", d.startThermalStatus)
                put("endThermalStatus", d.endThermalStatus)
                put("startBatteryTempC", d.startBatteryTempC ?: JSONObject.NULL)
                put("endBatteryTempC", d.endBatteryTempC ?: JSONObject.NULL)
                put("temperatureDeltaC", d.temperatureDeltaC ?: JSONObject.NULL)
            })
        }
        root.put("detectorBenchmarks", detArr)

        val soakArr = JSONArray()
        for (s in bundle.soakResults) {
            soakArr.put(JSONObject().apply {
                put("runLabel", s.runLabel)
                put("targetDurationSec", s.targetDurationSec)
                put("elapsedDurationSec", s.elapsedDurationSec)
                put("framesProcessed", s.framesProcessed)
                put("errorCount", s.errorCount)
                put("startBatteryPct", s.startBatteryPct ?: JSONObject.NULL)
                put("endBatteryPct", s.endBatteryPct ?: JSONObject.NULL)
                put("batteryDropPct", s.batteryDropPct ?: JSONObject.NULL)
                put("startMemoryMb", s.startMemoryMb)
                put("peakMemoryMb", s.peakMemoryMb)
                put("endMemoryMb", s.endMemoryMb)
                put("memoryGrowthMb", s.memoryGrowthMb)
                put("startThermalStatus", s.startThermalStatus)
                put("endThermalStatus", s.endThermalStatus)
                put("startBatteryTempC", s.startBatteryTempC ?: JSONObject.NULL)
                put("endBatteryTempC", s.endBatteryTempC ?: JSONObject.NULL)
                put("mainThreadStallsOver500Ms", s.mainThreadStallsOver500Ms)
            })
        }
        root.put("soakRuns", soakArr)
        return root.toString(2)
    }

    fun formatReadableTable(bundle: DeviceBenchmarkBundle): String = buildString {
        appendLine("Device: ${bundle.deviceManufacturer} ${bundle.deviceModel}")
        appendLine("Android: ${bundle.androidVersion} (API ${bundle.sdkInt})")
        appendLine()
        appendLine("=== DETECTOR BENCHMARKS ===")
        if (bundle.detectorResults.isEmpty()) {
            appendLine("(No detector benchmark recorded yet)")
        } else {
            appendLine("Model | Frames | Avg(ms) | p95(ms) | FPS | PeakRAM(MB) | TempDelta | Thermal")
            for (d in bundle.detectorResults) {
                val tempStr = d.temperatureDeltaC?.let { String.format(Locale.US, "%+.1fC", it) } ?: "N/A"
                appendLine(
                    String.format(
                        Locale.US,
                        "%s | %d/%d | %.1f | %.1f | %.1f | %d (nat:%d) | %s | %s->%s",
                        d.modelId,
                        d.framesMeasured,
                        d.framesTarget,
                        d.averageLatencyMs,
                        d.p95LatencyMs,
                        d.effectiveFps,
                        d.peakHeapMb,
                        d.peakNativeMb,
                        tempStr,
                        d.startThermalStatus,
                        d.endThermalStatus
                    )
                )
            }
        }
        appendLine()
        appendLine("=== SOAK / STRESS RUNS ===")
        if (bundle.soakResults.isEmpty()) {
            appendLine("(No soak run recorded yet)")
        } else {
            appendLine("Run | Elapsed | Frames | Err | BattDrop | MemStart->Peak->End | Stalls>500ms | Thermal")
            for (s in bundle.soakResults) {
                val battStr = s.batteryDropPct?.let { "$it% (${s.startBatteryPct}%->${s.endBatteryPct}%)" } ?: "N/A"
                appendLine(
                    "${s.runLabel} | ${s.elapsedDurationSec}s/${s.targetDurationSec}s | ${s.framesProcessed} | " +
                        "${s.errorCount} | $battStr | ${s.startMemoryMb}->${s.peakMemoryMb}->${s.endMemoryMb}MB | " +
                        "${s.mainThreadStallsOver500Ms} | ${s.startThermalStatus}->${s.endThermalStatus}"
                )
            }
        }
    }

    fun writeBundleFiles(context: Context, bundle: DeviceBenchmarkBundle): Pair<File, File> {
        val dir = context.getExternalFilesDir("benchmarks")
            ?: File(context.filesDir, "benchmarks")
        if (!dir.exists()) dir.mkdirs()
        val stamp = bundle.generatedAtEpochMs
        val jsonFile = File(dir, "benchmark_$stamp.json")
        val tableFile = File(dir, "benchmark_$stamp.txt")
        jsonFile.writeText(exportToJson(bundle), Charsets.UTF_8)
        tableFile.writeText(formatReadableTable(bundle), Charsets.UTF_8)
        return jsonFile to tableFile
    }
}
