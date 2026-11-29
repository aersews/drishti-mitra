#!/usr/bin/env python3
"""
Drishti Mitra QA Evaluation & Benchmark Report Generator.

Zero synthetic numbers: validates user-supplied Indian indoor/outdoor labelled
evaluation folders and converts exported on-device `eval_report_*.json` and
`benchmark_*.json` files into Markdown tables for release reporting.
"""

from __future__ import annotations

import argparse
import csv
import json
import sys
from collections import Counter
from pathlib import Path
from typing import Any

IMAGE_EXTENSIONS = {".jpg", ".jpeg", ".png", ".webp", ".bmp"}

VALID_CLASSES = {
    "person", "chair", "table", "bed", "couch", "tv", "door", "stairs",
    "bicycle", "motorcycle", "car", "bus", "auto_rickshaw", "truck", "dog",
    "cow", "bottle", "cup", "backpack", "umbrella", "handbag", "suitcase",
    "potted_plant", "traffic_light", "stop_sign", "pole", "bench", "unknown",
}

CLASS_ALIASES = {
    "sofa": "couch",
    "dining table": "table",
    "motorbike": "motorcycle",
    "autorickshaw": "auto_rickshaw",
    "auto": "auto_rickshaw",
    "rickshaw": "auto_rickshaw",
    "potted plant": "potted_plant",
    "traffic light": "traffic_light",
    "stop sign": "stop_sign",
    "ladder": "stairs",
    "step": "stairs",
}

VALID_DISTANCE_BANDS = {
    "very_close", "very close", "0.5m", "1m", "0.5", "1",
    "near", "2m", "2",
    "medium", "mid", "4m", "3m", "4", "3",
    "far", "6m", "5m", "6", "5",
}


def normalize_class(raw: str) -> str | None:
    key = raw.strip().lower().replace("-", "_")
    key = CLASS_ALIASES.get(key, key).replace(" ", "_")
    return key if key in VALID_CLASSES else None


def normalize_distance_band(raw: str) -> str | None:
    key = raw.strip().lower()
    if not key:
        return None
    if key in VALID_DISTANCE_BANDS:
        return key
    return None


def validate_box(coords: list[str]) -> list[str]:
    errors: list[str] = []
    try:
        l, t, r, b = [float(x) for x in coords]
    except ValueError:
        return [f"non-numeric bbox coordinates: {coords}"]
    for val, name in ((l, "left"), (t, "top"), (r, "right"), (b, "bottom")):
        if not (0.0 <= val <= 1.0):
            errors.append(f"{name}={val} outside [0.0, 1.0]")
    if r <= l or b <= t:
        errors.append(f"degenerate bbox ({l}, {t}, {r}, {b})")
    return errors


