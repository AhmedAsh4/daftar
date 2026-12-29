"""python make_questions.py: writes questions/train.jsonl and questions/validation.jsonl from patterns/ and words.py.

Every question is invented. Each pattern goes to one side only, so validation measures wordings the model hasn't seen.
Questions equal or close to one in questions/test.jsonl or questions/final.jsonl are left out.
"""
import json
import random
import re
from collections import Counter, defaultdict
from difflib import SequenceMatcher
from multiprocessing import Pool
from pathlib import Path

import latin
import words
from form import FIELDS, meaning, names_in, plain, read, shown, write

HERE = Path(__file__).parent
SIZE = {"train": 14000, "validation": 1200}
LANGUAGES = {"ar": .38, "en": .22, "mixed": .16, "franco": .24}
KINDS = {"spent": .36, "received": .08, "compare": .12, "by_category": .10, "biggest": .10, "balances": .06, "none": .18}
VALIDATION_PATTERNS = .12
MOST_PER_PATTERN = 8
TOO_CLOSE = .85
# In the test questions, so never here: names as whole words, and wordings that would give the test away.
TEST_ONLY = ("yango|hardees|oscar|zooba|sephora|anghami|homzmart|pull&bear|hazem|dina|shaimaa|يانجو|هارديز|اوسكار|زوبا|انغامي|"
             "شيماء|حازم|adidas|nike|burger king|dominos|samsung|nada|sherif|tamer|rania|tailor|plants|el tarzy|اديداس|نايكي|برجر كينج|دومينوز|"
             "ندي|شريف|تامر|رانيا|خالتي|ترزي|الترزي|الجنايني|صيانه العربيه|وقف عليا|وقفت عليا|فصصلي|خريطه|مسرف|وجعت|draining|sitting|fork|طار|اتبخرت|وزعلي|اتقل|سحبت|واخد|بتخلص|damage|blown|takeaways|pricier|priciest|wasting|eats|raye7a|a8la")
TEST_ONLY = re.compile(rf"(?<!\w)(?:{TEST_ONLY})(?!\w)")
SLOT = re.compile(r"\{(\w+?)(?::(ar|en|franco))?(\?)?(?::(ar|en|franco))?\}")

X = {"ar": "لابتوب جديد|موبايل جديد|عربية|تلاجة|تذكرة سفر|ساعة|بلايستيشن 5|شقة|هدية غالية|تكييف|كاميرا|عجلة",
     "en": "a new laptop|a new phone|a car|a holiday|a PS5|new headphones|a bike|a TV|that jacket|a flight to Dubai|a watch|a camera",
     "franco": "laptop gedeed|mobile gedeed|3arabeya|sa3a|ps5|tallaga|tazkaret safar|camera"}
X_BARE = "laptop|iPhone|PS5|new phone|car|flight|smart watch|TV"
FUTURE = "next month|next week|this summer|by the end of the year|tomorrow|next year"
C_BARE = {"Groceries": "groceries|supermarket", "Eating out": "food|restaurants|coffee|lunch|delivery|cafes", "Transport": "transport|taxi|parking|rides",
          "Fuel": "fuel|petrol", "Bills": "bills|electricity|utilities", "Phone and internet": "internet|mobile|wifi", "Home": "rent|furniture",
          "Shopping": "shopping|clothes|shoes", "Health": "medicine|doctors|pharmacy", "Education": "courses|books|school|university",
          "Entertainment": "entertainment|cinema|games", "Subscriptions": "subscriptions", "Travel": "travel|flights|hotels",
          "Gifts and charity": "gifts|charity|donations", "Bank fees": "bank fees|fees"}
T_BARE = "gym|barber|nursery|laundry|cigarettes|flowers|car wash|insurance|hairdresser|padel|vape|dry cleaning"
P_FRANCO_F = "Sara|Mona|mama|Hoda|Nour|Salma|Yasmin|Mariam|o5ty|Hana|Laila|Farida|Heba".split("|")
# The categories people ask about most come up most.
WEIGHT = {"Eating out": 4, "Groceries": 3, "Transport": 3, "Bills": 3, "Shopping": 3, "Phone and internet": 2, "Health": 2,
          "Home": 2, "Fuel": 2, "Education": 2, "Subscriptions": 2, "Other": .25, "People": .5, "Bank fees": 1}


