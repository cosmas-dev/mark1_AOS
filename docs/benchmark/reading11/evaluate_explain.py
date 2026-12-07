"""Probe the frozen Gemma optical-note adapter with the shadow explain/1 contract."""
import argparse
import hashlib
import json
from pathlib import Path

import torch
from peft import PeftModel
from transformers import AutoModelForMultimodalLM, AutoProcessor

from compare import configure_views, encode, messages_for, use_gemma_cpu_fp32


def evaluate(root, manifest, adapter_run, fixture, output):
    report = json.loads((adapter_run / "report.json").read_text())
    adapter = adapter_run / "adapter"
    digest = hashlib.sha256((adapter / "adapter_model.safetensors").read_bytes()).hexdigest()
    wire = manifest.read_bytes()
    if digest != report["adapter_sha256"] or hashlib.sha256(wire).hexdigest() != report["input_sha256"]:
        raise ValueError("Adapter or validation manifest mismatch")
    rows = [r for r in map(json.loads, wire.splitlines()) if r["split"] == "validation"]
    if [r["id"] for r in rows] != report["evaluation_ids"]:
        raise ValueError("Validation set differs from training report")
    template = json.loads(fixture.read_text())
    for lane in template["lanes"]:
        lane["note_code"] = "<choose from the image>"
    prompt = ("Return one JSON object matching the supplied shadow test contract. Copy the fixed "
              "policy fields and evidence references. For each lane fill its note_code with "
              "T_SPOT_RETAINED if its T spot is visible or T_SPOT_REDUCED if absent. "
              "Do not output commentary or Markdown. Contract: " + json.dumps(template, separators=(",", ":")))
    snapshot = report["snapshot"]
    processor = AutoProcessor.from_pretrained(snapshot, local_files_only=True)
    configure_views(processor, "gemma4")
    model = AutoModelForMultimodalLM.from_pretrained(snapshot, local_files_only=True, dtype="auto")
    use_gemma_cpu_fp32(model)
    model = PeftModel.from_pretrained(model, adapter, local_files_only=True).eval()
    output.mkdir(parents=True, exist_ok=False)
    (output / "prompt.txt").write_text(prompt + "\n")
    with (output / "adapted.jsonl").open("x") as stream, torch.inference_mode():
        for row in rows:
            record = dict(id=row["id"], sha256=row["sha256"], status="QC_HOLD")
            if not row["qc_hold"]:
                messages = messages_for(root, row)
                messages[0]["content"][-1]["text"] = prompt + "\nMeasurements: " + json.dumps(row["measurements"])
                inputs = encode(processor, messages, True, "cpu")
                generated = model.generate(**inputs, max_new_tokens=512, do_sample=False, use_cache=True)
                tokens = generated[0, inputs["input_ids"].shape[1]:].tolist()
                record.update(status="GENERATED", tokens=len(tokens),
                              raw=processor.tokenizer.decode(tokens, skip_special_tokens=True))
            stream.write(json.dumps(record) + "\n")
            stream.flush()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("root", "manifest", "adapter_run", "fixture", "output"):
        parser.add_argument(name, type=Path)
    evaluate(**vars(parser.parse_args()))