def validate_dataset(dataset_dir: Path) -> tuple[bool, str]:
    if not dataset_dir.is_dir():
        return False, f"ERROR: Dataset directory does not exist: {dataset_dir}"

    csv_path = dataset_dir / "annotations.csv"
    class_counts: Counter[str] = Counter()
    distance_counts: Counter[str] = Counter()
    errors: list[str] = []
    images_seen: set[str] = set()

    if csv_path.is_file():
        with csv_path.open("r", encoding="utf-8") as f:
            reader = csv.reader(f)
            for line_no, raw_row in enumerate(reader, start=1):
                row = [c.strip() for c in raw_row]
                if not row or row[0].startswith("#"):
                    continue
                if row[0].lower() in {"filename", "image"}:
                    continue
                if len(row) < 2:
                    errors.append(f"annotations.csv:{line_no}: expected at least 2 columns")
                    continue
                rel_img = row[0]
                img_file = dataset_dir / rel_img
                if not img_file.is_file():
                    errors.append(f"annotations.csv:{line_no}: missing image '{rel_img}'")
                else:
                    images_seen.add(rel_img)
                cls = normalize_class(row[1])
                if cls is None:
                    errors.append(f"annotations.csv:{line_no}: unknown class '{row[1]}'")
                else:
                    class_counts[cls] += 1
                if len(row) >= 6:
                    for err in validate_box(row[2:6]):
                        errors.append(f"annotations.csv:{line_no}: {err}")
                if len(row) >= 7 and row[6]:
                    band = normalize_distance_band(row[6])
                    if band is None:
                        errors.append(f"annotations.csv:{line_no}: invalid distance_band '{row[6]}'")
                    else:
                        distance_counts[band] += 1
                elif len(row) == 3 and row[2]:
                    band = normalize_distance_band(row[2])
                    if band is None:
                        errors.append(f"annotations.csv:{line_no}: invalid distance_band '{row[2]}'")
                    else:
                        distance_counts[band] += 1
    else:
        for subdir in sorted(p for p in dataset_dir.iterdir() if p.is_dir()):
            cls = normalize_class(subdir.name)
            if cls is None:
                continue
            for img in sorted(p for p in subdir.iterdir() if p.is_file() and p.suffix.lower() in IMAGE_EXTENSIONS):
                rel = f"{subdir.name}/{img.name}"
                images_seen.add(rel)
                sidecar = img.with_suffix(".txt")
                if not sidecar.is_file():
                    class_counts[cls] += 1
                    continue
                with sidecar.open("r", encoding="utf-8") as sf:
                    for s_line_no, raw in enumerate(sf, start=1):
                        s = raw.strip()
                        if not s or s.startswith("#"):
                            continue
                        toks = s.split()
                        if len(toks) >= 6:
                            sc_cls = normalize_class(toks[0]) or cls
                            class_counts[sc_cls] += 1
                            for err in validate_box(toks[1:5]):
                                errors.append(f"{sidecar.name}:{s_line_no}: {err}")
                            band = normalize_distance_band(toks[5])
                            if band is None:
                                errors.append(f"{sidecar.name}:{s_line_no}: invalid distance_band '{toks[5]}'")
                            else:
                                distance_counts[band] += 1
                        elif len(toks) == 5:
                            sc_cls = normalize_class(toks[0])
                            if sc_cls is not None:
                                class_counts[sc_cls] += 1
                                for err in validate_box(toks[1:5]):
                                    errors.append(f"{sidecar.name}:{s_line_no}: {err}")
                            else:
                                class_counts[cls] += 1
                                for err in validate_box(toks[0:4]):
                                    errors.append(f"{sidecar.name}:{s_line_no}: {err}")
                                band = normalize_distance_band(toks[4])
                                if band is None:
                                    errors.append(f"{sidecar.name}:{s_line_no}: invalid distance_band '{toks[4]}'")
                                else:
                                    distance_counts[band] += 1
                        else:
                            errors.append(f"{sidecar.name}:{s_line_no}: expected 5 or 6 tokens, got {len(toks)}")

    lines = [
        f"Dataset path: {dataset_dir}",
        f"Images found: {len(images_seen)}",
        f"Total ground-truth objects: {sum(class_counts.values())}",
        f"Objects with distance_band labels: {sum(distance_counts.values())}",
        f"Classes breakdown: {dict(sorted(class_counts.items()))}",
        f"Validation errors: {len(errors)}",
    ]
    if errors:
        lines.append("First errors:")
        lines.extend(f"  - {e}" for e in errors[:20])
    ok = len(images_seen) > 0 and len(errors) == 0
    return ok, "\n".join(lines)


def format_eval_markdown(payload: dict[str, Any]) -> str:
    reports = payload.get("reports", [])
    out: list[str] = ["# On-Device Detector Evaluation Report", ""]
    if not reports:
        out.append("No evaluation reports present in JSON.")
        return "\n".join(out)

    out.append("## Summary Across Models")
    out.append("")
    out.append("| Model | Dataset | Images | Avg Latency (ms) | Min/Max (ms) | Dist Exact Acc | Dist ±1 Band Acc |")
    out.append("|---|---|---:|---:|---:|---:|---:|")
    for rep in reports:
        dist_eval = rep.get("distanceBandEvaluated", 0)
        if dist_eval > 0:
            exact_str = f"{rep.get('distanceBandExactAccuracy', 0.0) * 100:.1f}% ({rep.get('distanceBandExactMatches', 0)}/{dist_eval})"
            within_str = f"{rep.get('distanceBandWithinOneAccuracy', 0.0) * 100:.1f}% ({rep.get('distanceBandWithinOneMatches', 0)}/{dist_eval})"
        else:
            exact_str = "N/A (0 labelled)"
            within_str = "N/A (0 labelled)"
        out.append(
            f"| {rep.get('modelId', 'unknown')} | `{rep.get('datasetPath', '')}` | "
            f"{rep.get('evaluatedImages', 0)} | {rep.get('averageLatencyMs', 0.0):.1f} | "
            f"{rep.get('minLatencyMs', 0)}/{rep.get('maxLatencyMs', 0)} | {exact_str} | {within_str} |"
        )
    out.append("")

    for rep in reports:
        out.append(f"## Per-Class Precision & Recall: {rep.get('modelId', 'unknown')}")
        out.append("")
        per_class = rep.get("perClass", [])
        if not per_class:
            out.append("_No ground-truth class annotations evaluated in this run._")
            out.append("")
            continue
        out.append("| Class | TP | FP | FN | Precision | Recall |")
        out.append("|---|---:|---:|---:|---:|---:|")
        for c in per_class:
            out.append(
                f"| {c.get('class', '')} | {c.get('tp', 0)} | {c.get('fp', 0)} | {c.get('fn', 0)} | "
                f"{c.get('precision', 0.0) * 100:.1f}% | {c.get('recall', 0.0) * 100:.1f}% |"
            )
        out.append("")
    return "\n".join(out)