def patterns():
    """Every pattern as language, kind, name, words, and what it already says. The words are a list of choices for Arabic
    patterns turned into Franco, which keep the name of the pattern they come from."""
    seen = set()
    for language in LANGUAGES:
        kind = None
        for line in (HERE / "patterns" / f"{language}.txt").read_text("utf-8").splitlines():
            if re.fullmatch(r"\[\w+\]", line):
                kind = line[1:-1]
            elif line and not line.startswith("#") and (language, line) not in seen:
                seen.add((language, line))
                text, _, says = line.partition(" | ")
                says = dict([says.split("=")] if says else [])
                yield language, kind, text, text, says
                if language == "ar" and (choices := latin.turned(text)):
                    yield "franco", kind, text, choices, says


def category(pick, language, only=None):
    table = C_BARE if language == "bare" else {name: by[language] for name, by in words.CATEGORY.items()}
    options = {name: [w for w in listed.split("|") if only is None or (w in words.MASCULINE) == only]
               for name, listed in table.items()}
    names = [name for name in options if options[name]]
    name = pick.choices(names, [WEIGHT.get(n, 1.5) for n in names])[0]
    return pick.choice(options[name]), name


def digits(pick, number, language):
    return str(number).translate(str.maketrans("0123456789", "٠١٢٣٤٥٦٧٨٩")) if language == "ar" and pick.random() < .5 else str(number)


