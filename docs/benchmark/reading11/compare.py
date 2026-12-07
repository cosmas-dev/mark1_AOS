"""Compare an unadapted candidate and a language-only LoRA on synthetic optical notes."""
import argparse
import hashlib
import json
from pathlib import Path
import random
import time

from PIL import Image


def messages_for(root, row, image_row=None):
    visual = row if image_row is None else image_row
    path = root / visual["image"]
    if hashlib.sha256(path.read_bytes()).hexdigest() != visual["sha256"]:
        raise ValueError(f"Changed source {visual['id']}")
    with Image.open(path) as source:
        rgb = source.convert("RGB")
    views = [rgb.resize((448, 448), Image.Resampling.BILINEAR)]
    for x, y in visual["centers"]:
        if not (64 <= x <= rgb.width - 64 and 64 <= y <= rgb.height - 64):
            raise ValueError("Spot outside source image")
        views.append(rgb.crop((x-64, y-64, x+64, y+64)).resize((224, 224), Image.Resampling.BILINEAR))
    prompt = ("Inspect the global view and then the L1.C, L1.T, L2.C, L2.T crops. "
              "Return only a JSON object with L1 and L2 keys. For each lane select "
              "T_SPOT_RETAINED for a visible synthetic T spot or T_SPOT_REDUCED for an absent one. "
              "Optical measurements: " + json.dumps(row["measurements"], separators=(",", ":")))
    if "explanation_prompt" in row:
        prompt = row["explanation_prompt"] + "\nMeasurements: " + json.dumps(row["measurements"])
    content = [{"type": "image", "image": view} for view in views]
    content.append({"type": "text", "text": prompt})
    return [{"role": "user", "content": content}]


def encode(processor, messages, generation, device):
    return processor.apply_chat_template(messages, tokenize=True, return_dict=True,
                                         return_tensors="pt", add_generation_prompt=generation).to(device)


def configure_views(processor, model_type):
    # Keep all five square views, with 64 visual tokens per view in these snapshots.
    if model_type == "smolvlm":
        processor.image_processor.do_image_splitting = False
    elif model_type == "gemma4":
        processor.image_processor.max_soft_tokens = 70


def use_gemma_cpu_fp32(model):
    # Dense BF16 matmuls are slow on this CPU. The 4.7 GB PLE table only performs
    # lookups; preserve its storage dtype and convert the selected rows at use.
    language = model.model.language_model
    table = language.embed_tokens_per_layer
    language.embed_tokens_per_layer = None
    try:
        model.float()
    finally:
        language.embed_tokens_per_layer = table
    table.register_forward_hook(lambda module, inputs, output: output.float())


def unique_keys(pairs):
    obj = dict(pairs)
    if len(obj) != len(pairs):
        raise ValueError("Duplicate key")
    return obj


def evaluate(model, processor, rows, root, out, device, torch, image_donors=None):
    model.eval()
    correct = evaluated = held = 0
    with out.open("x") as stream, torch.inference_mode():
        for row in rows:
            record = {"id": row["id"], "sha256": row["sha256"]}
            if row["qc_hold"]:
                record["status"] = "QC_HOLD"
                held += 1
            else:
                donor = None if image_donors is None else image_donors[row["id"]]
                if donor is not None:
                    record.update(image_source_id=donor["id"], image_source_sha256=donor["sha256"])
                batch = encode(processor, messages_for(root, row, donor), True, device)
                start = time.perf_counter()
                budget = 512 if "explanation_prompt" in row else 100
                generated = model.generate(**batch, max_new_tokens=budget, do_sample=False, use_cache=True)
                tokens = generated[0, batch["input_ids"].shape[1]:].cpu().tolist()
                raw = processor.tokenizer.decode(tokens, skip_special_tokens=True)
                try:
                    parsed = json.loads(raw, object_pairs_hook=unique_keys)
                except ValueError:
                    parsed = None
                match = "target" in row and parsed == row["target"]
                record.update(status="GENERATED", raw=raw, target=row.get("target"),
                              exact_match=match, seconds=time.perf_counter()-start)
                evaluated += 1
                correct += int(match)
            stream.write(json.dumps(record) + "\n")
            stream.flush()
    return dict(generated=evaluated, held=held, exact_matches=correct)


