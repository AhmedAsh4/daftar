# Ask Daftar: questions and models

[![Open in Colab](https://colab.research.google.com/assets/colab-badge.svg)](https://colab.research.google.com/github/AhmedAsh4/daftar/blob/ask-daftar-model/tools/ask/ask_daftar.ipynb)

The model turns a question into a short form. Daftar works out the dates and does the sums, so the model never sees or makes up an amount.

```
الأكل كلفني كام الأسبوع اللي فات؟

kind: spent
category: Eating out
when: last week
```

## The form

| Line | Says |
| --- | --- |
| `kind` | `spent`, `received`, `compare`, `by_category`, `biggest`, `balances`, or `none` when Daftar can't answer |
| `category` | One of Daftar's 17, when the question names a kind of spending. Coffee is Eating out and power is Bills, as in `Categories.kt` |
| `name` | A shop, a person or a thing with no category, like the gym. Always copied from the question |
| `when` | `last month`, `last 3 months`, `march 2025`, `thursday`. Left out when the question names no time, and Daftar shows this month |
| `than` | The period to compare with |

`dates.py` says which days each period stands for. A week starts on Saturday, "last 3 months" is this month and the two before it, and "Thursday" is the latest one. Daftar needs the same rules in Kotlin. It also has to match a name to payments in the other script, أوبر to UBER.

`none` covers advice, averages, counting, budgets, the future, old balances, exchange rates, spending by account, dates from one day to another, and orders such as "add 50 for a taxi".

## The questions

| File | Questions | For |
| --- | --- | --- |
| `questions/final.jsonl` | 248 | Scoring the second round. 93 Egyptian Arabic, 47 English, 40 in Latin letters, 30 mixed, 38 Daftar can't answer |
| `questions/test.jsonl` | 100 | Scoring the first round, kept to compare with |
| `questions/train.jsonl` | 14,000 | Training |
| `questions/validation.jsonl` | 1,201 | Picking the best pass while training |

All invented. The training questions come from about 3,900 wordings: the patterns in `patterns/`, filled with the words in `words.py`, and Arabic patterns turned into Latin letters word by word with `latin.py`. Typos and spelling variants are added. A pattern is in training or in validation, never both. No question equals a test question, any that comes close is left out, and some shops and people are only in the test.

The first round had 6,000 questions from 1,309 patterns. FunctionGemma knew them by heart after three passes (training loss 0.007, then 509 of 600 on validation and falling), so the second round adds wordings and not passes. The 248 were written before the new patterns, without looking at which of the first 100 the models missed.

To change the training questions, edit `patterns/`, `words.py` or `latin.py`, then:

```
python make_questions.py
python check.py
```

## The scores

`evaluate.py` runs each model with the llama.cpp that Daftar ships, and a grammar that allows only a valid form. An answer is right when Daftar would show the same screen, refused when the model says `none` to a question it could have answered, and wrong otherwise. `round_two.py` scores both rounds side by side, and shows what happens when Daftar refuses the answers the model is less sure of.

First round, on the first 100:

| Model | Right | Refused | Wrong |
| --- | --- | --- | --- |
| Qwen3.5 0.8B trained, Q8_0 | 88 | 5 | 7 |
| Qwen3.5 0.8B trained, Q4_K_M | 87 | 4 | 9 |
| FunctionGemma trained, Q4_K_M | 87 | 1 | 12 |
| FunctionGemma trained, Q8_0 | 87 | 0 | 13 |
| Word rules, no model | 59 | 14 | 27 |
| Best untrained model, Qwen2.5 1.5B | 19 | 0 | 81 |

FunctionGemma is under [Google's Gemma terms](https://huggingface.co/google/functiongemma-270m-it), which are not an open-source licence. Qwen3.5 is Apache 2.0.
