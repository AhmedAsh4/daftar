# Daftar (دفتر)

A spending record for Egypt. Daftar reads bank messages on your phone, books what you spent, and asks you when it is not sure. In Arabic and English.

It does not ask for the internet permission, so it cannot send your data anywhere. The build fails if that permission ever appears.

**Status:** early development. Nothing is released yet.

## What it does

- Reads bank SMS, and the notifications of apps you choose, such as a payment app that sends no SMS.
- Books one transaction when two messages describe the same payment, and one transfer when money moves between your own accounts.
- Asks about messages it has no parser for. Nothing it guessed counts until you say so.
- Tracks cash: an evening notification asks what you spent, and you answer in it with "lunch 120, taxi 40".
- Budgets for the month and for each category, with a warning at 80% and 100%.
- Foreign currencies and gold, with prices you type in, and what you are worth in total.
- Installments: what is still to be paid, and what is due this month. The payments themselves count when the bank reports them.
- Voice entry, and better guesses about unknown messages, with model files you add yourself. Both run on the phone.
- Backups locked with a passphrase, and an app lock that uses the phone's own.

## Banks

| Bank | Checked against real messages |
| --- | --- |
| Crédit Agricole Egypt | yes |
| National Bank of Egypt | yes |
| Housing and Development Bank | yes |
| Egypt Post | yes |
| CIB, Banque Misr, Mashreq Egypt, Arab Bank | not yet |

Is yours missing or wrong? Settings can share a message with its digits replaced by random ones. [CONTRIBUTING.md](CONTRIBUTING.md) explains how a parser is added.

## Permissions

| Permission | Why |
| --- | --- |
| Read and receive SMS | To see bank messages. Messages from other senders are not stored unless they name an amount of money. |
| Notification access | Only for the apps you pick. Notifications of other apps are dropped unread. |
| Show notifications | To ask about new transactions and cash. |
| Ignore battery optimisation | Many phones stop background apps, and then messages are only read when you open Daftar. |
| Microphone | For voice entry. Asked the first time you tap the microphone, which is only there once you add a speech model. Recordings are never saved. |
| Biometrics | For the app lock. |

Every one can be refused, and Daftar still works as a notebook you fill in by hand. Android may also list network state, which the scheduling library asks for and which cannot send anything.

On Android 13 and later, apps installed from a file must first be allowed under App info, the three dots, "Allow restricted settings".

## Where the data is

In one database on the phone, encrypted with SQLCipher. The key to it is itself encrypted with a key that never leaves the phone's keystore. Android's own cloud backup is switched off, so a lost phone means lost data unless you made a backup in Settings. Nobody can open a backup without its passphrase.

## Messages without a parser

A small model decides whether an unknown message describes a payment. It is logistic regression over pieces of words, 32 KB, trained by [`tools/classifier/train.py`](tools/classifier/train.py).

Tested on senders it had not seen, it caught 99.3% of 885 payment messages and wrongly asked about 2.3% of the others. Read those numbers with care: only 8 of the 72 payment senders and nearly all messages that are not payments come from one Egyptian inbox, the other payment senders are public parser examples, and the threshold was picked on the same scores. Trained without that inbox, it still caught 99.3% of the payments in it, but wrongly asked about 16.7% of the rest. So expect more wrong questions than 2.3% on another phone, rather than missed payments. On invented messages meant to fool it, such as declined payments and bills, it wrongly asked about 22%. That is why a guess is never counted before you confirm it, and why messages that name an amount are kept in a list even when the model says no.

## Offline models

Both are optional, and Daftar works without them. It comes with the programs that run the models, [llama.cpp](https://github.com/ggml-org/llama.cpp) and [whisper.cpp](https://github.com/ggml-org/whisper.cpp), but not with the models. Downloading one would need the internet permission, so you fetch the file with your browser and add it in Settings, Offline models. Daftar copies it, and you can then delete the download.

| For | File |
| --- | --- |
| Message reading | An instruction-tuned language model as `.gguf`, 1 to 2 GB or smaller |
| Voice entry | A whisper.cpp model, `ggml-*.bin`. The smallest ones are weak at Egyptian Arabic, so try `small` first. |

The language model only looks at messages no parser could read. It can answer with nothing but an amount that stands in the message, a kind of payment, and a place whose name stands in the message. You still confirm every one.

They need a 64-bit ARM phone with the ARMv8.2 dot product and half precision instructions, which most phones since about 2019 have, and enough memory: a file larger than half of it is refused. No real model has been measured on Egyptian messages or speech yet, so expect mistakes.

## Build

Needs JDK 21 and the Android SDK with NDK 28.2.13676358 and CMake 3.22.1. The model programs are git submodules.

```
git clone --recurse-submodules <this repository>
./gradlew test :app:assembleDebug
```

## License

AGPL-3.0-only. The bank parsers are partly copied from [PennyWise AI](https://github.com/sarim2000/pennywiseai-tracker); see [NOTICE](NOTICE). llama.cpp and whisper.cpp are under the MIT license.
