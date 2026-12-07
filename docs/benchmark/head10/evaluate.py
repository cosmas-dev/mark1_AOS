"""Score the frozen proxy on synthetic labels and optionally write Apple replay tensors."""
import argparse
import csv
import json
from pathlib import Path

import numpy as np

from train import image_inputs, sha


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dataset",type=Path)
    parser.add_argument("assets",type=Path)
    parser.add_argument("--apple-inputs",type=Path)
    args = parser.parse_args()
    fixture = json.loads((args.assets/"golden.json").read_text())
    if sha(args.assets/"synthetic-head.tflite") != fixture["model_sha256"]:
        raise ValueError("Model digest mismatch")
    root = args.dataset/"dot_dataset"
    with (root/"annotations/test.csv").open() as f:
        rows = {r["sample_id"]:r for r in csv.DictReader(f)}
    cases = [c for c in fixture["cases"] if c["split"]=="test"]
    if len(cases)!=50 or set(rows)!={c["id"] for c in cases}:
        raise ValueError("Frozen test IDs differ from annotations")
    if args.apple_inputs:
        args.apple_inputs.mkdir(parents=True,exist_ok=True)
    errors, covered = [], []
    confusion = dict(tp=0,fp=0,tn=0,fn=0)
    both_missing_images = 0
    for case in cases:
        row = rows[case["id"]]
        path = root/row["image_path"]
        if sha(path)!=case["sha256"]:
            raise ValueError("Test image digest mismatch")
        if args.apple_inputs:
            with (args.apple_inputs/(case["id"]+".bin")).open("wb") as f:
                for a in image_inputs(path,fixture["centers"]):
                    f.write(a.astype("<f4",copy=False).tobytes())
        both_missing_images += all(row[s+"_C_present"]=="0" for s in ("left","right"))
        for i,side in enumerate(("left","right")):
            q05,q50,q95,score = case["expected"][i]
            missing = row[side+"_C_present"]=="0"
            key = ("tp" if score>=.5 else "fn") if missing else ("fp" if score>=.5 else "tn")
            confusion[key] += 1
            if not missing:
                target = (float(row[side+"_T_intensity"])/float(row[side+"_C_intensity"])
                          if row[side+"_T_present"]=="1" else 0.)
                errors.append(abs(target-q50))
                covered.append(q05<=target<=q95)
    print(json.dumps(dict(test_images=len(cases),synthetic_valid_lanes=len(errors),
                          proxy_median_abs_error=float(np.median(errors)),proxy_mean_abs_error=float(np.mean(errors)),
                          proxy_interval_hits=sum(covered),both_controls_absent_images=both_missing_images,
                          missing_control=confusion),indent=2))


if __name__=="__main__":
    main()
