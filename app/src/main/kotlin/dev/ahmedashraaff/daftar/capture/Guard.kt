package dev.ahmedashraaff.daftar.capture

/** Messages from people are never read further: banks and wallets use names or short codes. */
fun isFromPerson(sender: String): Boolean = PHONE_NUMBER.matches(sender.trim())

/** One-time codes and passwords, which are dropped without being stored. */
fun isSecretCode(text: String): Boolean = SECRET_CODE.containsMatchIn(text.replace(INVISIBLE, ""))

private val PHONE_NUMBER = Regex("""\+?[\d\s()-]{7,}""")

/** Direction marks and vowel signs, which real messages carry in the middle of words. */
private val INVISIBLE = Regex("[\u200B-\u200F\u202A-\u202E\u2066-\u2069\u061C\uFEFF\u0640\u064B-\u0652]")

private val SECRET_CODE = Regex(
    listOf(
        """\bOTP\b(?!\s+BANK)""",
        """\b(?:one[- ]time|verification|activation|confirmation|security|login|authentication|secret)\s+(?:password|pass\s?code|code|pin)\b""",
        """\buse\s+(?:this|the\s+below)\s+(?:password|code)\b""",
        """\bpassword\s*(?:is\b|:|has\s+been\s+reset\s+to\b)""",
        """\buse\s+\d{4,8}\b""",
        """\bcode\s*(?:is|:)\s*\d{4,8}\b""",
        """(?:كود|رقم|رمز)\s+(?:ال)?سر[يى](?!\s*غير\s*صحيح)""",
        """(?:رمز|كود)\s+(?:ال)?(?:تحقق|تفعيل|تأكيد|تاكيد|أمان|امان)""",
        """(?:كود|رمز|الرقم\s+المتغير)\s*:?\s*\d{4,8}(?!\d)""",
        """كلم[ةه]\s+(?:السر|المرور)\s+(?:المؤقت[ةه]|لمر[ةه]|هي|الخاص[ةه]\s+بك\s+هي|:)""",
    ).joinToString("|"),
    RegexOption.IGNORE_CASE,
)