def period(pick, language, noun=False):
    """How a period is said, and what it means. Everyday ones come up most."""
    sort = pick.choices(["fixed", "month", "month year", "year", "weekday", "last n", "day", "n ago"], [58, 14, 3, 5, 5, 9, 4, 2])[0]
    month, weekday = pick.randrange(12), pick.randrange(7)
    name = words.MONTHS[language][month]
    in_ = {"ar": "في ", "en": "in ", "franco": pick.choice(["fe ", "f "])}[language]
    if sort == "month":
        if language == "ar" and pick.random() < .3:
            name = f"شهر {digits(pick, month + 1, 'ar')}" if pick.random() < .6 else f"شهر {name}"
        if language == "en" and pick.random() < .2:
            name = name[:3] if month != 4 else name
        if language == "franco" and pick.random() < .3:
            name = f"shahr {month + 1}"
        return ("" if noun else in_) + name, words.MONTHS["en"][month].lower()
    if sort in ("month year", "year"):
        year = pick.choice([2022, 2023, 2024, 2025, 2025, 2026])
        said = digits(pick, year, language)
        if sort == "year":
            said = {"ar": pick.choice([said, "سنة " + said]), "en": said, "franco": pick.choice([said, "sanet " + said])}[language]
            return ("" if noun else in_) + said, str(year)
        return ("" if noun else in_) + f"{name} {said}", f"{words.MONTHS['en'][month].lower()} {year}"
    if sort == "weekday":
        day = words.WEEKDAYS[language][weekday]
        say = {"ar": [f"يوم {day}", f"يوم {day}", f"يوم {day} اللي فات"], "en": [f"on {day}", f"on {day}", f"last {day}"],
               "franco": [f"yom {day}"]}[language]
        return pick.choice(say).replace("on ", "" if noun else "on ", 1), words.WEEKDAYS["en"][weekday].lower()
    if sort == "day":
        day = pick.randint(1, 28)
        if language == "en":
            said = pick.choice([f"{name} {day}", f"the {day}{'th' if day % 10 > 3 or day % 10 == 0 or day in (11, 12, 13) else ['st', 'nd', 'rd'][day % 10 - 1]} of {name}", f"{day} {name}"])
            return ("" if noun else "on ") + said, f"{day} {name.lower()}"
        said = {"ar": f"يوم {digits(pick, day, 'ar')} {name}" if pick.random() < .6 else "يوم " + digits(pick, f"{day}/{month + 1}", "ar"), "franco": f"yom {day} {name}"}[language]
        return said, f"{day} {words.MONTHS['en'][month].lower()}"
    if sort in ("last n", "n ago"):
        unit = pick.choices(["days", "weeks", "months", "years"], [4, 2, 6, 1])[0]
        number = pick.choice({"days": [3, 5, 7, 10, 14, 15, 20, 30, 45, 60, 90], "weeks": [2, 3, 4, 6, 8], "months": [3, 3, 4, 5, 6, 6, 8, 9, 10, 12], "years": [3, 5]}[unit])
        if sort == "n ago" and language == "en" and number < 13:
            return f"{number} {unit} ago", f"{number} {unit} ago"
        few = {"ar": {"days": "أيام", "weeks": "أسابيع", "months": "شهور", "years": "سنين"}, "franco": {"days": "ayam", "weeks": "asabee3", "months": "shohoor", "years": "seneen"}}
        many = {"ar": {"days": "يوم", "weeks": "أسبوع", "months": "شهر", "years": "سنة"}, "franco": {"days": "yom", "weeks": "esbo3", "months": "shahr", "years": "sana"}}
        if number == 2:
            number = 3
        if language == "en":
            return ("" if noun else pick.choice(["in ", "over ", ""])) + pick.choice(["the last ", "the past "]) + f"{number} {unit}", f"last {number} {unit}"
        unit_said = (few if number <= 10 else many)[language][unit]
        count = digits(pick, number, language)
        if language == "ar" and number in words.COUNTS_AR and pick.random() < .5:
            count = words.COUNTS_AR[number]
            unit_said = {"أيام": "تيام"}.get(unit_said, unit_said)
        last = {"ar": pick.choice(["آخر ", "آخر ", "في آخر "]), "franco": pick.choice(["akher ", "a5er "])}[language]
        return (last.replace("في ", "") if noun else last) + f"{count} {unit_said}", f"last {number} {unit}"
    adverb, after_noun, means = pick.choice(_by_meaning(language)[pick.choices(*_everyday(language))[0]])
    return (after_noun or adverb) if noun else adverb, means


def _by_meaning(language, cache={}):
    if language not in cache:
        cache[language] = defaultdict(list)
        for entry in words.FIXED[language]:
            cache[language][entry[2]].append(entry)
    return cache[language]


def _everyday(language):
    known = {"this month": 10, "last month": 10, "this week": 6, "last week": 6, "this year": 6, "last year": 5, "today": 4, "yesterday": 5, "all time": 4}
    meanings = list(_by_meaning(language))
    return meanings, [known.get(m, 1.5) for m in meanings]


PAIRS = [("this month", "last month", 6), ("this week", "last week", 4), ("this year", "last year", 4), ("today", "yesterday", 1),
         ("last month", "2 months ago", 1), ("month", "month", 7), ("this month", "month", 2), ("year", "year", 1)]


def pair(pick, language, alone):
    """Two periods to compare as (words, meaning). [alone]: only the second one is named, and the first is now."""
    def said(means):
        month = means.capitalize() in words.MONTHS["en"]
        if month:
            return words.MONTHS[language][words.MONTHS["en"].index(means.capitalize())], means
        if means.isdigit():
            return digits(pick, int(means), language), means
        entry = pick.choice([e for e in _by_meaning(language)[means] if not re.match(r"(في|من|خلال|على|طول|men|in|over|so far|since|year to|month to) ", e[1] or e[0])])
        return entry[1] or entry[0], means
    options = [p for p in PAIRS if not alone or p[0].startswith("this") or p[0] == "today"]
    first, second, _ = pick.choices(options, [p[2] for p in options])[0]
    if first == "last month" and not any(e[2] == "2 months ago" for e in words.FIXED[language]):
        first, second = "this month", "last month"
    if (first, second) == ("month", "month"):
        first, second = (m.lower() for m in pick.sample(words.MONTHS["en"], 2))
    elif second == "month":
        second = pick.choice(words.MONTHS["en"]).lower()
    elif first == "year":
        first, second = map(str, pick.sample([2022, 2023, 2024, 2025, 2026], 2))
    a, b = said(first), said(second)
    return (b, a) if not alone and pick.random() < .3 else (a, b)


