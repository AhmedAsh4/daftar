# Contributing

## Never commit a real message

Bank messages hold names, balances and account digits. In code, tests, issues and pull requests use the real wording with everything personal replaced: names, merchants, amounts, card digits, phone numbers, dates and references. Use `TEST MARKET`, `1234` and the like.

## Never invent a format

A parser is only added for a message somebody actually received. A guessed format reads the wrong number one day, and then the ledger is wrong without anybody noticing. If you only have one kind of message from a bank, support that one kind.

## Adding a bank

1. In Daftar, open Settings and share the unreadable message. Its digits are replaced at random. Remove names and places yourself.
2. Add a parser in `parsers/src/main/kotlin/dev/ahmedashraaff/daftar/parsers`. `EgyptPostParser.kt` is a short one to start from.
   - `canHandle` must match the exact sender names, not part of them.
   - Return null for anything that is not a finished payment: codes, declined payments, reminders, offers.
   - Take the amount next to the verb. The balance is a different number.
3. Register it in `BankParserFactory`.
4. Add tests to `BankMessageTest.kt`: every wording you support, and the messages of that bank which must stay unread.
5. Run `./gradlew :parsers:test`.
6. Add the bank to the table in the README. It counts as checked only when the parser has read real messages on somebody's phone.

Files under `com/pennywiseai` come from PennyWise AI. Keep their headers, and mark a changed file as changed.

## Everything else

- `./gradlew test` runs the tests that need no phone. Tests for the encrypted database are in `app/src/androidTest` and need a device or an emulator. So are the tests for the programs that run models, which make their own tiny model.
- `tools/bench/bench.py` measures speed, memory and battery work on an emulator with 10,000 invented payments, and saves every total, chart and list the app shows for them. Run it before and after a change that should make Daftar faster: `--compare` prints both, and fails when any result differs.
- Keep text in both `values/strings.xml` and `values-ar/strings.xml`.
- Only `online/` may open a connection, and only to fetch fixed public files. A change that sends anything will not be merged. The build checks for connections elsewhere.
