"""Scores models on the test questions with the llama.cpp that Daftar ships and the same limits on what they can answer.

    python evaluate.py rules
    python evaluate.py NAME MODEL.gguf --how rules|qwen|functiongemma|functiongemma-untrained --server PATH/llama-server
    python evaluate.py --table

[--on] picks the questions: final (the 248), test (the first 100) or validation.

[--how] says how the model is asked: 'qwen' and 'functiongemma' for the ones trained here, 'rules' for any untrained one.
Untrained FunctionGemma is asked to call a function, in the words of its own tokenizer, which --tokenizer points to.
"""
import argparse
import csv
import json
import math
import subprocess
import time
import urllib.error
import urllib.request
from collections import Counter
from pathlib import Path

import rules
from form import grammar, mark, meaning, read, shown, write
from prompts import DEVELOPER, TOOLS, call_grammar, read_call, rules_prompt, trained_prompt

HERE = Path(__file__).parent
GROUPS = ("ar", "en", "mixed", "franco", "none")
PORT = 8129


def questions(name):
    return [json.loads(line) for line in (HERE / "questions" / f"{name}.jsonl").read_text("utf-8").splitlines()]


def post(path, body):
    request = urllib.request.Request(f"http://127.0.0.1:{PORT}{path}", json.dumps(body).encode(), {"Content-Type": "application/json"})
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    try:
        with opener.open(request, timeout=300) as reply:
            return json.load(reply)
    except urllib.error.HTTPError as error:
        raise RuntimeError(f"{path}: {error.read().decode(errors='replace')[:500]}") from error


def asked(how, question, tokenizer=None):
    """The whole prompt and the grammar of its answer."""
    if how in ("qwen", "functiongemma"):
        return trained_prompt(how, question), grammar(question)
    if how == "rules":
        body = {"messages": [{"role": "user", "content": rules_prompt(question)}], "chat_template_kwargs": {"enable_thinking": False}}
        return post("/apply-template", body)["prompt"], grammar(question)
    messages = [{"role": "developer", "content": DEVELOPER}, {"role": "user", "content": shown(question)}]
    return tokenizer.apply_chat_template(messages, tools=TOOLS, add_generation_prompt=True, tokenize=False), call_grammar(question)


def run(model, how, server, rows, folder=None):
    tokenizer = None
    if how == "functiongemma-untrained":
        from transformers import AutoTokenizer
        tokenizer = AutoTokenizer.from_pretrained(folder)
    log = open(HERE / "results" / "server.log", "w")
    process = subprocess.Popen([server, "-m", model, "--port", str(PORT), "-c", "4096", "-np", "1", "-ngl", "99", "--jinja",
                                *(["--special"] if how == "functiongemma-untrained" else [])], stdout=log, stderr=log)
    try:
        for _ in range(240):
            if process.poll() is not None:
                raise RuntimeError(f"llama-server stopped, see {log.name}")
            try:
                post("/tokenize", {"content": "ok"})
                break
            except (OSError, RuntimeError):
                time.sleep(.5)
        bos = post("/tokenize", {"content": "", "add_special": True})["tokens"]
        answers = []
        for row in rows:
            prompt, limits = asked(how, row["question"], tokenizer)
            tokens = post("/tokenize", {"content": prompt, "add_special": False, "parse_special": True})["tokens"]
            tokens = tokens if tokens[:len(bos)] == bos else bos + tokens  # once, whether or not the template wrote it
            given = post("/completion", {"prompt": tokens, "grammar": limits, "temperature": 0, "n_predict": 96, "cache_prompt": True, "n_probs": 1})
            sure = math.exp(min((token["logprob"] for token in given.get("completion_probabilities", [])), default=0))
            given = given["content"]
            form = read_call(given) if how == "functiongemma-untrained" else read(given)
            answers.append({"form": form, "said": given, "sure": round(sure, 3)})
        return answers
    finally:
        process.terminate()
        process.wait()


