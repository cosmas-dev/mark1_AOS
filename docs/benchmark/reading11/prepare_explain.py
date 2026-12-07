"""Prepare supervised explain/1 pairs for the synthetic control-only shadow policy."""
import argparse
import copy
import csv
import hashlib
import json
from collections import Counter
from pathlib import Path


def digest(data):
    return hashlib.sha256(data).hexdigest()


def prepare(root, manifest, report, fixture, output):
    source = manifest.read_bytes()
    previous = json.loads(report.read_text())
    if digest(source) != previous["input_sha256"]:
        raise ValueError("Training manifest hash changed")
    template = json.loads(fixture.read_text())
    template.update(action="NONE", rationale_codes=["CONTROL_OK"])
    for lane in template["lanes"]:
        lane["note_code"] = "<choose from the image>"
    prompt = ("Return the complete shadow explanation JSON. Copy the fixed policy fields and "
              "references. For each lane, choose T_SPOT_RETAINED for a visible synthetic T spot "
              "or T_SPOT_REDUCED for an absent one. Return only JSON. Contract: "
              + json.dumps(template, separators=(",", ":")))
    with (root / "annotations/all.csv").open(newline="") as f:
        annotations = {r["sample_id"]: r for r in csv.DictReader(f) if r["split"] in ("train", "validation")}
    ids, hashes = set(), set()
    selected = {"train": [], "validation": []}
    pairs, counts = [], {s: Counter() for s in selected}
    for row in map(json.loads, source.splitlines()):
        key, sha, split = row["id"], row["sha256"], row["split"]
        if key in ids or sha in hashes:
            raise ValueError(f"Duplicate id or image: {key}")
        ids.add(key)
        hashes.add(sha)
        if split == "test":
            continue
        a = annotations[key]
        if (a["split"] != split or a["image_path"] != row["image"] or
                digest((root / row["image"]).read_bytes()) != sha):
            raise ValueError(f"Source mismatch: {key}")
        held = any(a[side + "_C_present"] != "1" for side in ("left", "right"))
        if held != row["qc_hold"] or held == ("target" in row):
            raise ValueError(f"QC mismatch: {key}")
        if not held:
            notes = {}
            for lane, side in (("L1", "left"), ("L2", "right")):
                present = a[side + "_T_present"]
                if present not in ("0", "1"):
                    raise ValueError(f"Missing T annotation: {key}")
                notes[lane] = "T_SPOT_RETAINED" if present == "1" else "T_SPOT_REDUCED"
            if notes != row["target"]:
                raise ValueError(f"Annotation mismatch: {key}")
            target = copy.deepcopy(template)
            for lane in target["lanes"]:
                lane["note_code"] = notes[lane["lane"]]
            row.update(explanation_prompt=prompt, target=target)
            counts[split][notes['L1'] + '/' + notes['L2']] += 1
        else:
            counts[split]["QC_HOLD"] += 1
        selected[split].append(row)
        pairs.append(row)
    if ({r["id"] for r in pairs} != set(annotations) or
            [r["id"] for r in selected["train"] if not r["qc_hold"]] != previous["training_ids"] or
            [r["id"] for r in selected["validation"]] != previous["evaluation_ids"]):
        raise ValueError("Split membership or order changed")
    wire = "".join(json.dumps(r, separators=(",", ":"), allow_nan=False) + "\n" for r in pairs)
    summary = dict(policy="synthetic-control-only-v1", fixture_sha256=digest(fixture.read_bytes()),
                   input_sha256=digest(source), pairs_sha256=digest(wire.encode()), counts=counts)
    output.mkdir(parents=True, exist_ok=False)
    (output / "pairs.jsonl").write_text(wire)
    (output / "manifest.json").write_text(json.dumps(summary, indent=2) + "\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for arg in ("root", "manifest", "report", "fixture", "output"):
        parser.add_argument(arg, type=Path)
    prepare(**vars(parser.parse_args()))
