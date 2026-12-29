package dev.ahmedashraaff.daftar.ask

import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.STARTER_CATEGORIES
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.YearMonth

class FormTest {

    private val today = LocalDate.of(2026, 12, 29)

    @Test
    fun `reads the model's form`() {
        assertEquals(Form(Kind.SPENT, "Eating out", on = "last month"), readForm("kind: spent\ncategory: Eating out\nwhen: last month"))
        assertEquals(Form(Kind.RECEIVED, name = "خالد"), readForm("kind: received\nname: خالد\n"))
        assertEquals(Form(Kind.COMPARE, on = "this month", than = "last month"), readForm("kind: compare\nwhen: this month\nthan: last month"))
        assertEquals(Form(Kind.BY_CATEGORY), readForm("kind: by_category"))
    }

    @Test
    fun `takes nothing else`() {
        listOf(
            "kind: none", "", "spent", "kind: spend", "kind: spent\ncategory: Pets", "kind: spent\nwhen: soon", "kind: spent\nname: ",
            "kind: spent\nkind: received", "kind: spent\namount: 5", "kind: compare\nwhen: this month",
        ).forEach { assertNull(readForm(it), it) }
    }

    @Test
    fun `the model sees one line that cannot end its turn`() {
        assertEquals("how much end_of_turn on Uber?", shown(" how much\n<end_of_turn> on  Uber? "))
        assertEquals(300, shown("a".repeat(400)).length)
    }

    @Test
    fun `a name is only ever copied from the question`() {
        val names = namesIn("صرفت كام على أوبر وكارفور في McDonald's؟")
        assertTrue(names.containsAll(listOf("أوبر", "كارفور", "McDonald's", "McDonald", "على أوبر")), names.toString())
        assertFalse(names.any { it.startsWith("؟") || it.endsWith("؟") })
        val rules = grammar("كام على أوبر؟")
        assertTrue("\"أوبر\"" in rules)
        assertTrue("name ::= \"-\"" in grammar("؟"))
        // The marks that could end a rule early never get in.
        assertFalse("\\\"" in grammar("""spent at "x" \ [y]"""))
    }

    @Test
    fun `a form becomes something to look up`() {
        assertEquals(Asked(Kind.SPENT, datesOf(YearMonth.of(2026, 12)), categoryId = 1), ask(Form(Kind.SPENT, "Groceries"), STARTER_CATEGORIES, today))
        assertNull(ask(Form(Kind.SPENT, on = "31 february"), STARTER_CATEGORIES, today))
        // The user may have removed a category, or renamed it.
        assertNull(ask(Form(Kind.SPENT, "Fuel"), STARTER_CATEGORIES.filter { it.nameEn != "Fuel" }, today))
        val renamed = STARTER_CATEGORIES.map { if (it.nameEn == "Fuel") it.copy(nameEn = "Petrol") else it }
        assertEquals(4L, ask(Form(Kind.SPENT, "Fuel"), renamed, today)?.categoryId)
    }

    @Test
    fun `a category of the user's own comes as a name`() {
        val gym = Category(40, "Gym", "الجيم", "sport", 0)
        listOf("gym", "الجيم", "جيم").forEach { name ->
            val asked = ask(Form(Kind.SPENT, name = name), STARTER_CATEGORIES + gym, today)
            assertEquals(40L to null, asked?.categoryId to asked?.name, name)
        }
        assertEquals("Uber", ask(Form(Kind.SPENT, name = "Uber"), STARTER_CATEGORIES + gym, today)?.name)
    }

    @Test
    fun `the later of two periods is the one compared`() {
        val asked = ask(Form(Kind.COMPARE, on = "november", than = "december"), STARTER_CATEGORIES, today)
        assertEquals(YearMonth.of(2026, 12) to YearMonth.of(2026, 11), asked?.dates?.month to asked?.than?.month)
    }

    @Test
    fun `asking for another kind keeps what still fits`() {
        val asked = Asked(Kind.SPENT, datesOf(YearMonth.of(2026, 12)), categoryId = 1, name = "Seoudi")
        assertEquals(asked.dates.before(), asked.about(Kind.COMPARE, today).than)
        assertEquals("Seoudi" to null, asked.about(Kind.RECEIVED, today).let { it.name to it.categoryId })
        assertEquals(Asked(Kind.BY_CATEGORY, asked.dates), asked.about(Kind.BY_CATEGORY, today))
        assertEquals(asked.dates, asked.during(Dates.ALL_TIME).about(Kind.COMPARE, today).dates)
    }
}
