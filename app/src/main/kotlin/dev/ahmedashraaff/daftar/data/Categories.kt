package dev.ahmedashraaff.daftar.data

/** Built-in categories. Their position is their id, which [KEYWORDS] refers to by English name. */
val STARTER_CATEGORIES: List<Category> = listOf(
    starter("Groceries", "بقالة", "cart", 0xFF16A34A),
    starter("Eating out", "مطاعم وكافيهات", "food", 0xFFEA580C),
    starter("Transport", "مواصلات", "car", 0xFF2563EB),
    starter("Fuel", "بنزين", "fuel", 0xFF1D4ED8, parentId = 3),
    starter("Bills", "فواتير", "bill", 0xFF7C3AED),
    starter("Phone and internet", "موبايل وإنترنت", "phone", 0xFF6D28D9, parentId = 5),
    starter("Home", "المنزل", "home", 0xFF0D9488),
    starter("Shopping", "تسوق", "bag", 0xFFDB2777),
    starter("Health", "صحة", "health", 0xFFDC2626),
    starter("Education", "تعليم", "school", 0xFF0891B2),
    starter("Entertainment", "ترفيه", "play", 0xFFC026D3),
    starter("Subscriptions", "اشتراكات", "repeat", 0xFFA21CAF, parentId = 11),
    starter("Travel", "سفر", "plane", 0xFF0284C7),
    starter("Gifts and charity", "هدايا وصدقات", "gift", 0xFFE11D48),
    starter("People", "أشخاص", "people", 0xFF475569),
    starter("Bank fees", "رسوم بنكية", "bank", 0xFF64748B),
    starter("Other", "أخرى", "dots", 0xFF78716C),
).mapIndexed { index, category -> category.copy(id = index + 1L) }

private fun starter(en: String, ar: String, icon: String, color: Long, parentId: Long? = null) =
    Category(nameEn = en, nameAr = ar, icon = icon, color = color.toInt(), parentId = parentId)

/** Where money to and from a person goes as long as nobody has said what it was for. */
val PEOPLE_ID: Long = STARTER_CATEGORIES.first { it.nameEn == "People" }.id

private val BANK_FEES_ID: Long = STARTER_CATEGORIES.first { it.nameEn == "Bank fees" }.id

/** What a fee is saved under, until the user calls it something else. */
const val INSTAPAY_FEE = "InstaPay fee"

/** A merchant without branch numbers, punctuation and case, so every visit counts as the same shop. */
fun merchantKey(merchant: String): String =
    merchant.lowercase().replace(NOT_LETTERS, " ").trim().take(60)

/** The starter category for a merchant, or null. Matches whole words, or the start of one for longer names. */
fun starterCategoryId(merchant: String): Long? {
    if (merchant == INSTAPAY_FEE) return BANK_FEES_ID
    // Banks shorten a top-up to "Mobile R*******", which is no person.
    if (HIDDEN_NAME in merchant && !merchant.startsWith("Mobile ", ignoreCase = true)) {
        return PEOPLE_ID
    }
    // Who took the payment says nothing about the shop named after it, as in "FAWRYPF*TEST CAFE".
    val key = " ${merchantKey(merchant.replace(PROCESSOR, ""))} "
    return KEYWORDS.firstNotNullOfOrNull { (category, words) ->
        category.takeIf { words.any { if (it.length >= 5) " $it" in key else " $it " in key } }
    }?.let { name -> STARTER_CATEGORIES.first { it.nameEn == name }.id }
}

/** How banks write a person's name: "TEST P***** N****". */
const val HIDDEN_NAME = "**"

private val NOT_LETTERS = Regex("""[^\p{L}]+""")

private val PROCESSOR = Regex("""^(?:fawrypf|paymob|geidea)\s*\*\s*""", RegexOption.IGNORE_CASE)

private val KEYWORDS = listOf(
    "Bank fees" to "رسوم عمولة fees commission",
    "Phone and internet" to "vodafone orange etisalat mobile recharge tedata شحن موبايل انترنت إنترنت نت",
    "Subscriptions" to "netflix spotify youtube shahid watchit openai anthropic claude chatgpt icloud google oracle porkbun godaddy namecheap github اشتراك",
    "Fuel" to "chillout wataniya watanya taqa mobil totalenergies petrol misrpetroleum gas بنزين وقود سولار",
    "Transport" to "uber careem didi indrive swvl parking garage مواصلات اوبر أوبر كريم تاكسي ميكروباص اتوبيس أتوبيس مترو قطار جراج توكتوك",
    "Eating out" to "talabat elmenus mcdonald kfc pizza burger starbucks cilantro costa cafe coffee restaurant bakery " +
        "cinnabon dunkin dunkca beanos bazooka hardees buffalo shawerma patisserie grill غدا غداء عشا عشاء فطار اكل أكل قهوة كافيه مطعم شاي",
    "Groceries" to "carrefour seoudi gourmet kazyon bim spinneys oscar ragab hyperone hypermarket supermarket market " +
        "breadfast lulu fathalla imtenan grocery سوبرماركت ماركت بقالة خضار فاكهة لحمة فراخ عيش بيم كازيون",
    "Health" to "pharmacy pharmacies ezaby seif hospital clinic medical dental vezeeta صيدلية دوا دواء دكتور مستشفى عيادة تحاليل",
    "Education" to "school university academy udemy coursera tuition bookstore مدرسة جامعة كورس درس دروس كتب مصاريف",
    "Entertainment" to "cinema vox steam playstation sony theatre bowling سينما مسرح",
    "Travel" to "airline airways egyptair flynas booking airbnb hotel resort agoda فندق طيران",
    "Home" to "ikea furniture homzmart rent ايجار إيجار اثاث أثاث نظافة سباك كهربائي",
    "Bills" to "electricity water fawry bill bills كهربا كهرباء مياه غاز فاتورة",
    "Shopping" to "amazon noon jumia zara decathlon store mall shein btech raya dubaiphone ملابس هدوم جزمة",
    "Gifts and charity" to "charity donation resala zakat صدقة تبرع زكاة هدية هدايا",
).map { (category, words) -> category to words.split(" ") }
