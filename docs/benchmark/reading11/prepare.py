"""Prepare the synthetic optical-note subtask for the two P2 base models."""
import argparse
import csv
import hashlib
import json
from collections import Counter
from pathlib import Path
import sys

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "head10"))
from train import decisions, image_inputs, sha, tf

REPO = Path(__file__).resolve().parents[3]
ASSETS = REPO / "app/src/androidTest/assets/head10"


def csv_rows(path):
    with path.open(newline="") as stream:
        return list(csv.DictReader(stream))


def prepare(root, output):
    golden = json.loads((ASSETS / "golden.json").read_text())
    model = ASSETS / "synthetic-head.tflite"
    if sha(model) != golden["model_sha256"]:
        raise ValueError("Frozen head hash mismatch")
    cases = {c["id"]: c for c in golden["cases"]}
    runner = tf.lite.Interpreter(model_path=str(model), num_threads=1)
    runner.allocate_tensors()
    manifest_rows = csv_rows(root / "file_manifest.csv")
    manifest = {r["sample_id"]: r for r in manifest_rows}
    centers = golden["centers"]
    seen, hashes, checked = set(), set(), set()
    counts = {s: Counter() for s in ("train", "validation", "test")}
    records = []
    for row in csv_rows(root / "annotations/all.csv"):
        key, split = row["sample_id"], row["split"]
        item = manifest[key]
        relative = row["image_path"]
        path = root / relative
        digest = sha(path)
        if (key in seen or digest in hashes or digest != item["sha256"]
                or split != item["split"] or relative != item["relative_path"]):
            raise ValueError(f"Untrusted image or split: {key}")
        seen.add(key)
        hashes.add(digest)
        window, tiles, optical = image_inputs(path, centers)
        tensors = {a.shape: a for a in (window, tiles, optical)}
        for detail in runner.get_input_details():
            runner.set_tensor(detail["index"], tensors[tuple(detail["shape"])])
        runner.invoke()
        head = runner.get_tensor(runner.get_output_details()[0]["index"])
        if not np.isfinite(head).all():
            raise ValueError(f"Nonfinite head output: {key}")
        qc, bins = decisions(head)
        if key in cases:
            case = cases[key]
            if (digest != case["sha256"] or case["qc"] != qc or case["bins"] != bins
                    or not np.allclose(case["expected"], head, atol=1e-5, rtol=0)):
                raise ValueError(f"Frozen replay failed: {key}")
            checked.add(key)
        measured = {}
        for i, lane in enumerate(("L1", "L2")):
            measured[lane] = {"optical_tc": float(optical[i, 0]) if optical[i, 1] else None,
                              "quantiles": head[i, :3].tolist(), "qc": qc[i]}
        missing_control = any(row[f"{side}_C_present"] != "1" for side in ("left", "right"))
        hold = any(qc) or not optical[:, 1].all()
        # Reference controls audit the QC gate; never use reference labels as model inputs.
        counts[split]["images"] += 1
        counts[split]["qc_hold"] += int(hold)
        counts[split]["gate_reference_disagreements"] += int(hold != missing_control)
        record = dict(id=key, split=split, image=relative, sha256=digest, centers=centers,
                      measurements=measured, qc_hold=bool(hold))
        if not hold and not missing_control:
            record["target"] = {lane: ("T_SPOT_RETAINED" if row[f"{side}_T_present"] == "1"
                                       else "T_SPOT_REDUCED")
                                for lane, side in zip(("L1", "L2"), ("left", "right"))}
            counts[split]["optical_note_pairs"] += 1
        records.append(record)
    if (len(manifest_rows) != len(manifest) or set(manifest) != seen or set(cases) != checked
            or [counts[s]["images"] for s in counts] != [400, 50, 50]):
        raise ValueError("Incomplete dataset or golden replay")
    wire = "".join(json.dumps(r, separators=(",", ":"), allow_nan=False) + "\n" for r in records)
    output.write_text(wire)
    return {"synthetic_source_photos": 1, "head_sha256": sha(model),
            "manifest_sha256": hashlib.sha256(wire.encode()).hexdigest(),
            "golden_cases_matched": len(checked), "splits": counts}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    print(json.dumps(prepare(args.root, args.output), indent=2))
