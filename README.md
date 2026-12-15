# Daftar (دفتر)

A private spending record for Egypt. Daftar reads bank SMS on your phone and keeps the ledger there.

It does not ask for the internet permission, so it cannot send your data anywhere.

**Status:** early development. Nothing is released yet.

## Build

Needs JDK 21 and the Android SDK.

```
./gradlew :parsers:test :app:assembleDebug
```

## Bank messages

Never commit real messages. Tests use the real wording of a message with invented names, merchants, amounts, card digits and references. Formats are only added from messages somebody actually received.

## License

AGPL-3.0-only. The bank parsers are partly copied from [PennyWise AI](https://github.com/sarim2000/pennywiseai-tracker); see [NOTICE](NOTICE).