def fill(pick, language, kind, text, says):
    """One question from a pattern with its form."""
    if not isinstance(text, str):
        text = " ".join(pick.choice(choices) for choices in text)
    form = {"kind": kind, **says}
    home = "ar" if language == "mixed" else language
    if "{A" in text or "{B" in text:
        speaks = re.search(r"\{[AB]:(\w+)", text)
        (a, when), (b, than) = pair(pick, speaks[1] if speaks else home, "{A" not in text)
        form.update(when=when, than=than)
    name = None

    def put(match):
        nonlocal name
        slot, optional = match[1], match[3]
        speaks = match[2] or match[4] or home
        choose = lambda table: pick.choice(table[speaks].split("|"))
        if slot in ("c", "cf", "cm", "ce"):
            said, means = category(pick, "bare" if slot == "ce" else speaks, {"cf": False, "cm": True}.get(slot) if speaks == "ar" else None)
            form["category"] = means
            return said
        if slot in ("w", "W"):
            if optional and pick.random() < .35:
                return ""
            said, form["when"] = period(pick, speaks, slot == "W")
            return said
        if slot in ("A", "B"):
            return a if slot == "A" else b
        if slot == "n" or slot in words.SORTS:
            said = name = choose(words.SORTS.get(slot, words.SHOPS))
            return said
        if slot in ("t", "te", "tm"):
            options = T_BARE.split("|") if slot == "te" else words.THINGS[speaks].split("|")
            said = name = pick.choice([o for o in options if slot != "tm" or speaks != "ar" or o in words.MASCULINE])
            return said
        if slot in ("p", "pm", "pf", "pe"):
            options = words.PEOPLE["en" if slot == "pe" else speaks].split("|")
            if slot != "p" and slot != "pe":
                male = (lambda o: o in words.MASCULINE) if speaks == "ar" else (lambda o: o not in P_FRANCO_F)
                options = [o for o in options if male(o) == (slot == "pm")]
            said = name = pick.choice(options)
            return said
        if slot == "k":
            return digits(pick, pick.choice([3, 5, 10]), speaks) if speaks != "ar" or pick.random() < .6 else pick.choice(["تلات", "خمس", "عشر"])
        if slot == "x":
            return choose(X)
        if slot == "xe":
            return pick.choice(X_BARE.split("|"))
        if slot == "f":
            return pick.choice(FUTURE.split("|"))
        if slot == "m":
            return digits(pick, pick.choice([20, 45, 50, 75, 100, 120, 200, 250, 350, 500, 1000, 1500]), speaks)
        if slot == "d":
            month = pick.choice(words.MONTHS[speaks])
            return {"en": f"{month} {pick.randint(1, 28)}"}.get(speaks, f"{digits(pick, pick.randint(1, 28), speaks)} {month}")
        raise KeyError(slot)

    question = SLOT.sub(put, text)
    question = re.sub(r"(?<!\S)ل(?=ال)", "ل", question)
    question = re.sub(r"(?<!\S)لال", "لل", question)  # ل + الجيم is written للجيم
    question = re.sub(r"\s+([؟?,])", r"\1", re.sub(r"\s+", " ", question)).strip()
    question = question.replace("the the ", "the ").replace("my my ", "my ").replace("my the ", "my ").replace("Show the ", "Show ")
    if kind == "none":
        return question, {"kind": "none"}
    if name:
        form["name"] = name if name in names_in(question) else re.sub("^ال", "", name)
    return question, {field: form[field] for field in FIELDS if field in form}


