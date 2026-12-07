"""Audit a frozen, physical ng/mL manifest and evaluate two train-only concentration baselines."""
import argparse
import csv
import hashlib
import json
import math
import re
from bisect import bisect_left
from collections import defaultdict
from datetime import date, timedelta
from pathlib import Path
from statistics import mean


GROUPS = ("sha256", "source_group", "specimen_id", "kit_id", "lot", "reader_id")
FIELDS = ("relative_path", *GROUPS, "capture_date", "split", "reference_type", "reference_id", "analyte",
          "matrix", "method_version", "tc_ratio", "reference_ng_ml")


def checked_rows(path, as_of, image_root=None):
    with path.open(encoding="utf-8-sig", newline="") as f:
        reader = csv.DictReader(f)
        missing = set(FIELDS) - set(reader.fieldnames or ())
        if missing:
            raise ValueError(f"Missing columns: {sorted(missing)}")
        rows = list(reader)
    if not rows:
        raise ValueError("Empty manifest")
    groups = defaultdict(set)
    observations = set()
    root = (image_root or path.parent).resolve()
    file_hashes = {}
    for line, row in enumerate(rows, 2):
        if any(not (row[k] or "").strip() for k in FIELDS if k != "tc_ratio"):
            raise ValueError(f"Row {line}: incomplete physical provenance or reference")
        split = row["split"]
        if split not in {"train", "validation", "test"} or not re.fullmatch("[0-9a-f]{64}", row["sha256"]):
            raise ValueError(f"Row {line}: invalid split or SHA-256")
        source = (root / row["relative_path"]).resolve()
        if not source.is_relative_to(root) or Path(row["relative_path"]).is_absolute():
            raise ValueError(f"Row {line}: expected image path relative to image root")
        if source not in file_hashes:
            with source.open("rb") as image:
                digest = hashlib.sha256()
                for chunk in iter(lambda: image.read(1024 * 1024), b""):
                    digest.update(chunk)
                file_hashes[source] = digest.hexdigest()
        if file_hashes[source] != row["sha256"]:
            raise ValueError(f"Row {line}: image SHA-256 differs from manifest")
        reference = row["reference_type"]
        if reference not in {"spiked_standard", "lc_ms_ms"} or (reference == "lc_ms_ms" and split != "test"):
            raise ValueError(f"Row {line}: expected physical standard or test-only LC-MS/MS reference")
        day = date.fromisoformat(row["capture_date"])
        if day > as_of or (day > as_of - timedelta(days=28) and split != "test"):
            raise ValueError(f"Row {line}: outside the frozen time split")
        for column in (*GROUPS, "reference_id"):
            key = (column, row[column])
            groups[key].add(split)
            if len(groups[key]) != 1:
                raise ValueError(f"Row {line}: {column} crosses splits")
        obs = row["sha256"], row["analyte"]
        if obs in observations:
            raise ValueError(f"Row {line}: duplicate capture/analyte")
        observations.add(obs)
        for column in ("tc_ratio", "reference_ng_ml"):
            value = row[column]
            if column == "tc_ratio" and not value:
                row[column] = None  # Held capture stays in the coverage denominator.
            else:
                value = float(value)
                if not math.isfinite(value) or value < 0:
                    raise ValueError(f"Row {line}: invalid {column}")
                row[column] = value
    return rows


def compare(rows):
    train = [r for r in rows if r["split"] == "train" and r["tc_ratio"] is not None]
    test = [r for r in rows if r["split"] == "test"]
    summary = {"train_measured": len(train), "test_total": len(test),
               "test_measured": sum(r["tc_ratio"] is not None for r in test)}
    levels = defaultdict(list)
    for row in train:
        levels[row["reference_ng_ml"]].append(row["tc_ratio"])
    points = sorted((mean(values), level) for level, values in levels.items())
    if len(points) < 2:
        return {**summary, "status": "insufficient_training_levels"}
    x, y = zip(*points)
    monotone = all(a < b for a, b in zip(y, y[1:])) or all(a > b for a, b in zip(y, y[1:]))
    if len(set(x)) < len(x) or not monotone:
        return {**summary, "status": "noninvertible_calibration"}
    mx, my = (mean(row[k] for row in train) for k in ("tc_ratio", "reference_ng_ml"))
    slope = sum((r["tc_ratio"] - mx) * (r["reference_ng_ml"] - my) for r in train) / sum(
        (r["tc_ratio"] - mx) ** 2 for r in train)
    by_ref = {}
    for kind in sorted({r["reference_type"] for r in test}):
        subset = [r for r in test if r["reference_type"] == kind]
        curve_errors, linear_errors = [], []
        for row in subset:
            t = row["tc_ratio"]
            if t is None or not x[0] <= t <= x[-1]:
                continue
            i = max(1, bisect_left(x, t))
            interp = y[i-1] + (y[i] - y[i-1]) * (t - x[i-1]) / (x[i] - x[i-1])
            truth = row["reference_ng_ml"]
            curve_errors.append(abs(interp - truth))
            linear_errors.append(abs(my + slope * (t - mx) - truth))
        by_ref[kind] = {"total": len(subset), "paired": len(curve_errors),
                        "curve_mae_ng_ml": mean(curve_errors) if curve_errors else None,
                        "linear_mae_ng_ml": mean(linear_errors) if linear_errors else None}
    return {**summary, "by_reference": by_ref}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("--as-of", required=True, type=date.fromisoformat)
    parser.add_argument("--image-root", type=Path, help="Defaults to the manifest directory")
    args = parser.parse_args()
    groups = defaultdict(list)
    for row in checked_rows(args.manifest, args.as_of, args.image_root):
        groups[row["analyte"], row["matrix"], row["method_version"]].append(row)
    print(json.dumps([{"analyte": k[0], "matrix": k[1], "method_version": k[2], **compare(rows)}
                      for k, rows in sorted(groups.items())], indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
