"""The form a question to Daftar turns into, and how an answer is marked.

The model fills in the form and never sees a payment. Daftar's own code works out the dates and does the sums.

    kind: spent
    category: Eating out
    when: last month

One line per field, in the order of FIELDS, and a field that the question says nothing about is left out.
"""
import re

KINDS = ("spent", "received", "compare", "by_category", "biggest", "balances", "none")
FIELDS = ("kind", "category", "name", "when", "than")
# Same names as STARTER_CATEGORIES in app/src/main/kotlin/dev/ahmedashraaff/daftar/data/Categories.kt.
CATEGORIES = ("Groceries", "Eating out", "Transport", "Fuel", "Bills", "Phone and internet", "Home", "Shopping",
              "Health", "Education", "Entertainment", "Subscriptions", "Travel", "Gifts and charity", "People",
              "Bank fees", "Other")
MONTHS = ("january", "february", "march", "april", "may", "june", "july", "august", "september", "october",
          "november", "december")
WEEKDAYS = ("saturday", "sunday", "monday", "tuesday", "wednesday", "thursday", "friday")
TAKES = {"spent": {"category", "name", "when"}, "received": {"category", "name", "when"},
         "compare": {"category", "name", "when", "than"}, "by_category": {"when"},
         "biggest": {"category", "name", "when"}, "balances": set(), "none": set()}

_ONE = "|".join
WHEN = re.compile(rf"today|yesterday|all time|(?:this|last) (?:week|month|year)"
                  rf"|last (?:[2-9]|[1-9]\d) (?:days|weeks|months|years)"
                  rf"|(?:[2-9]|[1-9]\d) (?:days|weeks|months|years) ago"
                  rf"|(?:[1-9]|[12]\d|3[01]) (?:{_ONE(MONTHS)})|(?:{_ONE(MONTHS)})(?: 20\d\d)?|20\d\d|{_ONE(WEEKDAYS)}")


def write(form):
    return "\n".join(f"{field}: {form[field]}" for field in FIELDS if form.get(field))


def read(answer):
    """The form in an answer, or None when it is not one."""
    form = {}
    for line in answer.strip().splitlines():
        field, colon, value = line.partition(": ")
        if not colon or field not in FIELDS or field in form or not value.strip():
            return None
        form[field] = value.strip()
    kind = form.get("kind")
    if kind not in KINDS or set(form) - {"kind"} - TAKES[kind]:
        return None
    if form.get("category", CATEGORIES[0]) not in CATEGORIES:
        return None
    if any(field in form and not WHEN.fullmatch(form[field]) for field in ("when", "than")):
        return None
    return form


# A name is copied from the question, so a model can pick the wrong words but never make some up.
LONGEST_NAME = 4
_SIGNS = re.compile(r"[<>|\[\]\"\\\n]")
_EDGES = " .,،؛;:!?؟'’“”«»()-ـ"
_ATTACHED = ("لل", "لـ", "بـ", "الـ", "وال", "بال", "ل", "ب", "و", "ف", "ع")


def shown(question):
    """The question as the model gets to see it: one line, without the signs that could end its turn."""
    return re.sub(r"\s+", " ", _SIGNS.sub(" ", question[:300])).strip()


def names_in(question):
    """Every run of up to four words, also without the letters that Arabic attaches to the first one."""
    words, found = shown(question).split(" "), {}
    for size in range(1, LONGEST_NAME + 1):
        for start in range(len(words) - size + 1):
            run = " ".join(words[start:start + size]).strip(_EDGES)
            for name in [run, re.sub(r"['’]s$", "", run)] + [run[len(p):] for p in _ATTACHED if run.startswith(p)]:
                name = name.strip(_EDGES)
                if len(name) >= 2 and re.search(r"[^\W\d_]", name):
                    found[name] = None
    return list(found)


def grammar(question):
    """The only answers allowed for this question, in the notation of llama.cpp."""
    quoted = lambda values: " | ".join(f'"{value}"' for value in values)
    return f'''root ::= "kind: " (total | compare | category-list | "balances" | "none")
total ::= ("spent" | "received" | "biggest") what when?
compare ::= "compare" what when "\\nthan: " period
category-list ::= "by_category" when?
what ::= ("\\ncategory: " category)? ("\\nname: " name)?
when ::= "\\nwhen: " period
category ::= {quoted(CATEGORIES)}
name ::= {quoted(names_in(question)) or '"-"'}
period ::= "today" | "yesterday" | "all time" | ("this " | "last ") one | "last " count " " many | count " " many " ago" | (day " ")? month | month " " year | year | {quoted(WEEKDAYS)}
one ::= "week" | "month" | "year"
many ::= "days" | "weeks" | "months" | "years"
count ::= [2-9] | [1-9] [0-9]
day ::= [1-9] | [12] [0-9] | "30" | "31"
month ::= {quoted(MONTHS)}
year ::= "20" [0-9] [0-9]
'''


# Marking: two forms are the same when Daftar would show the same screen for both.
_MARKS = re.compile("[\u064b-\u0652\u0640\u200e\u200f]")
_SAME = str.maketrans("أإآىة٠١٢٣٤٥٦٧٨٩", "ااايه0123456789")


def plain(text):
    text = _MARKS.sub("", text.lower()).translate(_SAME)
    return re.sub(r"\s+", " ", re.sub(r"[^\w\s&+]", "", text)).strip()


def plain_name(name):
    return re.sub(r"^(?:ال(?=\w{2})|(?:el|al|il|the) )", "", plain(name))


def _unit(period):
    for unit in ("week", "year", "day"):
        if unit in period and period not in WEEKDAYS:
            return unit
    return "year" if period.isdigit() else "month"


def meaning(form):
    kind, form = form["kind"], dict(form)
    if kind in ("balances", "none"):
        return (kind,)
    if kind == "compare":
        now = {"week": "this week", "month": "this month", "year": "this year", "day": "today"}
        before = {"week": "last week", "month": "last month", "year": "last year", "day": "yesterday"}
        than = form.get("than") or before[_unit(form.get("when", "this month"))]
        when = frozenset((form.get("when") or now[_unit(than)], than))
    else:
        when = form.get("when", "this month")  # what Daftar shows when no dates are named
    return kind, form.get("category"), plain_name(form.get("name", "")), when


def mark(expected, answer):
    """'right', 'refused' when it could have been answered, or 'wrong': a believable answer to another question."""
    given = read(answer) if isinstance(answer, str) else answer
    if given is None:
        given = {"kind": "none"}  # Daftar says it can't answer when it can't read the form
    if meaning(given) == meaning(expected):
        return "right"
    return "refused" if given["kind"] == "none" else "wrong"