def format_benchmark_markdown(payload: dict[str, Any]) -> str:
    dev = f"{payload.get('deviceManufacturer', '')} {payload.get('deviceModel', '')}".strip()
    android_ver = f"Android {payload.get('androidVersion', '')} (API {payload.get('sdkInt', '')})"
    out: list[str] = [
        "# On-Device Benchmark & Soak Report",
        "",
        f"- **Device:** {dev or 'Unknown'}",
        f"- **OS:** {android_ver}",
        "",
    ]

    detectors = payload.get("detectorBenchmarks", [])
    out.append("## Detector Benchmarks (Live Camera)")
    out.append("")
    if not detectors:
        out.append("_No detector benchmarks recorded._")
    else:
        out.append("| Model | Measured/Target | Avg (ms) | p95 (ms) | Effective FPS | Peak Heap (MB) | Peak Native (MB) | Temp Delta | Thermal |")
        out.append("|---|---:|---:|---:|---:|---:|---:|---:|---|")
        for d in detectors:
            delta = d.get("temperatureDeltaC")
            delta_str = f"{delta:+.1f} C" if delta is not None else "N/A"
            out.append(
                f"| {d.get('modelId', '')} | {d.get('framesMeasured', 0)}/{d.get('framesTarget', 0)} | "
                f"{d.get('averageLatencyMs', 0.0):.1f} | {d.get('p95LatencyMs', 0.0):.1f} | "
                f"{d.get('effectiveFps', 0.0):.1f} | {d.get('peakHeapMb', 0)} | {d.get('peakNativeMb', 0)} | "
                f"{delta_str} | {d.get('startThermalStatus', '')} -> {d.get('endThermalStatus', '')} |"
            )
    out.append("")

    soaks = payload.get("soakRuns", [])
    out.append("## Soak & Stress Runs")
    out.append("")
    if not soaks:
        out.append("_No soak runs recorded._")
    else:
        out.append("| Run | Elapsed (s) | Frames | Errors | Battery Drop % | Mem Start/Peak/End (MB) | Stalls >500ms | Thermal |")
        out.append("|---|---:|---:|---:|---:|---|---:|---|")
        for s in soaks:
            drop = s.get("batteryDropPct")
            drop_str = f"{drop}% ({s.get('startBatteryPct')}% -> {s.get('endBatteryPct')}%)" if drop is not None else "N/A"
            out.append(
                f"| {s.get('runLabel', '')} | {s.get('elapsedDurationSec', 0)}/{s.get('targetDurationSec', 0)} | "
                f"{s.get('framesProcessed', 0)} | {s.get('errorCount', 0)} | {drop_str} | "
                f"{s.get('startMemoryMb', 0)} / {s.get('peakMemoryMb', 0)} / {s.get('endMemoryMb', 0)} | "
                f"{s.get('mainThreadStallsOver500Ms', 0)} | {s.get('startThermalStatus', '')} -> {s.get('endThermalStatus', '')} |"
            )
    out.append("")
    return "\n".join(out)


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Validate labelled evaluation datasets and render Markdown reports from exported Drishti Mitra QA JSON."
    )
    parser.add_argument("--validate-dataset", type=Path, help="Path to labelled evaluation dataset folder to validate.")
    parser.add_argument("--eval-json", type=Path, help="Path to exported eval_report_*.json from DebugEvaluationScreen.")
    parser.add_argument("--benchmark-json", type=Path, help="Path to exported benchmark_*.json from BenchmarkScreen.")
    parser.add_argument("--output", type=Path, help="Optional output .md file path.")
    args = parser.parse_args()

    if not any([args.validate_dataset, args.eval_json, args.benchmark_json]):
        parser.print_help()
        return 1

    sections: list[str] = []
    exit_code = 0

    if args.validate_dataset is not None:
        ok, summary = validate_dataset(args.validate_dataset)
        sections.append("## Dataset Validation\n\n```\n" + summary + "\n```")
        if not ok:
            exit_code = 2

    if args.eval_json is not None:
        data = json.loads(args.eval_json.read_text(encoding="utf-8"))
        sections.append(format_eval_markdown(data))

    if args.benchmark_json is not None:
        data = json.loads(args.benchmark_json.read_text(encoding="utf-8"))
        sections.append(format_benchmark_markdown(data))

    rendered = "\n\n".join(sections).strip() + "\n"
    if args.output is not None:
        args.output.write_text(rendered, encoding="utf-8")
        print(f"Wrote Markdown report to {args.output}")
    else:
        print(rendered)
    return exit_code


if __name__ == "__main__":
    sys.exit(main())
