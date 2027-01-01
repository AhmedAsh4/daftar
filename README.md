<p align="center"><img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png" width="112" alt=""></p>
<h1 align="center">Daftar دفتر</h1>
<p align="center">An offline spending tracker for Egypt. It reads your bank's SMS on your phone and writes down what you spent, in Arabic and English.</p>
<p align="center"><a href="https://github.com/AhmedAsh4/daftar/releases/latest"><b>Download the latest version</b></a></p>

<p align="center">
  <img src="docs/demo.webp" width="360" alt="A 28 second demo: bank messages become a spending chart, a payment is opened to read the message it came from, Ask Daftar shows what cost the most, and a ride is added by hand">
</p>

## What it does

<p align="center">
  <img src="docs/chart.webp" width="24%" alt="From SMS to spending chart: Home shows each account and the month by category">
  <img src="docs/message.webp" width="24%" alt="See the original text: a payment open on the message the bank sent">
  <img src="docs/ask.webp" width="24%" alt="What cost the most? Ask Daftar answers with spending by category">
  <img src="docs/add.webp" width="24%" alt="Add a ride for EGP 74: a category, an amount and an account">
</p>

- **Reads bank messages:** the SMS your bank sends, as they arrive. Shops it knows get a category, so Uber goes under Transport, and the chart on Home updates.
- **Shows where a number came from:** open a payment and tap Message to read what the bank sent.
- **Quick add:** tap +, pick a category and an account, type the amount and save. One tap undoes it.
- **Counts each payment once:** two messages about the same payment become one transaction. Money moved between your own accounts becomes a transfer, not spending.
- **Splits InstaPay fees:** 50.50 sent over InstaPay becomes 50 to the person and a 0.50 fee under Bank fees. Where the total does not show the fee, the payment stays whole.
- **Asks when it is not sure:** nothing it guessed counts until you say so, and it learns from your answers.
- **Tracks cash:** an evening notification asks what you spent, and you answer in it with "lunch 120, taxi 40".
- **Shared bills:** say which purchase someone paid you back for, and only your part counts.
- **Budgets:** for the month and for each category, with a warning at 80% and 100%.
- **Free until payday:** what you have, less the bills due before your next salary, on Home.
- **Spending charts:** this month against the last one, month by month, day by day, and by category. They open from the total on Home.
- **Currencies and gold:** prices fetched daily, and what you are worth in total. Gold is the world price, so a shop in Egypt may ask for more or less.
- **Bills and installments:** what is coming up, linked to the bank message that pays it. Cash bills are written down on their day, and payments that repeat are noticed.
- **Import and export:** brings in your history from Wallet by BudgetBakers, and saves everything as a CSV file a spreadsheet can open.
- **Ask Daftar:** type "how much did I spend on Uber last month?", in Arabic, English or a mix, from the bar on Home. You see what it understood and can change any part with a tap, and when it is not sure it asks first. Typing needs a 253 MB model, which runs on the phone. Five ready questions work without it.
- **Voice entry:** tap the microphone and say "spent 250 on groceries yesterday from my card" in Arabic. The amount, kind, account, place, category and day are filled in for you to check. The first tap offers the model it needs, 33 MB, which runs on the phone.
- **Home screen widgets:** six of them. One has what you have, your month and your top three categories, each with a button to add to it. The others are a bar to ask, speak or add, what is free until payday, the limits you are closest to, the month as a ring, and your last three transactions. Amounts are hidden while app lock is on, unless you choose to show them.
- **Shortcuts:** hold the icon to ask, speak or add.
- **Backups and app lock:** backups open only with your passphrase and can go to a folder you choose every week, and the lock is the phone's own.

## Banks

| Bank | Checked against real messages |
| --- | --- |
| Crédit Agricole Egypt | yes |
| National Bank of Egypt | yes |
| Housing and Development Bank | yes |
| Egypt Post | yes |
| CIB, Banque Misr, Mashreq Egypt, Arab Bank | not yet |

Is yours missing or wrong? Settings can share a message with its digits replaced by random ones. [CONTRIBUTING.md](CONTRIBUTING.md) explains how a parser is added.

## Install

Daftar needs Android 10 or later and a 64-bit ARM phone.

