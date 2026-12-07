"""Read the external line/dot exports and January reader workbook without editing either."""
import argparse
import csv
import hashlib
import json
import re
from collections import Counter, defaultdict
from pathlib import Path
from zipfile import ZipFile
from xml.etree import ElementTree


def read_csv(path):
    with path.open(encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def hash_bytes(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def inspect_images(base, kind, eval_manifest=None):
    folder = base / kind
    manifest = read_csv(folder / "file_manifest.csv")
    if kind == "dot_dataset":
        rows = [(r["sample_id"], r["relative_path"], r["split"], r["sha256"]) for r in manifest]
    else:
        index = {r["path"]: r["sha256"] for r in manifest}
        rows = [(r["sample_id"], r["filename"], r["split"], index[r["filename"]])
                for r in read_csv(folder / "csv/all.csv")]
    hashes, samples = defaultdict(set), defaultdict(set)
    verified = []
    mismatches = 0
    for sample, name, split, expected in rows:
        actual = hash_bytes(folder / name)
        mismatches += actual != expected
        verified.append((sample, name, split, actual))
        hashes[actual].add(split)
        samples[sample].add(split)
    filtered = {}
    if eval_manifest is not None:
        if mismatches or any(len(s) > 1 for s in samples.values()):
            raise ValueError("Source hashes or sample grouping changed; inspect before filtering")
        priority = {"train": 0, "validation": 1, "test": 2}
        excluded = {sample for sample, _, split, sha in verified
                    if any(priority[s] < priority[split] for s in hashes[sha])}
        selected = [r for r in verified if r[2] != "train" and r[0] not in excluded]
        remaining = defaultdict(set)
        for sample, _, split, sha in verified:
            if sample not in excluded:
                remaining[sha].add(split)
        if any(len(splits) > 1 for splits in remaining.values()):
            raise ValueError("Filtered split still shares file hashes")
        with eval_manifest.open("w", newline="") as f:
            writer = csv.writer(f, lineterminator="\n")
            writer.writerow(("sample_id", "relative_path", "split", "sha256"))
            writer.writerows(selected)
        filtered = {"excluded_eval_groups": sorted(excluded),
                    "eligible_eval_images": dict(Counter(r[2] for r in selected)),
                    "filtered_cross_split_hashes": 0}
    return {**filtered, "images": len(rows), "sample_groups": len(samples), "split_images": dict(Counter(r[2] for r in rows)),
            "hash_mismatches": mismatches, "unique_file_hashes": len(hashes),
            "file_hashes_across_splits": sum(len(s) > 1 for s in hashes.values()),
            "sample_groups_across_splits": sum(len(s) > 1 for s in samples.values())}


def inspect_workbook(path):
    with ZipFile(path) as z:
        sheet = ElementTree.fromstring(z.read("xl/worksheets/sheet1.xml"))
    # A = strip No. D/G = optical ratios, N/Q = ChemiDoc volume tool ratios.
    strips, paired = set(), Counter()
    for row in sheet.findall(".//{*}row"):
        values = {}
        for cell in row.findall("{*}c"):
            value = cell.findtext("{*}v")
            if value is not None and cell.get("t", "n") == "n":
                values[re.match(r"[A-Z]+", cell.get("r"))[0]] = float(value)
        if "A" not in values:
            continue
        strip = values["A"]
        if strip in strips:
            raise ValueError(f"Repeated strip No. {strip}")
        strips.add(strip)
        for label, reader, chem in [("left", "D", "N"), ("right", "G", "Q")]:
            if reader in values and chem in values:
                paired[label] += 1
    return {"file_sha256": hash_bytes(path), "strips": len(strips),
            "paired_numeric_reader_and_volume_ratios": dict(paired)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dataset", type=Path)
    parser.add_argument("reader_workbook", type=Path)
    parser.add_argument("--line-eval-manifest", type=Path)
    args = parser.parse_args()
    result = {kind: inspect_images(args.dataset, kind, args.line_eval_manifest if kind == "dataset" else None)
              for kind in ("dataset", "dot_dataset")}
    result["workbook"] = inspect_workbook(args.reader_workbook)
    preds = read_csv(args.dataset / "results/dot_cnn/test/int8_predictions.csv")
    result["archived_b1_synthetic_predictions"] = {
        "images": len({r["sample_id"] for r in preds}), "spots": len(preds),
        "agreement_with_synthetic_label": sum(r["pred_present"] == r["present"] for r in preds)}
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
