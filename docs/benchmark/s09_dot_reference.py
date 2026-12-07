"""Run the external B1 reference interpreter only on frames accepted in the Android replay."""
import argparse
import hashlib
import json
import math
import sys
from pathlib import Path

import numpy as np
import yaml
from PIL import Image


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dataset", type=Path)
    parser.add_argument("replay", type=Path)
    parser.add_argument("photos", type=Path, nargs="+")
    args = parser.parse_args()
    base = args.dataset.resolve()
    sys.path.insert(0, str(base))
    from dot_cnn.export import inspect_and_run
    from dot_cnn.preprocess import to_model_input

    model = (Path(__file__).resolve().parents[2] / "app/src/debug/assets/dot/selected_int8.tflite").read_bytes()
    frozen = base / "results/dot_cnn/frozen"
    if model != (frozen / "selected_int8.tflite").read_bytes():
        raise ValueError("App model and external evaluation model differ")
    threshold = json.loads((frozen / "FROZEN.json").read_text())["threshold"]
    spots = yaml.safe_load((base / "dot_dataset/reference/layout.yaml").read_text())["spots"]
    photos = {hashlib.sha256(p.read_bytes()).hexdigest(): p for p in args.photos}
    rows = json.loads(args.replay.read_text())
    for row in rows:
        source = photos[row["sha256"]]
        if not row["b1_frame_matches"]:
            continue
        with Image.open(source) as im:
            rgb = im.convert("RGB")
            calls = {}
            for name, spot in spots.items():
                x, y = (math.floor(spot[key] - 47) for key in ("center_x", "center_y"))
                patch = np.asarray(rgb.crop((x, y, x + 96, y + 96)))
                prediction = inspect_and_run(model, to_model_input(patch))["sample_prediction"]
                score = 1 / (1 + math.exp(-prediction["presence_logit"][0]))
                calls[name] = {"score": score, "present": score >= threshold}
            row["b1_reference_cpu"] = calls
    print(json.dumps({"model_sha256": hashlib.sha256(model).hexdigest(), "threshold": threshold,
                      "rows": rows}, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