1. Download the `.apk` file from the [latest release](https://github.com/AhmedAsh4/daftar/releases/latest) and open it on the phone.
2. Open Daftar and allow SMS access. It starts at zero. To add what is already in your messages, open Settings, then Import.
3. If Android refuses SMS access, which it does on version 15 and later for apps installed from a file, Daftar shows the two taps that allow it: in App info, the three dots, then "Allow restricted settings".

A newer version installs over the old one and keeps your data.

## Privacy

What Daftar knows stays on your phone, in one database encrypted with SQLCipher. The key to it is itself encrypted with a key that never leaves the phone's keystore.

It goes online for two things only: exchange rates and gold prices once a day, and a model when you tap Download. Both are fixed public files, and the requests say nothing about you. All of that is in [one folder](app/src/main/kotlin/dev/ahmedashraaff/daftar/online), and the build fails if other code in this repository opens a connection.

Android's own cloud backup is switched off, so a lost phone means lost data unless you made a backup in Settings and keep it somewhere else. Daftar can also save one every week, in a folder you choose, such as one on an SD card. Nobody can open a backup without its passphrase. The passphrase is stored nowhere. For weekly backups Daftar keeps a key made from it on the phone, locked by Android's Keystore. A file you export is not encrypted, so anyone who gets it can read it.

## Permissions

| Permission | Why |
| --- | --- |
| Read and receive SMS | To see bank messages. Messages from other senders are not stored unless they name an amount of money. |
| Show notifications | To ask about new transactions and cash. |
| Ignore battery optimisation | Many phones stop background apps, and then messages are only read when you open Daftar. |
| Microphone | For voice entry. Asked the first time you speak. Recordings are never saved. |
| Biometrics | For the app lock. |
| Internet | For exchange rates, gold prices and the models. Android grants it without asking. |

All but the internet can be refused, and Daftar still works as a notebook you fill in by hand.

## How it reads a message

1. A parser for your bank reads the amount, the place and the account. No model is involved.
2. A message no parser knows goes to a small classifier, which decides whether it describes a payment. If so, plain rules guess the amount and whether money came in or went out, and Daftar asks you about it in Review.

<details>
<summary>How well the classifier works</summary>

A small model decides whether an unknown message describes a payment. It is logistic regression over pieces of words, 32 KB, trained by [`tools/classifier/train.py`](tools/classifier/train.py).

Tested on senders it had not seen, it caught 99.3% of 885 payment messages and wrongly asked about 2.3% of the others. Read those numbers with care: only 8 of the 72 payment senders and nearly all messages that are not payments come from one Egyptian inbox, the other payment senders are public parser examples, and the threshold was picked on the same scores. Trained without that inbox, it still caught 99.3% of the payments in it, but wrongly asked about 16.7% of the rest. So expect more wrong questions than 2.3% on another phone, rather than missed payments. On invented messages meant to fool it, such as declined payments and bills, it wrongly asked about 22%. That is why a guess is never counted before you confirm it, and why messages that name an amount are kept in a list even when the model says no.

It then learns from your answers in Review, on the phone. The shipped weights never change: a correction is worked out again from the messages you confirmed and dismissed, and is weakened or dropped when it would hide a payment you confirmed. Replaying that one inbox through weights that had never seen it, this cut wrong questions from 532 to 83 of 1,435 messages without missing any of the 28 payments. The settings were picked on the same messages, so expect less.

</details>

## The model behind Ask Daftar

The model only turns a question into a short form, such as "spent, Groceries, last month". It never sees a payment. Daftar's own code works out the dates and does the sums, the same way as on Home, so a number can be about the wrong thing but not made up. What it understood is always on the screen.

It is Google's FunctionGemma 270M, trained on 14,000 invented questions in Egyptian Arabic, English, a mix of both and Franco. On 248 new questions, also invented, it got 200 right and 36 wrong. When it is less than 95% sure, Daftar shows its guess as a question instead of an answer, which leaves 10 wrong answers without a warning. Egyptian Arabic is its weakest: 66 of 93. The questions, the training and the scores are in [tools/ask](https://github.com/AhmedAsh4/daftar/tree/ask-daftar-model/tools/ask) on their own branch.

The model is not part of the app and not under its licence. It is fetched over Wi-Fi when you ask for it, from [its page on Hugging Face](https://huggingface.co/ahmedashraaff/daftar-ask-functiongemma-270m), checked and set up. [Google's Gemma terms](https://ai.google.dev/gemma/terms) apply to it. [llama.cpp](https://github.com/ggml-org/llama.cpp) runs it.

## The voice model

Voice entry is optional, and Daftar works without it. It comes with the program that runs the speech model, [TinyASR](https://github.com/dkaraush/tinyasr), but not with the model. The microphone offers it, and so does Settings, Offline models. It is fetched over Wi-Fi, checked and set up.

That is TinyASR's Arabic model (31 MB). On ten recordings of Egyptian Arabic it got 42% of words wrong where the best Whisper model got 58%, in a thirtieth of the time. It hears Arabic only: a sentence in English comes out empty or in Arabic letters.

Both models need a 64-bit ARM phone with the ARMv8.2 dot product and half precision instructions, which most phones since about 2019 have, and enough memory: a file larger than half of it is refused.

Up to 0.5.0 llama.cpp ran an optional model that suggested an amount and a place for messages no parser knows. An update removes that model from the phone.

## Build

Needs JDK 21, the Android SDK with NDK 28.2.13676358 and CMake 3.22.1, and Rust 1.85 or newer with the Android targets (`rustup target add aarch64-linux-android x86_64-linux-android`). llama.cpp is a git submodule; TinyASR's source is in `native/tinyasr`.

```
git clone --recurse-submodules https://github.com/AhmedAsh4/daftar.git
cd daftar
./gradlew test :app:assembleDebug
```

`./gradlew :app:assemblePreview` builds an app that installs beside Daftar, with its own data. The Preview APK workflow does the same on GitHub.

[CONTRIBUTING.md](CONTRIBUTING.md) covers adding a bank, the tests and the rules for real messages.

## License

AGPL-3.0-only. The bank parsers are partly copied from [PennyWise AI](https://github.com/sarim2000/pennywiseai-tracker); see [NOTICE](NOTICE). llama.cpp is under the MIT license.