# People don't type like a book.
FRANCO = [("saraft", "sraft|sareft|saraft|sarraft"), ("daf3t", "dafa3t|dfa3t|daf3t"), ("kam", "kaam|kam"), ("3ala", "3la|3ala|ala"), ("fe", "fi|f|fy"),
          ("el", "il|el|al"), ("da", "dah|da"), ("aktar", "akter|2aktar|aktar"), ("eh", "eih|eh|2eh"), ("elly", "elli|ely|illi|elly"), ("men", "mn|min|men"),
          ("felosy", "flosy|floosy|felosi"), ("shahr", "shahr|4ahr"), ("7aga", "haga|7aga"), ("akher", "a5r|akher|akhr"), ("menny", "meny|menni"), ("masareef", "masarif|masareef")]
ARABIC = [("ده", "دا|دة|ده"), ("دي", "دى|ديه"), ("اللي", "الي|اللى|إللي"), ("إيه", "ايه|اية"), ("قد إيه", "قد ايه|اد ايه|أد إيه"), ("على", "علي"), ("أكتر", "اكتر|أكثر"),
          ("النهارده", "انهاردة|النهاردة"), ("امبارح", "إمبارح|امبارح"), ("دلوقتي", "دلوقت|دلوقتى"), ("الأسبوع", "الاسبوع")]


def roughen(pick, question, language, kept):
    def swap(text, table, chance):
        for word, others in table:
            if pick.random() < chance:
                text = re.sub(rf"(?<!\S){re.escape(word)}(?=[\s؟?]|$)", lambda _: pick.choice(others.split("|")), text)
        return text

    if language in ("ar", "mixed"):
        if pick.random() < .45:
            question = swap(question, ARABIC, .5)
        if pick.random() < .35:
            question = re.sub("[أإآ]", "ا", question)
        if pick.random() < .12:
            question = re.sub(r"ة(?=\s|؟|$)", "ه", question)
        if pick.random() < .08:
            question = re.sub(r"ي(?=\s|؟|$)", "ى", question)
    if language == "franco":
        question = swap(question, FRANCO, .45)
        fixed = set(kept.split()) | {name for names in (words.MONTHS["en"], words.MONTHS["franco"]) for name in names}
        question = " ".join(word if word in fixed or pick.random() > .12 else latin.more_spellings(pick, word) for word in question.split(" "))
        if pick.random() < .15:
            question = question.capitalize()
    if language == "en" and pick.random() < .4:
        question = question.lower()
    if pick.random() < .45:
        question = question.rstrip("؟?")
    if pick.random() < .07:  # one slip of the thumb, not in the name
        places = [m for m in re.finditer(r"[^\W\d]{5,}", question) if m[0].lower() not in kept.lower()]
        if places:
            spot = pick.choice(places)
            at = pick.randrange(spot.start() + 1, spot.end() - 2)
            swapped = pick.random() < .5
            question = question[:at] + (question[at + 1] + question[at] if swapped else "") + question[at + 1 + swapped:]
    return question


AROUND = {  # said before or after a question without changing it
    "ar": ("بقولك إيه|لو سمحت|معلش|يا ريت تقولي|بسرعة كده|يا معلم|طيب|من فضلك|يا دفتر|قولي", "لو سمحت|من فضلك|بسرعة|يا ريت|معلش"),
    "en": ("hey|hi|please|ok so|quick question|um|just wondering|Daftar", "please|thanks|roughly|if you can|again"),
    "mixed": ("بقولك|please|لو سمحت|hey|ok", "please|لو سمحت|thanks"),
    "franco": ("ba2olak eh|law sama7t|please|ma3lesh|tayeb|ya daftar|boss", "law sama7t|please|besor3a|ma3lesh"),
}


def around(pick, question, language):
    before, after = (part.split("|") for part in AROUND[language])
    if len(question.split()) > 2 and pick.random() < .07:
        question = f"{pick.choice(before)}{pick.choice([' ', '، ' if language == 'ar' else ', '])}{question}"
    if len(question.split()) > 2 and pick.random() < .04:
        question = f"{question.rstrip('?؟')} {pick.choice(after)}"
    return question


