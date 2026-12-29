<p align="center"><img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png" width="112" alt=""></p>
<h1 align="center">Daftar دفتر</h1>
<p align="center">An Android app that reads bank messages on your phone and writes down what you spent. Made for Egypt, in Arabic and English.</p>
<p align="center"><a href="https://github.com/AhmedAsh4/daftar/releases/latest"><b>Download the latest version</b></a></p>

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="24%" alt="Home: what was spent this month, cash in hand and recent payments">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="24%" alt="Review: money back or income, and messages that look like payments">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="24%" alt="Budgets for the month and for each category">
  <img src="fastlane/metadata/android/ar/images/phoneScreenshots/1.png" width="24%" alt="The home screen in Arabic">
</p>

## What it does

- **Reads bank messages:** SMS, and the notifications of apps you choose, such as a payment app that sends no SMS.
- **Counts each payment once:** two messages about the same payment become one transaction. Money moved between your own accounts becomes a transfer, not spending.
- **Asks when it is not sure:** nothing it guessed counts until you say so, and it learns from your answers.
- **Tracks cash:** an evening notification asks what you spent, and you answer in it with "lunch 120, taxi 40".
- **Shared bills:** say which purchase someone paid you back for, and only your part counts.
- **Budgets:** for the month and for each category, with a warning at 80% and 100%.
- **Spending charts:** this month against the last one, month by month, day by day, and by category. They open from the total on Home.
- **Currencies and gold:** prices fetched daily, and what you are worth in total. Gold is the world price, so a shop in Egypt may ask for more or less.
- **Bills and installments:** what is coming up, linked to the bank message that pays it. Cash bills are written down on their day, and payments that repeat are noticed.
- **Import and export:** brings in your history from Wallet by BudgetBakers, and saves everything as a CSV file a spreadsheet can open.
- **Voice entry:** with an optional model that runs on the phone. Say "spent 250 on groceries yesterday from my card", in Arabic, English or both, and the amount, kind, account, place, category and day are filled in for you to check.
- **Home screen widget:** what you have, your month and your top three categories, each with a button to add to it. Amounts are hidden while app lock is on, unless you choose to show them.
- **Backups and app lock:** backups open only with your passphrase, and the lock is the phone's own.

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
3. If Android refuses SMS access, which it does on version 13 and later for apps installed from a file, open App info for Daftar, tap the three dots, then "Allow restricted settings". Then try again in Daftar.

A newer version installs over the old one and keeps your data.

## Privacy

What Daftar knows stays on your phone, in one database encrypted with SQLCipher. The key to it is itself encrypted with a key that never leaves the phone's keystore.

It goes online for two things only: exchange rates and gold prices once a day, and a model when you tap Download. Both are fixed public files, and the requests say nothing about you. All of that is in [one folder](app/src/main/kotlin/dev/ahmedashraaff/daftar/online), and the build fails if other code in this repository opens a connection.

Android's own cloud backup is switched off, so a lost phone means lost data unless you made a backup in Settings. Nobody can open a backup without its passphrase. A file you export is not encrypted, so anyone who gets it can read it.

## Permissions

| Permission | Why |
| --- | --- |
| Read and receive SMS | To see bank messages. Messages from other senders are not stored unless they name an amount of money. |
| Notification access | Only for the apps you pick. Notifications of other apps are dropped unread. |
| Show notifications | To ask about new transactions and cash. |
| Ignore battery optimisation | Many phones stop background apps, and then messages are only read when you open Daftar. |
| Microphone | For voice entry. Asked the first time you tap the microphone, which is only there once you add a speech model. Recordings are never saved. |
| Biometrics | For the app lock. |
| Internet | For exchange rates, gold prices and the recommended models. Android grants it without asking. |

All but the internet can be refused, and Daftar still works as a notebook you fill in by hand.

## How it reads a message

