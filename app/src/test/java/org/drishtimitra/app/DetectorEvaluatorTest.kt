package org.drishtimitra.app

import android.graphics.Bitmap
import org.drishtimitra.app.domain.DetectedObject
import org.drishtimitra.app.domain.Direction
import org.drishtimitra.app.domain.DistanceBand
import org.drishtimitra.app.domain.NormalizedBox
import org.drishtimitra.app.domain.ObjectKind
import org.drishtimitra.app.vision.Detector
import org.drishtimitra.app.vision.DetectorEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DetectorEvaluatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun writeTestPng(file: File, color: Int) {
        file.parentFile?.mkdirs()
        val bmp = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply {
            eraseColor(color)
        }
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
    }

    @Test
    fun `empty folder reports zero evaluated images and no synthetic numbers`() {
        val emptyDir = tempFolder.newFolder("empty_eval")
        val detector = object : Detector {
            override val modelId = "test_model"
            override val modelDescription = "Test Detector"
            override val assetPath = "none"
            override fun detect(bitmap: Bitmap): List<DetectedObject> = emptyList()
            override fun close() = Unit
        }

        val evaluator = DetectorEvaluator()
        val report = evaluator.evaluateFolder(emptyDir, detector)

        assertEquals(0, report.evaluatedImages)
        assertEquals(0.0, report.averageLatencyMs, 0.001)
        assertTrue(report.perClass.isEmpty())
        assertNull(report.microPrecision)
        assertNull(report.microRecall)
    }

    @Test
    fun `evaluator computes real per-class precision recall and latency from labelled folder`() {
        val root = tempFolder.newFolder("labelled_eval")
        val img1 = File(root, "img1.png")
        val img2 = File(root, "img2.png")
        writeTestPng(img1, 0xFF112233.toInt())
        writeTestPng(img2, 0xFF445566.toInt())

        // annotations.csv with normalized boxes:
        // img1 has 1 chair [0.2, 0.3, 0.6, 0.8] and 1 person [0.1, 0.1, 0.4, 0.9]
        // img2 has 1 chair [0.3, 0.4, 0.7, 0.9]
        File(root, "annotations.csv").writeText(
            """
            filename,label,left,top,right,bottom
            img1.png,chair,0.20,0.30,0.60,0.80
            img1.png,person,0.10,0.10,0.40,0.90
            img2.png,chair,0.30,0.40,0.70,0.90
            """.trimIndent()
        )

        var callIndex = 0
        var fakeClockNs = 1_000_000_000L

        val detector = object : Detector {
            override val modelId = "eval_test_detector"
            override val modelDescription = "Eval Test Detector"
            override val assetPath = "none"

            override fun detect(bitmap: Bitmap): List<DetectedObject> {
                callIndex++
                return if (callIndex == 1) {
                    // Advance clock by 20 ms for img1
                    fakeClockNs += 20_000_000L
                    // Predict matching chair (TP), miss person (FN)
                    listOf(
                        DetectedObject(
                            kind = ObjectKind.CHAIR,
                            confidence = 0.85f,
                            box = NormalizedBox(0.22f, 0.32f, 0.58f, 0.78f),
                            direction = Direction.AHEAD,
                            distance = DistanceBand.CLOSE,
                            isPathObstacle = true
                        )
                    )
                } else {
                    // Advance clock by 40 ms for img2
                    fakeClockNs += 40_000_000L
                    // Predict matching chair (TP) + extra false positive chair (FP)
                    listOf(
                        DetectedObject(
                            kind = ObjectKind.CHAIR,
                            confidence = 0.90f,
                            box = NormalizedBox(0.30f, 0.40f, 0.70f, 0.90f),
                            direction = Direction.AHEAD,
                            distance = DistanceBand.CLOSE,
                            isPathObstacle = true
                        ),
                        DetectedObject(
                            kind = ObjectKind.CHAIR,
                            confidence = 0.50f,
                            box = NormalizedBox(0.01f, 0.01f, 0.15f, 0.20f),
                            direction = Direction.LEFT,
                            distance = DistanceBand.FAR,
                            isPathObstacle = false
                        )
                    )
                }
            }

            override fun close() = Unit
        }

        val evaluator = DetectorEvaluator(clockNs = { fakeClockNs })
        val report = evaluator.evaluateFolder(root, detector)

        assertEquals(2, report.evaluatedImages)
        assertEquals(30.0, report.averageLatencyMs, 0.1)
        assertEquals(20L, report.minLatencyMs)
        assertEquals(40L, report.maxLatencyMs)

        // Chair: 2 TP, 1 FP, 0 FN -> Precision = 2/3, Recall = 2/2 = 1.0
        val chairMetrics = report.perClass[ObjectKind.CHAIR]
        assertNotNull(chairMetrics)
        assertEquals(2, chairMetrics!!.truePositives)
        assertEquals(1, chairMetrics.falsePositives)
        assertEquals(0, chairMetrics.falseNegatives)
        assertEquals(2.0 / 3.0, chairMetrics.precision!!, 0.001)
        assertEquals(1.0, chairMetrics.recall!!, 0.001)

        // Person: 0 TP, 0 FP, 1 FN -> Precision = null (0 predictions), Recall = 0.0
        val personMetrics = report.perClass[ObjectKind.PERSON]
        assertNotNull(personMetrics)
        assertEquals(0, personMetrics!!.truePositives)
        assertEquals(0, personMetrics.falsePositives)
        assertEquals(1, personMetrics.falseNegatives)
        assertNull(personMetrics.precision)
        assertEquals(0.0, personMetrics.recall!!, 0.001)
    }

    @Test
    fun `evaluator computes distance band exact and within one accuracy and exports clean json`() {
        val root = tempFolder.newFolder("distance_eval")
        val imgExact = File(root, "exact.png")
        val imgOffByOne = File(root, "off1.png")
        val imgOffByTwo = File(root, "off2.png")
        writeTestPng(imgExact, 0xFF101010.toInt())
        writeTestPng(imgOffByOne, 0xFF202020.toInt())
        writeTestPng(imgOffByTwo, 0xFF303030.toInt())

        File(root, "annotations.csv").writeText(
            """
            filename,label,left,top,right,bottom,distance_band
            exact.png,chair,0.20,0.30,0.60,0.80,CLOSE
            off1.png,chair,0.20,0.30,0.60,0.80,VERY_CLOSE
            off2.png,chair,0.20,0.30,0.60,0.80,FAR
            """.trimIndent()
        )

        var idx = 0
        val detector = object : Detector {
            override val modelId = "dist_model"
            override val modelDescription = "Distance Test Model"
            override val assetPath = "none"
            override fun detect(bitmap: Bitmap): List<DetectedObject> {
                val predictedBand = when (idx++) {
                    0 -> DistanceBand.CLOSE       // exact + within 1
                    1 -> DistanceBand.CLOSE       // off by 1 urgency band -> within 1 only
                    else -> DistanceBand.VERY_CLOSE // off by 3 urgency bands -> miss both
                }
                return listOf(
                    DetectedObject(
                        kind = ObjectKind.CHAIR,
                        confidence = 0.9f,
                        box = NormalizedBox(0.20f, 0.30f, 0.60f, 0.80f),
                        direction = Direction.AHEAD,
                        distance = predictedBand,
                        isPathObstacle = true
                    )
                )
            }
            override fun close() = Unit
        }

        val evaluator = DetectorEvaluator()
        val report = evaluator.evaluateFolder(root, detector)

        assertEquals(3, report.distanceBandEvaluated)
        assertEquals(1, report.distanceBandExactMatches)
        assertEquals(2, report.distanceBandWithinOneMatches)
        assertEquals(1.0 / 3.0, report.distanceBandExactAccuracy!!, 0.001)
        assertEquals(2.0 / 3.0, report.distanceBandWithinOneAccuracy!!, 0.001)

        val jsonStr = DetectorEvaluator.exportReportsToJson(
            reports = listOf(report),
            deviceManufacturer = "TestOEM",
            deviceModel = "PhoneX",
            androidRelease = "15",
            sdkInt = 35
        )
        val parsed = org.json.JSONObject(jsonStr)
        assertEquals("PhoneX", parsed.getString("deviceModel"))
        assertEquals("15", parsed.getString("androidRelease"))
        val arr = parsed.getJSONArray("reports")
        assertEquals(1, arr.length())
        assertEquals(3, arr.getJSONObject(0).getInt("distanceBandEvaluated"))
        assertEquals(1, arr.getJSONObject(0).getInt("distanceBandExactMatches"))
        assertEquals(2, arr.getJSONObject(0).getInt("distanceBandWithinOneMatches"))
    }

    @Test
    fun `sidecar folder format parses normalized boxes and distance band`() {
        val root = tempFolder.newFolder("sidecar_eval")
        val chairDir = File(root, "chair").apply { mkdirs() }
        writeTestPng(File(chairDir, "scene1.png"), 0xFF0000FF.toInt())
        File(chairDir, "scene1.txt").writeText("chair 0.1 0.2 0.8 0.9 VERY_CLOSE\n")

        val evaluator = DetectorEvaluator()
        val samples = evaluator.loadSamplesFromFolder(root)
        assertEquals(1, samples.size)
        assertEquals(1, samples[0].groundTruth.size)
        assertEquals(ObjectKind.CHAIR, samples[0].groundTruth[0].kind)
        assertEquals(DistanceBand.VERY_CLOSE, samples[0].groundTruth[0].expectedDistance)
    }

    private fun assertTrue(condition: Boolean) = org.junit.Assert.assertTrue(condition)
}
