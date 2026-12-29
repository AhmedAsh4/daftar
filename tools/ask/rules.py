"""Answers without a model: looks for known words. The score a model has to beat.

Written from the same word lists as the training questions. One change came after the first run on the 100: names that
are also everyday words, like منى (from me) and علي (on), no longer count. The 600 for validation have the same slip.
"""
import re

import words
from form import CATEGORIES, MONTHS, WEEKDAYS, names_in, plain, plain_name

_FIND = lambda *choices: re.compile(rf"(?<!\w)(?:{'|'.join(choices)})(?!\w)")
KIND = [
    ("none", _FIND("afford", "average", "how many times", "how often", "budget", "forecast", "will", "should", "add", "send", "remind", "rate",
                   "متوسط", "المتوسط", "كام مره", "ميزانيه", "الميزانيه", "ينفع", "اقدر", "الجاي", "سجل", "ضيف", "حول", "امسح", "فكرني", "ليه", "ازاي", "امتي",
                   "كان معايا", "رمضان", "kam marra", "a2dar", "ezay", "emta", "el gay", "ramadan", "budget")),
    ("compare", _FIND("compare", "vs", "versus", "than", "compared", "difference", "قارن", "قارنلي", "مقارنه", "الفرق", "ولا", "اكتر من", "اقل من", "زادت عن",
                      "زاد عن", "اعلي من", "وفرت عن", "2aren", "wala", "aktar men", "a2al men", "el far2")),
    ("by_category", _FIND("breakdown", "by category", "categories", "category", "where does my money go", "where did my money go", "most on", "التصنيف", "بالتصنيف",
                          "التصنيفات", "تصنيف", "فلوسي بتروح فين", "راحت فين", "راح فين", "اكتر حاجه", "betro7 fein", "ra7et fein", "aktar 7aga")),
    ("biggest", _FIND("biggest", "largest", "highest", "most expensive", "top", "اكبر", "اغلي", "اعلي", "akbar", "aghla", "a3la")),
    ("balances", _FIND("balance", "balances", "in my account", "in my accounts", "how much do i have", "رصيدي", "رصيد", "الرصيد", "معايا", "حساباتي", "فاضلي", "فاضل",
                       "raseedy", "rasidi", "ma3aya", "3andy")),
    ("received", _FIND("income", "earn", "earned", "receive", "received", "salary", "send me", "sent me", "came in", "دخلي", "الدخل", "جالي", "استلمت", "قبضت",
                       "بعتلي", "المرتب", "da5ly", "gali", "estalamt", "2abadt")),
    ("spent", _FIND("spend", "spent", "spending", "pay", "paid", "cost", "total", "how much", "صرفت", "دفعت", "مصاريف", "مصاريفي", "كام", "بكام", "اجمالي", "بعت",
                    "حولت", "saraft", "daf3t", "masareef", "kam", "bekam")),
]
_PERIODS = sorted(((plain(said), means) for entries in words.FIXED.values() for adverb, noun, means in entries
                   for said in {adverb, noun} - {""}), key=lambda pair: -len(pair[0]))
_PERIODS += [(plain(name), names[i].lower()) for names in [words.MONTHS["en"]] for table in words.MONTHS.values() for i, name in enumerate(table)]
_PERIODS += [(plain(name), WEEKDAYS[i]) for table in words.WEEKDAYS.values() for i, name in enumerate(table)]
_CATEGORIES = sorted(((plain_name(said), name) for name, by in words.CATEGORY.items() for listed in by.values() for said in listed.split("|")),
                     key=lambda pair: -len(pair[0]))
_NAMES = {plain_name(name) for group in (words.SHOPS, words.PEOPLE, words.THINGS) for listed in group.values() for name in listed.split("|")}
_NAMES -= {"مني", "علي", "total", "نور", "we", "وي", "orange"}
_UNITS = {"days?|ايام|يوم|ayam|yom": "days", "weeks?|اسابيع|اسبوع|asabee3": "weeks", "months?|شهور|شهر|shohoor|shahr": "months"}


def _periods(text):
    found = []
    for units, unit in _UNITS.items():
        for match in re.finditer(rf"(?:last|past|اخر|akher|a5er) (\d+) (?:{units})(?!\w)", text):
            found.append((match.start(), f"last {match[1]} {unit}"))
            text = text.replace(match[0], " " * len(match[0]))
    for said, means in _PERIODS:
        for match in re.finditer(rf"(?<!\w)[بول]?{re.escape(said)}(?!\w)", text):
            found.append((match.start(), means))
            text = text[:match.start()] + " " * len(match[0]) + text[match.end():]
    for match in re.finditer(r"(?<!\w)20\d\d(?!\w)", text):
        found.append((match.start(), match[0]))
    return [means for _, means in sorted(found)]


def answer(question):
    text = plain(question)
    kind = next((kind for kind, pattern in KIND if pattern.search(text)), "none")
    form = {"kind": kind}
    if kind in ("none", "balances"):
        return form
    periods = _periods(text)
    if kind == "compare":
        if not periods:
            return {"kind": "none"}
        now = {"yesterday": "today", "last week": "this week", "last year": "this year"}.get(periods[-1], "this month")
        form.update(when=periods[0] if len(periods) > 1 else now, than=periods[-1])
    elif periods:
        form["when"] = periods[0]
    if kind != "by_category":
        name = next((n for n in names_in(question) if plain_name(n) in _NAMES), None)
        found = next((name for said, name in _CATEGORIES if re.search(rf"(?<!\w)(?:[وبل]?ال|el |لل)?{re.escape(said)}(?!\w)", text)), None)
        if name:
            form["name"] = name
        elif found:
            form["category"] = found
    return form


assert set(MONTHS) <= {means for _, means in _PERIODS} and {name for _, name in _CATEGORIES} <= set(CATEGORIES)
