"""python check.py: checks the form, the dates and the question files."""
import json
from collections import Counter
from datetime import date
from pathlib import Path

from dates import days
from form import grammar, mark, meaning, names_in, plain, read, write

HERE = Path(__file__).parent
TODAY = date(2026, 12, 29)  # a Tuesday


def rows(name):
    return [json.loads(line) for line in (HERE / "questions" / f"{name}.jsonl").read_text("utf-8").splitlines()]


def check_dates():
    for period, start, end in [
        ("today", "2026-12-29", "2026-12-29"), ("yesterday", "2026-12-28", "2026-12-28"),
        ("2 days ago", "2026-12-27", "2026-12-27"), ("this week", "2026-12-26", "2026-12-29"),
        ("last week", "2026-12-19", "2026-12-25"), ("this month", "2026-12-01", "2026-12-29"),
        ("last month", "2026-11-01", "2026-11-30"), ("2 months ago", "2026-10-01", "2026-10-31"),
        ("last 3 months", "2026-10-01", "2026-12-29"), ("last 10 days", "2026-12-20", "2026-12-29"),
        ("last year", "2025-01-01", "2025-12-31"), ("december", "2026-12-01", "2026-12-29"),
        ("november", "2026-11-01", "2026-11-30"), ("march 2025", "2025-03-01", "2025-03-31"),
        ("2025", "2025-01-01", "2025-12-31"), ("thursday", "2026-12-24", "2026-12-24"),
        ("tuesday", "2026-12-29", "2026-12-29"), ("30 december", "2025-12-30", "2025-12-30"),
        ("29 february", "2024-02-29", "2024-02-29"),
    ]:
        assert days(period, TODAY) == (date.fromisoformat(start), date.fromisoformat(end)), period
    assert days("all time", TODAY) == (None, TODAY)
    assert days("november", date(2027, 1, 5)) == (date(2026, 11, 1), date(2026, 11, 30))
    assert days("last month", date(2027, 1, 5)) == (date(2026, 12, 1), date(2026, 12, 31))
    assert days("saturday", date(2026, 12, 26)) == (date(2026, 12, 26),) * 2


def check_marking():
    spent = {"kind": "spent", "name": "أوبر"}
    assert mark(spent, "kind: spent\nname: اوبر\nwhen: this month") == "right"
    assert mark(spent, "kind: none") == "refused" and mark(spent, "nonsense") == "refused"
    assert mark(spent, "kind: spent") == "wrong"
    assert mark({"kind": "none"}, "kind: none") == "right" and mark({"kind": "none"}, "kind: balances") == "wrong"
    compare = {"kind": "compare", "when": "this month", "than": "last month"}
    assert mark(compare, "kind: compare\nwhen: last month\nthan: this month") == "right"
    assert mark(compare, "kind: compare\nwhen: this year\nthan: last year") == "wrong"
    assert read("kind: balances\nwhen: today") is None and read("kind: spent\nwhen: soon") is None
    assert "شيماء" in names_in("بعت لشيماء كام؟") and "Zooba" in names_in("How much at Zooba's?")


def check_questions():
    test, final, train, val = rows("test"), rows("final"), rows("train"), rows("validation")
    assert len(test) == 100
    assert Counter(r["language"] if r["form"]["kind"] != "none" else "none" for r in test) == {
        "ar": 40, "en": 25, "mixed": 15, "franco": 10, "none": 10}
    assert len({plain(r["question"]) for r in test + final}) == len(test + final)
    for row in test + final + train + val:
        form, question = row["form"], row["question"]
        assert read(write(form)) == form, row
        assert "name" not in form or form["name"] in names_in(question), row
        assert grammar(question)
    seen = {name: {plain(r["question"]) for r in part} for name, part in [("test", test + final), ("train", train), ("val", val)]}
    assert not seen["test"] & (seen["train"] | seen["val"]) and not seen["train"] & seen["val"]
    sources = [{(r["language"], r["pattern"]) for r in part} for part in (train, val)]
    assert not sources[0] & sources[1]
    known = {}
    for row in train + val:
        assert known.setdefault(plain(row["question"]), meaning(row["form"])) == meaning(row["form"]), row
    print(f"final {len(final)}, first test {len(test)}, train {len(train)}, validation {len(val)}: all fine")


if __name__ == "__main__":
    check_dates()
    check_marking()
    check_questions()
