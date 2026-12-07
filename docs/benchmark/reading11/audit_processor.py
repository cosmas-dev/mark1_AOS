"""Check the actual visual-token budget and supervised token boundary before training."""
import argparse
import hashlib
import json
from pathlib import Path

from compare import configure_views, encode, messages_for


def audit(root, manifest, snapshot, split="validation"):
    from transformers import AutoConfig, AutoProcessor

    config = AutoConfig.from_pretrained(snapshot, local_files_only=True)
    processor = AutoProcessor.from_pretrained(snapshot, local_files_only=True)
    configure_views(processor, config.model_type)
    wire = manifest.read_bytes()
    held = 0
    prompts, images, responses = [], [], []
    for line in wire.splitlines():
        row = json.loads(line)
        if row["split"] != split:
            continue
        if row["qc_hold"]:
            held += 1
            continue
        messages = messages_for(root, row)
        batch = encode(processor, messages, True, "cpu")
        prefix = batch["input_ids"]
        answer = json.dumps(row["target"], separators=(",", ":"))
        messages.append({"role": "assistant", "content": [{"type": "text", "text": answer}]})
        full = encode(processor, messages, False, "cpu")["input_ids"]
        if full.shape[1] <= prefix.shape[1] or not prefix.equal(full[:, :prefix.shape[1]]):
            raise ValueError(f"Invalid supervised boundary for {row['id']}")
        count = int((prefix == processor.image_token_id).sum())
        if count != 320:
            raise ValueError(f"Expected 320 image tokens in {row['id']}, got {count}")
        images.append(count)
        prompts.append(prefix.shape[1])
        responses.append(full.shape[1] - prefix.shape[1])
    if not prompts:
        raise ValueError("Empty validation split")
    return {"model_type": config.model_type, "manifest_sha256": hashlib.sha256(wire).hexdigest(),
            f"{split}_encoded": len(prompts), "qc_hold": held, "image_tokens_range": [min(images), max(images)],
            "prompt_length_range": [min(prompts), max(prompts)],
            "supervised_length_range": [min(responses), max(responses)]}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("root", "manifest", "snapshot"):
        parser.add_argument(name, type=Path)
    parser.add_argument("--split", choices=["train", "validation"], default="validation")
    args = parser.parse_args()
    print(json.dumps(audit(args.root, args.manifest, args.snapshot, args.split), indent=2))
