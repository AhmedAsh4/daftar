"""python train.py qwen|functiongemma OUT [--model ID_OR_FOLDER] [--rows N] [--epochs N]

Trains the whole model on questions/train.jsonl and keeps the pass that does best on questions/validation.jsonl.
The test questions are never opened here. Needs a GPU for the real models: an L4 on Colab is enough.
"""
import argparse
import json
import math
import random
import shutil
import time
from pathlib import Path

import torch
from huggingface_hub import snapshot_download
from transformers import AutoModelForCausalLM, AutoTokenizer

from form import write
from prompts import TRAINED, trained_prompt

HERE = Path(__file__).parent
MODELS = {"qwen": ("Qwen/Qwen3.5-0.8B", 2e-5), "functiongemma": ("google/functiongemma-270m-it", 5e-5)}
BATCH = 16
IGNORED = -100
PATIENCE = 2  # passes without a better validation score before it stops


def load(name, family, tokenizer):
    rows = []
    for line in (HERE / "questions" / f"{name}.jsonl").read_text("utf-8").splitlines():
        row = json.loads(line)
        prompt = tokenizer(trained_prompt(family, row["question"]))["input_ids"]
        answer = tokenizer(write(row["form"]) + TRAINED[family][1], add_special_tokens=False)["input_ids"]
        rows.append((prompt, answer, row["language"]))
    return rows


def batch(rows, device):
    longest = max(len(prompt) + len(answer) for prompt, answer, _ in rows)
    ids, labels, mask = [], [], []
    for prompt, answer, _ in rows:
        empty = longest - len(prompt) - len(answer)
        ids.append(prompt + answer + [0] * empty)
        labels.append([IGNORED] * len(prompt) + answer + [IGNORED] * empty)
        mask.append([1] * (longest - empty) + [0] * empty)
    return [torch.tensor(part, device=device) for part in (ids, labels, mask)]


def scores(model, ids, labels, mask):
    """Loss on the answer alone, and which answers come out right word for word."""
    logits = model(input_ids=ids, attention_mask=mask, use_cache=False).logits[:, :-1].float()
    wanted = labels[:, 1:]
    loss = torch.nn.functional.cross_entropy(logits.reshape(-1, logits.shape[-1]), wanted.reshape(-1), ignore_index=IGNORED)
    return loss, ((logits.argmax(-1) == wanted) | (wanted == IGNORED)).all(1)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("family", choices=MODELS)
    parser.add_argument("out", type=Path)
    parser.add_argument("--model")
    parser.add_argument("--rows", type=int, help="train on fewer questions, to see how much more of them would help")
    parser.add_argument("--epochs", type=int, default=5)
    parser.add_argument("--rate", type=float)
    options = parser.parse_args()
    source, rate = options.model or MODELS[options.family][0], options.rate or MODELS[options.family][1]
    random.seed(29)
    torch.manual_seed(29)

    folder = Path(source) if Path(source).is_dir() else Path(snapshot_download(source, ignore_patterns=["*.gguf", "*.tflite", "*.litertlm"]))
    device = "cuda" if torch.cuda.is_available() else "cpu"
    tokenizer = AutoTokenizer.from_pretrained(folder)
    model = AutoModelForCausalLM.from_pretrained(folder, dtype=torch.float32).to(device)
    end = TRAINED[options.family][1]
    assert len(tokenizer(end, add_special_tokens=False)["input_ids"]) == 1, f"{end} is not one token in {source}"
    half = torch.bfloat16 if device == "cpu" or torch.cuda.is_bf16_supported(including_emulation=False) else torch.float16
    scaler = torch.amp.GradScaler(enabled=half is torch.float16)
    train, validation = load("train", options.family, tokenizer), load("validation", options.family, tokenizer)
    if options.rows:
        train = random.sample(train, options.rows)
    optimizer = torch.optim.AdamW(model.parameters(), lr=rate, weight_decay=.01, fused=device == "cuda")
    steps = math.ceil(len(train) / BATCH) * options.epochs
    warmup = max(1, steps // 20)
    schedule = torch.optim.lr_scheduler.LambdaLR(
        optimizer, lambda step: min((step + 1) / warmup, .5 + .5 * math.cos(math.pi * min(1, step / steps))))
    print(f"{source}: {sum(p.numel() for p in model.parameters()) / 1e6:.0f}M weights, {len(train)} questions, {steps} steps on {device}", flush=True)

    best, best_pass, started = -1, 0, time.time()
    for epoch in range(1, options.epochs + 1):
        model.train()
        order, total = random.sample(train, len(train)), 0
        for start in range(0, len(order), BATCH):
            with torch.autocast(device, dtype=half):
                loss, _ = scores(model, *batch(order[start:start + BATCH], device))
            scaler.scale(loss).backward()
            scaler.unscale_(optimizer)
            torch.nn.utils.clip_grad_norm_(model.parameters(), 1.0)
            scaler.step(optimizer)
            scaler.update()
            schedule.step()
            optimizer.zero_grad(set_to_none=True)
            total += loss.item() * len(order[start:start + BATCH])
            if start // BATCH % 100 == 0:
                print(f"  pass {epoch}, {start}/{len(order)}, loss {loss.item():.4f}, {time.time() - started:.0f} s", flush=True)
        model.eval()
        right, by_language = 0, {}
        with torch.no_grad(), torch.autocast(device, dtype=half):
            for start in range(0, len(validation), 32):
                rows = validation[start:start + 32]
                for (_, _, language), good in zip(rows, scores(model, *batch(rows, device))[1].tolist()):
                    right += good
                    by_language.setdefault(language, []).append(good)
        parts = ", ".join(f"{name} {sum(good) / len(good):.0%}" for name, good in sorted(by_language.items()))
        print(f"pass {epoch}: loss {total / len(order):.4f}, validation {right}/{len(validation)} right word for word ({parts})", flush=True)
        if right <= best and epoch - best_pass >= PATIENCE:
            break
        if right > best:
            best, best_pass = right, epoch
            model.save_pretrained(options.out)
    # The tokenizer hasn't changed, and llama.cpp's converter knows it by its original files.
    for pattern in ("tokenizer*", "vocab.json", "merges.txt", "special_tokens_map.json", "added_tokens.json", "chat_template*"):
        for file in folder.glob(pattern):
            shutil.copy(file, options.out)
    print(f"kept pass {best_pass} with {best}/{len(validation)}, in {options.out}")


if __name__ == "__main__":
    main()