def group(row):
    return "none" if row["form"]["kind"] == "none" else row["language"]


def summary(name, results):
    marks = Counter(r["mark"] for r in results)
    by = {g: [r["mark"] == "right" for r in results if group(r) == g] for g in GROUPS}
    fields = {}
    for index, field in enumerate(("kind", "category", "name", "dates")):
        pairs = [(meaning(r["form"]), meaning(r["answer"] or {"kind": "none"})) for r in results if r["form"]["kind"] not in ("none", "balances")]
        fields[field] = sum(len(b) > index and a[index] == b[index] for a, b in pairs) / len(pairs)
    return {"model": name, "right": marks["right"], "refused": marks["refused"], "wrong": marks["wrong"], "of": len(results),
            **{g: f"{sum(v)}/{len(v)}" for g, v in by.items()}, **{f: f"{v:.0%}" for f, v in fields.items()}}


def saved(on):
    """Every model's marked answers to one set of questions."""
    return {file.stem: [json.loads(line) for line in file.read_text("utf-8").splitlines()] for file in sorted((HERE / "results" / on).glob("*.jsonl"))}


def table(on):
    found = sorted((summary(name, results) for name, results in saved(on).items()), key=lambda s: (-s["right"], s["wrong"]))
    if found:
        columns = list(found[0])
        print("| " + " | ".join(columns) + " |\n|" + " --- |" * len(columns))
        for row in found:
            print("| " + " | ".join(str(row[c]) for c in columns) + " |")
    return found


def save_csv(file, rows):
    with open(file, "w", encoding="utf-8-sig", newline="") as out:
        writer = csv.DictWriter(out, list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)


def misses(on):
    said = lambda form: write(form).replace("\n", ", ") if form else "nothing readable"
    return [{"model": name, "question": r["question"], "should be": said(r["form"]), "said": said(r["answer"]), "mark": r["mark"], "sure": r.get("sure")}
            for name, results in saved(on).items() for r in results if r["mark"] != "right"]


def score(name, model, how="rules", server="llama-server", on="final", tokenizer=None, most=None):
    """Asks a model every question, or the word rules when there is no model, and saves its marked answers."""
    folder = HERE / "results" / on
    folder.mkdir(parents=True, exist_ok=True)
    rows = questions(on)[:most]
    if model:
        answers = run(model, how, server, rows, tokenizer)
    else:
        answers = [{"form": rules.answer(row["question"]), "said": "", "sure": 1} for row in rows]
    results = [{"question": r["question"], "language": r["language"], "form": r["form"], "answer": a["form"], "said": a["said"],
                "sure": a["sure"], "mark": mark(r["form"], a["form"])} for r, a in zip(rows, answers)]
    with open(folder / f"{name}.jsonl", "w", encoding="utf-8") as file:
        file.writelines(json.dumps(r, ensure_ascii=False) + "\n" for r in results)
    found = summary(name, results)
    print(f"{name}, {on}: {found['right']} right, {found['refused']} refused, {found['wrong']} wrong of {found['of']}", flush=True)
    return results


def refusing_below(results, least):
    """The same answers, had Daftar refused the ones the model was less sure of."""
    return [r if r["sure"] >= least else {**r, "answer": {"kind": "none"}, "mark": mark(r["form"], {"kind": "none"})} for r in results]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("name", nargs="?")
    parser.add_argument("model", nargs="?")
    parser.add_argument("--how", choices=["rules", "qwen", "functiongemma", "functiongemma-untrained"], default="rules")
    parser.add_argument("--server", default="llama-server")
    parser.add_argument("--tokenizer")
    parser.add_argument("--table", action="store_true")
    parser.add_argument("--on", choices=["final", "test", "validation"], default="final")
    options = parser.parse_args()
    if options.table:
        table(options.on)
    else:
        score(options.name, options.model, options.how, options.server, options.on, options.tokenizer)


if __name__ == "__main__":
    main()