def name_as_written(question, name):
    """The name with the spelling it got in the question."""
    return next((n for n in names_in(question) if plain(n) == plain(name)), None)


def closest(question, others):
    best = 0.0
    for other in others:
        matcher = SequenceMatcher(None, question, other, autojunk=False)
        if matcher.real_quick_ratio() > best and matcher.quick_ratio() > best:
            best = max(best, matcher.ratio())
    return best


TEST = [plain(json.loads(line)["question"]) for name in ("test", "final")
        for line in (HERE / f"questions/{name}.jsonl").read_text("utf-8").splitlines()]


def closest_test(question):
    return closest(plain(question), TEST)


def main():
    pick = random.Random(30)
    groups, sides = defaultdict(list), {"train": defaultdict(list), "validation": defaultdict(list)}
    side_of = {}
    for entry in patterns():
        groups[entry[0], entry[1]].append(entry)
    for (language, kind), entries in groups.items():
        pick.shuffle(entries)
        own = [entry for entry in entries if isinstance(entry[3], str)]
        for place, entry in enumerate(own):
            side_of[language, entry[2]] = "validation" if place < max(2, len(own) * VALIDATION_PATTERNS) else "train"
        for entry in entries:  # a pattern turned into Franco stays on the side of the Arabic one
            side = side_of[language if isinstance(entry[3], str) else "ar", entry[2]]
            sides[side][language, kind].append(entry)

    known, dropped, spread = {}, Counter(), []
    for side, total in SIZE.items():
        made = {}
        for (language, kind), entries in sides[side].items():
            wanted, used, tries, rows = round(total * LANGUAGES[language] * KINDS[kind]), Counter(), 0, []
            while len(rows) < wanted * 1.05 + 3 and tries < len(entries) * MOST_PER_PATTERN * 4:
                _, _, name, text, says = entry = entries[tries % len(entries)]
                tries += 1
                if used[name] >= MOST_PER_PATTERN:
                    continue
                question, form = fill(pick, language, kind, text, says)
                question = shown(around(pick, roughen(pick, question, language, form.get("name", "")), language))
                key = plain(question)
                if "name" in form:
                    form["name"] = name_as_written(question, form["name"])
                    if not form["name"]:
                        dropped["name lost"] += 1
                        continue
                if key in known or not key:
                    dropped["seen before"] += 1
                    continue
                if TEST_ONLY.search(key):
                    dropped["test only words"] += 1
                    continue
                assert read(write(form)) == form, (question, form)
                known[key] = meaning(form)
                used[name] += 1
                rows.append({"question": question, "language": language, "form": form, "pattern": name})
            made[language, kind] = wanted, rows
        with Pool() as pool:
            close = iter(pool.map(closest_test, [row["question"] for _, rows in made.values() for row in rows], 64))
        kept = []
        for wanted, rows in made.values():
            rows = [row for row in rows if keep(next(close), spread, dropped)]
            kept += rows[:wanted]
        pick.shuffle(kept)
        with open(HERE / f"questions/{side}.jsonl", "w", encoding="utf-8", newline="\n") as file:
            file.writelines(json.dumps(row, ensure_ascii=False) + "\n" for row in kept)
        print(side, len(kept), "questions from", len({(r["language"], r["pattern"]) for r in kept}), "patterns")
        print("  ", dict(Counter(r["language"] for r in kept)), dict(Counter(r["form"]["kind"] for r in kept)))
    spread.sort()
    print("left out:", dict(dropped))
    print("closest test question, 0 to 1: half below", round(spread[len(spread) // 2], 2), "- 9 in 10 below", round(spread[len(spread) * 9 // 10], 2), "- most", round(spread[-1], 2))


def keep(close, spread, dropped):
    if close >= TOO_CLOSE:
        dropped["close to a test question"] += 1
        return False
    spread.append(close)
    return True


if __name__ == "__main__":
    main()
