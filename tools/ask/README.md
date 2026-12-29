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
| `questions/test.jsonl` | 100 | Scoring only. 40 Egyptian Arabic, 25 English, 15 mixed, 10 in Latin letters, 10 Daftar can't answer |
| `questions/train.jsonl` | 6,000 | Training |
| `questions/validation.jsonl` | 600 | Picking the best pass while training |

All invented. The training questions come from 1,309 sentence patterns in `patterns/`, filled with the words in `words.py`, with typos and spelling variants added. A pattern is in training or in validation, never both. No question equals one of the 100, any that comes close is left out, and the shops and people in the 100 are not in the training words.

6,000 because a study that trained this size of model to read bank payments used 6,125 ([arXiv 2606.08051](https://arxiv.org/abs/2606.08051)), and it keeps each pattern to about five questions. The last cell of the notebook shows whether more would help.

To change the training questions, edit `patterns/` or `words.py`, then:

```
python make_questions.py
python check.py
```

## The scores

`evaluate.py` runs each model with the llama.cpp that Daftar ships, and a grammar that allows only a valid form. An answer is right when Daftar would show the same screen, refused when the model says `none` to a question it could have answered, and wrong otherwise.

Plain word rules, with no model, get 59 right, 14 refused and 27 wrong.

FunctionGemma is under [Google's Gemma terms](https://huggingface.co/google/functiongemma-270m-it), which are not an open-source licence. Qwen3.5 is Apache 2.0.
