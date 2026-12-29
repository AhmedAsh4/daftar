"""The days a form's period stands for. Daftar needs the same rules in Kotlin: the model only names the period.

A week starts on Saturday. A period that is still running ends today. A month or weekday without a year or date
is the latest one that has started.
"""
from datetime import date, timedelta

from form import MONTHS, WEEKDAYS


def _month(year, month):
    year, month = year + (month - 1) // 12, (month - 1) % 12 + 1
    after = date(year + month // 12, month % 12 + 1, 1)
    return date(year, month, 1), after - timedelta(days=1)


def _unit(unit, back, today):
    """The day, week, month or year that lies [back] before the current one."""
    if unit == "day":
        return (today - timedelta(days=back),) * 2
    if unit == "week":
        start = today - timedelta(days=(today.weekday() + 2) % 7 + 7 * back)
        return start, start + timedelta(days=6)
    if unit == "month":
        return _month(today.year, today.month - back)
    return date(today.year - back, 1, 1), date(today.year - back, 12, 31)


def days(period, today):
    """First and last day, both included. The first is None for all time, and None for a day that doesn't exist."""
    start, end = _days(period.split(" "), today)
    return start, min(end, today)


def _days(words, today):
    if words == ["all", "time"]:
        return None, today
    if words in (["today"], ["yesterday"]):
        return _unit("day", int(words == ["yesterday"]), today)
    if words[-1] == "ago":
        return _unit(words[1].rstrip("s"), int(words[0]), today)
    if words[0] in ("this", "last") and len(words) == 2:
        return _unit(words[1], int(words[0] == "last"), today)
    if words[0] == "last":  # "last 3 months": this month and the two before it
        return _unit(words[2].rstrip("s"), int(words[1]) - 1, today)[0], today
    if words[0] in WEEKDAYS:
        back = (today.weekday() + 2) % 7 - WEEKDAYS.index(words[0])
        return _unit("day", back % 7, today)
    if words[0].isdigit() and len(words) == 1:
        return date(int(words[0]), 1, 1), date(int(words[0]), 12, 31)
    if words[0].isdigit():
        month = MONTHS.index(words[1]) + 1
        for year in range(today.year, today.year - 5, -1):  # 29 February can be years back
            try:
                day = date(year, month, int(words[0]))
            except ValueError:
                continue
            if day <= today:
                return day, day
        raise ValueError(" ".join(words))
    month = MONTHS.index(words[0]) + 1
    return _month(int(words[1]) if len(words) == 2 else today.year - (month > today.month), month)
