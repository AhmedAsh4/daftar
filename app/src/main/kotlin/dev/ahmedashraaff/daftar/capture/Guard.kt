package dev.ahmedashraaff.daftar.capture

/** Messages from people are never read further: banks and wallets use names or short codes. */
fun isFromPerson(sender: String): Boolean = PHONE_NUMBER.matches(sender.trim())

/** One-time codes and passwords, which are dropped without being stored. */
fun isSecretCode(text: String): Boolean = SECRET_CODE.containsMatchIn(text)

private val PHONE_NUMBER = Regex("""\+?[\d\s()-]{7,}""")

private val SECRET_CODE = Regex(
    listOf(
        """\bOTP\b""",
        """\b(?:one[- ]time|verification|activation|confirmation)\s+(?:password|code|pin)\b""",
        """\buse\s+(?:this|the\s+below)\s+(?:password|code)\b""",
        """\bactivation\s+code\b""",
        """\bpassword\s+is\b""",
        """\buse\s+\d{4,8}\b""",
        """(?:الكود|الرقم)\s+(?:ال)?سر[يى]""",
        """رمز\s+(?:التحقق|التفعيل|التأكيد)""",
        """(?:كود|الكود)\s+(?:التحقق|التفعيل|\d+\s+لتفعيل)""",
    ).joinToString("|"),
    RegexOption.IGNORE_CASE,
)
