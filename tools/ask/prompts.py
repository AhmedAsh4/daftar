"""How each model is asked.

A trained model gets the question alone, in the exact words that asked() in app/src/main/cpp/engine.cpp puts around it,
so the trained file runs in Daftar without changing the engine. An untrained one gets the rules and examples as well.
"""
import re

from form import CATEGORIES, KINDS, TAKES, names_in, read, shown, write

TRAINED = {
    "qwen": ("<|im_start|>user\n{}<|im_end|>\n<|im_start|>assistant\n", "<|im_end|>"),
    "functiongemma": ("<start_of_turn>user\n{}<end_of_turn>\n<start_of_turn>model\n", "<end_of_turn>"),
}


def trained_prompt(family, question):
    return TRAINED[family][0].format(shown(question))


EXAMPLES = [
    ("صرفت كام على المطاعم الشهر اللي فات؟", {"kind": "spent", "category": "Eating out", "when": "last month"}),
    ("How much did I pay Careem in March?", {"kind": "spent", "name": "Careem", "when": "march"}),
    ("دخلي كام السنة دي", {"kind": "received", "when": "this year"}),
    ("بصرف على النت أكتر من الشهر اللي فات؟", {"kind": "compare", "category": "Phone and internet", "when": "this month", "than": "last month"}),
    ("felosy betro7 fein?", {"kind": "by_category"}),
    ("أكبر transaction في كارفور آخر ٣ شهور", {"kind": "biggest", "name": "كارفور", "when": "last 3 months"}),
    ("saraft kam 3ala el gym embare7", {"kind": "spent", "name": "gym", "when": "yesterday"}),
    ("رصيدي كام؟", {"kind": "balances"}),
    ("Can I afford a new laptop?", {"kind": "none"}),
    ("كام مرة ركبت أوبر؟", {"kind": "none"}),
]

RULES = f"""You turn a question about someone's own money into a form. The question can be in Egyptian Arabic, English, both, or Arabic in Latin letters.

kind: spent (a total they paid), received (a total they got), compare (two periods), by_category (where the money goes), biggest (the largest payments), balances (what is in the accounts now), or none (anything else, such as advice, averages, counting, budgets, the future, exchange rates or an order to do something)
category: only when the question names a kind of spending, one of {", ".join(CATEGORIES)}. Coffee is Eating out, electricity and water are Bills
name: only when it names a shop, a person or a thing with no category, copied exactly from the question
when: only when it names a time: today, yesterday, this or last week, month or year, last 3 months, 2 days ago, 5 march, march, march 2025, 2025, thursday, or all time
than: only for compare, the period to compare with

Write one line for each part, and leave out the parts the question doesn't name."""


def rules_prompt(question):
    examples = "\n\n".join(f"Question: {asked}\n{write(form)}" for asked, form in EXAMPLES)
    return f"{RULES}\n\n{examples}\n\nQuestion: {shown(question)}"


# Untrained FunctionGemma knows one way to answer: calling a function.
_ABOUT = {
    "category": {"type": "string", "enum": list(CATEGORIES), "description": "The kind of spending, only when the question names one."},
    "name": {"type": "string", "description": "The shop, person or thing, copied from the question, only when it names one."},
    "when": {"type": "string", "description": "The time, only when the question names one: today, yesterday, this week, last month, last 3 months, march, 2025, thursday, all time."},
    "than": {"type": "string", "description": "The time to compare with, written like when."},
}
_DOES = {
    "spent": "Total money the user paid.", "received": "Total money the user received.", "compare": "Compares spending between two times.",
    "by_category": "Shows which categories the money went to.", "biggest": "Lists the largest payments.",
    "balances": "Shows how much money is in the user's accounts now.",
    "none": "For anything else: advice, averages, counts, budgets, the future, exchange rates or orders.",
}
TOOLS = [{"type": "function", "function": {"name": kind, "description": _DOES[kind], "parameters": {
    "type": "object", "properties": {field: _ABOUT[field] for field in _ABOUT if field in TAKES[kind]},
    "required": ["than"] if kind == "compare" else []}}} for kind in KINDS]
DEVELOPER = "You are a model that can do function calling with the following functions"


def call_grammar(question):
    from form import grammar
    period = "\n".join(line for line in grammar(question).splitlines() if re.match("category |name |period |one |many |count |day |month |year ", line))
    kinds = " | ".join(f'"{kind}{{" ({kind.replace("_", "-")}-arg ("," {kind.replace("_", "-")}-arg)*)? "}}"' if TAKES[kind] else f'"{kind}{{}}"' for kind in KINDS)
    args = "\n".join(f'{kind.replace("_", "-")}-arg ::= {" | ".join(f"{field}-arg" for field in _ABOUT if field in TAKES[kind])}' for kind in KINDS if TAKES[kind])
    return f'''root ::= "<start_function_call>call:" ({kinds}) "<end_function_call>"
{args}
category-arg ::= "category:<escape>" category "<escape>"
name-arg ::= "name:<escape>" name "<escape>"
when-arg ::= "when:<escape>" period "<escape>"
than-arg ::= "than:<escape>" period "<escape>"
{period}
'''


def read_call(answer):
    """The form in a function call, which may have lost its <escape> marks on the way."""
    match = re.search(r"call:(\w+)\{(.*?)\}", answer, re.S)
    if not match:
        return None
    form = {"kind": match[1]}
    for field, value in re.findall(r"(category|name|when|than):(.*?)(?=,(?:category|name|when|than):|$)", match[2].replace("<escape>", ""), re.S):
        form.setdefault(field, value)
    return read(write(form))


assert all(read(write(form)) == form and form.get("name", names_in(asked)[0]) in names_in(asked) for asked, form in EXAMPLES)
