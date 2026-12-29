"""Marks what the trained model answered on the emulator. Usage: ask_score.py FOLDER_OF_TOOLS_ASK < logcat"""
import json, sys, statistics
sys.path.insert(0, sys.argv[1])
from form import mark, read
rows = [json.loads(line) for name in ("test", "final") for line in open(f"{sys.argv[1]}/questions/{name}.jsonl")]
said = {}
for line in sys.stdin:
    if "DaftarAsk" in line:
        index, sure, ms, text = line.split("DaftarAsk: ", 1)[1].rstrip("\n").split("\t")
        said[int(index)] = (float(sure), int(ms), text.replace("|", "\n"))
print(f"::notice title=Answered::{len(said)} of {len(rows)}, {statistics.median(ms for _, ms, _ in said.values()):.0f} ms in the middle, {max(ms for _, ms, _ in said.values())} at most")
for name, start, end in (("The first 100", 0, 100), ("The harder 248", 100, 348)):
    for least in (0, .95):
        marks = {"right": 0, "refused": 0, "wrong": 0}
        for i in range(start, end):
            sure, _, text = said.get(i, (0, 0, ""))
            marks[mark(rows[i]["form"], read(text) if sure >= least else {"kind": "none"})] += 1
        print(f"::notice title={name}, at least {least:.0%} sure::{marks}")
