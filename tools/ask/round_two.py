"""python round_two.py MODELS BIN: scores FunctionGemma's second round beside the first round's models.

MODELS is the folder with the .gguf files of both rounds, and BIN the one with llama-server. Everything it writes goes
into MODELS/round-2, so the first round's results stay as they are.
"""
import sys
from pathlib import Path

from evaluate import misses, refusing_below, save_csv, score, summary, table

NEW = "FunctionGemma round 2"
MODELS = [
    (f"{NEW} Q8_0", "daftar-ask-functiongemma-270m-round-2-Q8_0.gguf", "functiongemma"),
    (f"{NEW} Q4_K_M", "daftar-ask-functiongemma-270m-round-2-Q4_K_M.gguf", "functiongemma"),
    ("FunctionGemma round 1 Q8_0", "daftar-ask-functiongemma-270m-Q8_0.gguf", "functiongemma"),
    ("FunctionGemma round 1 Q4_K_M", "daftar-ask-functiongemma-270m-Q4_K_M.gguf", "functiongemma"),
    ("Qwen3.5 0.8B round 1 Q8_0", "daftar-ask-qwen3.5-0.8b-Q8_0.gguf", "qwen"),
    ("Qwen3.5 0.8B round 1 Q4_K_M", "daftar-ask-qwen3.5-0.8b-Q4_K_M.gguf", "qwen"),
]
A_WRONG_ANSWER_COSTS = 2  # as much as two right ones are worth, because it looks like a true total


def least_sure(results):
    """How sure the model has to be before Daftar shows its answer, picked on validation questions."""
    def worth(least):
        marks = [r["mark"] for r in refusing_below(results, least)]
        return marks.count("right") - A_WRONG_ANSWER_COSTS * marks.count("wrong")
    return max((step / 100 for step in range(0, 100, 5)), key=worth)


def main():
    models, server = Path(sys.argv[1]), f"{sys.argv[2]}/llama-server"
    out = models / "round-2"
    out.mkdir(exist_ok=True)
    careful = []
    for name, file, how in MODELS:
        if not (models / file).exists():
            print(f"SKIPPED {name}: {file} is not in {models}")
            continue
        final = score(name, str(models / file), how, server, "final")
        score(name, str(models / file), how, server, "test")
        if name.startswith(NEW):
            least = least_sure(score(name, str(models / file), how, server, "validation"))
            careful.append({**summary(name, refusing_below(final, least)), "model": f"{name}, refusing below {least:.0%} sure"})
    score("Word rules", None, on="final")
    score("Word rules", None, on="test")
    save_csv(out / "final.csv", table("final") + careful)
    save_csv(out / "first-100.csv", table("test"))
    save_csv(out / "misses.csv", misses("final"))


if __name__ == "__main__":
    main()