1. A parser for your bank reads the amount, the place and the account. No model is involved.
2. A message no parser knows goes to a small classifier, which decides whether it describes a payment. If so, Daftar asks you about it in Review.
3. If you added the message reading model, it suggests the amount and the place for that question.

<details>
<summary>How well the classifier works</summary>

A small model decides whether an unknown message describes a payment. It is logistic regression over pieces of words, 32 KB, trained by [`tools/classifier/train.py`](tools/classifier/train.py).

Tested on senders it had not seen, it caught 99.3% of 885 payment messages and wrongly asked about 2.3% of the others. Read those numbers with care: only 8 of the 72 payment senders and nearly all messages that are not payments come from one Egyptian inbox, the other payment senders are public parser examples, and the threshold was picked on the same scores. Trained without that inbox, it still caught 99.3% of the payments in it, but wrongly asked about 16.7% of the rest. So expect more wrong questions than 2.3% on another phone, rather than missed payments. On invented messages meant to fool it, such as declined payments and bills, it wrongly asked about 22%. That is why a guess is never counted before you confirm it, and why messages that name an amount are kept in a list even when the model says no.

It then learns from your answers in Review, on the phone. The shipped weights never change: a correction is worked out again from the messages you confirmed and dismissed, and is weakened or dropped when it would hide a payment you confirmed. Replaying that one inbox through weights that had never seen it, this cut wrong questions from 532 to 83 of 1,435 messages without missing any of the 28 payments. The settings were picked on the same messages, so expect less.

</details>

## Offline models

Both are optional, and Daftar works without them. It comes with the programs that run the models, [llama.cpp](https://github.com/ggml-org/llama.cpp), [whisper.cpp](https://github.com/ggml-org/whisper.cpp) and [TinyASR](https://github.com/dkaraush/tinyasr), but not with the models. Settings, Offline models downloads the recommended ones over Wi-Fi, checks them and sets them up. You can also add a file of your own:

| For | File |
| --- | --- |
| Message reading | An instruction-tuned language model as `.gguf`, 1 to 2 GB or smaller |
| Voice entry | A TinyASR model, `.tzf` or `.tzf.gz`, or a whisper.cpp model, `ggml-*.bin`. The recommended one is TinyASR's Arabic model (31 MB). On recordings of Egyptian Arabic it got 42% of words wrong where the best Whisper model got 58%, in a thirtieth of the time. It hears Arabic only: a sentence in English comes out empty or in Arabic letters. |

The language model only looks at messages no parser could read. It can answer with nothing but an amount and a place that stand in the message. You still confirm every one.

They need a 64-bit ARM phone with the ARMv8.2 dot product and half precision instructions, which most phones since about 2019 have, and enough memory: a file larger than half of it is refused. On 30 real messages from two Egyptian banks, the recommended reading model named the right amount every time and nearly always the right shop or person. It got the kind of payment wrong in 25 of them, so it is no longer asked: plain rules decide that. The voice model has not been measured on Egyptian Arabic yet.

## Build

Needs JDK 21, the Android SDK with NDK 28.2.13676358 and CMake 3.22.1, and Rust 1.85 or newer with the Android targets (`rustup target add aarch64-linux-android x86_64-linux-android`). llama.cpp and whisper.cpp are git submodules; TinyASR's source is in `native/tinyasr`.

```
git clone --recurse-submodules https://github.com/AhmedAsh4/daftar.git
cd daftar
./gradlew test :app:assembleDebug
```

`./gradlew :app:assemblePreview` builds an app that installs beside Daftar, with its own data. The Preview APK workflow does the same on GitHub.

[CONTRIBUTING.md](CONTRIBUTING.md) covers adding a bank, the tests and the rules for real messages.

## License

AGPL-3.0-only. The bank parsers are partly copied from [PennyWise AI](https://github.com/sarim2000/pennywiseai-tracker); see [NOTICE](NOTICE). llama.cpp and whisper.cpp are under the MIT license.
