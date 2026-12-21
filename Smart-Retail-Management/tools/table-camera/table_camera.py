"""
Smart Coffee — Windows / Cross-Platform Live Table Camera Detector.

Writes Joe's exact TSV protocol atomically so the Java app's Tables tab updates live:
    SMART_COFFEE_TABLES\t1\t<epoch_ms>\t<LIVE|CHECKING>
    1\tAVAILABLE
    2\tOCCUPIED
    ...

Usage:
    python table_camera.py              # Live webcam (default 2x3 = 6 tables)
    python table_camera.py --demo       # Simulated camera feed (no webcam needed)
    python table_camera.py --rows 2 --cols 3 --camera 0

Controls in preview window:
    r  - Recalibrate empty-room baseline (captures current frame)
    q  - Quit cleanly (writes CHECKING state)
"""

from __future__ import annotations

import argparse
import os
import sys
import time
from pathlib import Path

try:
    import cv2
    import numpy as np
except ImportError:
    print("Missing OpenCV. Install it with:")
    print("    pip install opencv-python numpy")
    sys.exit(1)


def default_tsv_path() -> Path:
    if sys.platform == "darwin":
        return Path.home() / "Library" / "Application Support" / "SmartCoffee" / "table-availability.tsv"
    if os.name == "nt":
        base = os.environ.get("LOCALAPPDATA") or str(Path.home() / "AppData" / "Local")
        return Path(base) / "SmartCoffee" / "table-availability.tsv"
    return Path.home() / ".local" / "share" / "SmartCoffee" / "table-availability.tsv"


def write_tsv(path: Path, statuses: dict[int, str], live: bool) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    epoch_ms = int(time.time() * 1000)
    mode = "LIVE" if live else "CHECKING"
    lines = [f"SMART_COFFEE_TABLES\t1\t{epoch_ms}\t{mode}"]
    for table_num in sorted(statuses):
        lines.append(f"{table_num}\t{statuses[table_num]}")
    payload = "\n".join(lines) + "\n"
    tmp = path.with_suffix(".tsv.tmp")
    tmp.write_text(payload, encoding="utf-8")
    tmp.replace(path)