def run(args):
    from transformers import AutoModelForMultimodalLM, AutoProcessor
    from peft import LoraConfig, PeftModel, get_peft_model
    import torch

    config = json.loads((args.snapshot / "config.json").read_text())
    if config["model_type"] not in {"smolvlm", "gemma4"}:
        raise ValueError("Expected a SmolVLM2 or Gemma 4 snapshot")
    if args.gemma_cpu_fp32 and (args.device != "cpu" or config["model_type"] != "gemma4"):
        raise ValueError("Gemma CPU FP32 mode requires a Gemma 4 CPU run")
    wire = args.manifest.read_bytes()
    rows = [json.loads(line) for line in wire.splitlines()]
    train = [r for r in rows if r["split"] == "train" and not r["qc_hold"] and "target" in r]
    evaluation = [r for r in rows if r["split"] == args.split]
    # Use the same label-independent subsets for both candidates and both passes.
    for items, limit in ((train, args.train_limit), (evaluation, args.eval_limit)):
        if limit is not None:
            if not 1 <= limit <= len(items):
                raise ValueError("Subset size out of bounds")
            items.sort(key=lambda row: hashlib.sha256(row["id"].encode()).digest())
            del items[limit:]
    if not evaluation or (args.adapter is None and (not train or args.epochs < 1)):
        raise ValueError("Missing training or evaluation examples, or invalid epoch count")
    donors = None
    if args.swap_validation_images:
        if args.adapter is None or args.split != "validation":
            raise ValueError("Image swapping requires validation replay with a saved adapter")
        cases = sorted((r for r in evaluation if not r["qc_hold"]),
                       key=lambda r: hashlib.sha256(r["id"].encode()).digest())
        if len(cases) < 2:
            raise ValueError("At least two valid images are required")
        donors = {row["id"]: donor for row, donor in zip(cases, cases[1:] + cases[:1])}
    args.output.mkdir(parents=True, exist_ok=False)
    torch.manual_seed(11)
    rng = random.Random(11)
    device = args.device
    processor = AutoProcessor.from_pretrained(args.snapshot, local_files_only=True)
    configure_views(processor, config["model_type"])
    model = AutoModelForMultimodalLM.from_pretrained(args.snapshot, local_files_only=True,
                                                      dtype="auto").to(device)
    if args.gemma_cpu_fp32:
        use_gemma_cpu_fp32(model)
    report = dict(snapshot=str(args.snapshot.resolve()), model_type=config["model_type"],
                  input_sha256=hashlib.sha256(wire).hexdigest(), split=args.split, epochs=args.epochs,
                  device=device, torch=torch.__version__, gemma_cpu_fp32=args.gemma_cpu_fp32, train_images=len(train),
                  training_ids=[r["id"] for r in train], evaluation_ids=[r["id"] for r in evaluation])
    if args.adapter is not None:
        model = PeftModel.from_pretrained(model, args.adapter, local_files_only=True)
        with (args.adapter/"adapter_model.safetensors").open("rb") as weights:
            digest = hashlib.file_digest(weights, "sha256").hexdigest()
        result = evaluate(model, processor, evaluation, args.root, args.output/"adapted.jsonl", device, torch, donors)
        report = {key: report[key] for key in ("snapshot", "model_type", "input_sha256", "split",
                                               "device", "torch", "gemma_cpu_fp32", "evaluation_ids")}
        report.update(adapter_sha256=digest, adapted=result, swapped_validation_images=donors is not None)
        (args.output/"report.json").write_text(json.dumps(report, indent=2) + "\n")
        return
    report["base"] = evaluate(model, processor, evaluation, args.root, args.output/"base.jsonl", device, torch)
    targets = [name for name, layer in model.named_modules()
               if {"language_model", "text_model"}.intersection(name.split("."))
               and name.endswith((".q_proj", ".v_proj"))
               and isinstance(layer, torch.nn.Linear)]
    if not targets:
        raise ValueError("No language attention projections found")
    model = get_peft_model(model, LoraConfig(r=8, lora_alpha=16, target_modules=targets))
    trainable, total = model.get_nb_trainable_parameters()
    report.update(trainable_parameters=trainable, total_parameters=total, adapted_projections=len(targets))
    model.train()
    optimizer = torch.optim.AdamW((p for p in model.parameters() if p.requires_grad), lr=1e-4)
    step = 0
    started = time.perf_counter()
    for _ in range(args.epochs):
        rng.shuffle(train)
        for row in train:
            messages = messages_for(args.root, row)
            prefix = encode(processor, messages, True, device)["input_ids"]
            answer = json.dumps(row["target"], separators=(",", ":"))
            messages.append({"role":"assistant", "content":[{"type":"text", "text":answer}]})
            batch = encode(processor, messages, False, device)
            labels = batch["input_ids"].clone()
            length = prefix.shape[1]
            if labels.shape[1] <= length or not torch.equal(labels[:, :length], prefix):
                raise ValueError("Template did not preserve the assistant response boundary")
            labels[:, :length] = -100
            optimizer.zero_grad(set_to_none=True)
            if args.gemma_cpu_fp32:
                # Only these next-token targets contribute to assistant-only SFT.
                answer_ids = labels[:, length:]
                logits = model(**batch, logits_to_keep=answer_ids.shape[1] + 1, use_cache=False).logits
                loss = torch.nn.functional.cross_entropy(logits[:, :-1].float().reshape(-1, logits.shape[-1]),
                                                         answer_ids.reshape(-1))
            else:
                loss = model(**batch, labels=labels, use_cache=False).loss
            if not torch.isfinite(loss):
                raise ValueError("Nonfinite training loss")
            loss.backward()
            optimizer.step()
            step += 1
            if args.gemma_cpu_fp32 and (step == 1 or step % 8 == 0):
                interim = args.output / "training-state.tmp"
                weights = {name: p.detach().cpu() for name, p in model.named_parameters() if p.requires_grad}
                torch.save({"step": step, "weights": weights, "optimizer": optimizer.state_dict(),
                            "torch_rng": torch.get_rng_state(), "report": report}, interim)
                interim.replace(args.output / "training-state.pt")
            if step == 1 or step % 32 == 0 or step == args.epochs * len(train):
                print(f"LoRA step {step}/{args.epochs * len(train)}, loss {loss.item():.4f}", flush=True)
    report["training_seconds"] = time.perf_counter() - started
    model.save_pretrained(args.output/"adapter", safe_serialization=True)
    with (args.output/"adapter"/"adapter_model.safetensors").open("rb") as weights:
        report["adapter_sha256"] = hashlib.file_digest(weights, "sha256").hexdigest()
    report["adapted"] = evaluate(model, processor, evaluation, args.root, args.output/"adapted.jsonl", device, torch)
    (args.output/"report.json").write_text(json.dumps(report, indent=2) + "\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("root", "manifest", "snapshot", "output"):
        parser.add_argument(name, type=Path)
    parser.add_argument("--device", default="cpu", choices=["cpu", "cuda", "mps"])
    parser.add_argument("--split", choices=["validation", "test"], default="validation")
    parser.add_argument("--epochs", type=int, default=1)
    parser.add_argument("--gemma-cpu-fp32", action="store_true",
                        help="Use FP32 dense computation with the frozen Gemma PLE table in its original dtype")
    parser.add_argument("--train-limit", type=int, help="Optional deterministic pilot training subset")
    parser.add_argument("--eval-limit", type=int, help="Optional deterministic pilot evaluation subset including QC")
    parser.add_argument("--adapter", type=Path, help="Evaluate saved LoRA weights without training")
    parser.add_argument("--swap-validation-images", action="store_true",
                        help="Replay with another validation image while retaining the original measurements")
    run(parser.parse_args())