def make_demo_frame(width: int, height: int, tick: float) -> np.ndarray:
    frame = np.full((height, width, 3), (44, 52, 40), dtype=np.uint8)
    # Soft simulated ambient café table circles
    for r in range(2):
        for c in range(3):
            cx = int((c + 0.5) * width / 3)
            cy = int((r + 0.5) * height / 2)
            cv2.circle(frame, (cx, cy), 46, (85, 110, 128), -1)
            idx = r * 3 + c + 1
            # Simulate guests sitting at alternating tables over time
            occupied = ((int(tick // 4) + idx) % 3 == 0)
            if occupied:
                cv2.circle(frame, (cx, cy - 10), 22, (165, 140, 125), -1)
                cv2.ellipse(frame, (cx, cy + 28), (30, 18), 0, 0, 360, (120, 95, 80), -1)
    return frame


def main() -> None:
    parser = argparse.ArgumentParser(description="Smart Coffee live table camera detector")
    parser.add_argument("--camera", type=int, default=0, help="Webcam index (default: 0)")
    parser.add_argument("--rows", type=int, default=2, help="Table grid rows (default: 2)")
    parser.add_argument("--cols", type=int, default=3, help="Table grid columns (default: 3)")
    parser.add_argument("--threshold", type=float, default=0.08,
                        help="Changed-pixel ratio required to mark a table OCCUPIED (default: 0.08)")
    parser.add_argument("--output", type=Path, default=default_tsv_path(), help="TSV output path")
    parser.add_argument("--demo", action="store_true", help="Run simulated café camera feed")
    args = parser.parse_args()

    tsv_path: Path = args.output
    rows, cols = max(1, args.rows), max(1, args.cols)
    total_tables = rows * cols
    print(f"Smart Coffee Table Camera -> {tsv_path}")
    print(f"Grid: {rows}x{cols} ({total_tables} tables) | Press 'r' to recalibrate, 'q' to quit.")

    cap = None
    if not args.demo:
        backend = cv2.CAP_DSHOW if os.name == "nt" else cv2.CAP_ANY
        cap = cv2.VideoCapture(args.camera, backend)
        if not cap.isOpened():
            print(f"Could not open webcam index {args.camera}. Try --demo to test without a webcam.")
            write_tsv(tsv_path, {i: "CHECKING" for i in range(1, total_tables + 1)}, live=False)
            sys.exit(2)

    baseline = None
    scores = {i: 0.0 for i in range(1, total_tables + 1)}
    last_write = 0.0
    start = time.time()

    try:
        while True:
            if args.demo:
                frame = make_demo_frame(900, 540, time.time() - start)
            else:
                ok, frame = cap.read()
                if not ok:
                    time.sleep(0.05)
                    continue
                frame = cv2.resize(frame, (900, 540))

            gray = cv2.GaussianBlur(cv2.cvtColor(frame, cv2.COLOR_BGR2GRAY), (15, 15), 0)
            if baseline is None:
                baseline = gray.copy() if not args.demo else np.full_like(gray, 55)

            diff = cv2.absdiff(baseline, gray)
            _, mask = cv2.threshold(diff, 26, 255, cv2.THRESH_BINARY)

            h, w = frame.shape[:2]
            cell_h, cell_w = h // rows, w // cols
            statuses: dict[int, str] = {}

            for r in range(rows):
                for c in range(cols):
                    idx = r * cols + c + 1
                    x1, y1 = c * cell_w, r * cell_h
                    x2, y2 = x1 + cell_w, y1 + cell_h
                    zone_mask = mask[y1 + 6:y2 - 6, x1 + 6:x2 - 6]
                    ratio = float(np.count_nonzero(zone_mask)) / max(1, zone_mask.size)
                    # Smooth transitions to avoid flickering from brief movement
                    scores[idx] = scores[idx] * 0.72 + ratio * 0.28
                    occupied = scores[idx] >= args.threshold
                    statuses[idx] = "OCCUPIED" if occupied else "AVAILABLE"

                    color = (60, 72, 196) if occupied else (74, 158, 92)  # BGR: red vs emerald
                    cv2.rectangle(frame, (x1 + 6, y1 + 6), (x2 - 6, y2 - 6), color, 3)
                    label = f"Table {idx}  -  {statuses[idx]}"
                    cv2.rectangle(frame, (x1 + 6, y1 + 6), (x2 - 6, y1 + 38), color, -1)
                    cv2.putText(frame, label, (x1 + 14, y1 + 28),
                                cv2.FONT_HERSHEY_SIMPLEX, 0.58, (255, 255, 255), 2, cv2.LINE_AA)
                    pct = f"Activity: {int(scores[idx] * 100)}%"
                    cv2.putText(frame, pct, (x1 + 14, y2 - 14),
                                cv2.FONT_HERSHEY_SIMPLEX, 0.48, (235, 235, 235), 1, cv2.LINE_AA)

            now = time.time()
            if now - last_write >= 0.5:
                write_tsv(tsv_path, statuses, live=True)
                last_write = now

            hud = "Smart Coffee Table Camera  |  R: Recalibrate baseline  |  Q: Quit"
            cv2.rectangle(frame, (0, h - 28), (w, h), (24, 55, 49), -1)
            cv2.putText(frame, hud, (12, h - 9), cv2.FONT_HERSHEY_SIMPLEX, 0.5, (230, 238, 234), 1, cv2.LINE_AA)

            cv2.imshow("Smart Coffee - Table Camera", frame)
            key = cv2.waitKey(30) & 0xFF
            if key in (ord("q"), 27):
                break
            if key == ord("r") and not args.demo:
                baseline = gray.copy()
                scores = {i: 0.0 for i in range(1, total_tables + 1)}
                print("Baseline recalibrated.")
    finally:
        write_tsv(tsv_path, {i: "CHECKING" for i in range(1, total_tables + 1)}, live=False)
        if cap is not None:
            cap.release()
        cv2.destroyAllWindows()


if __name__ == "__main__":
    main()
