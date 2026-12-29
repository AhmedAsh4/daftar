package dev.ahmedashraaff.daftar.ask

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NamesTest {

    private val names = listOf(
        "UBER *TRIP", "CAREEM", "Ice Cream Shop", "CARREFOUR MAADI", "SEOUDI MARKET", "MC DONALDS", "NOON", "NANA BAKERY", "TOTALENERGIES 12", "ZARA",
        "Sara M", "Mona A", "MONACO CAFE", "OMAR EFFENDI", "WE", "SWEDEN SHOP", "AMAZON.EG", "TALABAT", "KFC", "خالد حسن", "STARBUCKS", "IKEA", "EL EZABY", "Mohamed S", "Mahmoud F",
    )

    private fun check(said: String, vararg meant: String) = assertEquals(meant.toSet(), namesMeant(said, names), said)

    @Test
    fun `finds a name however the bank writes it`() {
        check("uber", "UBER *TRIP")
        check("Seoudi", "SEOUDI MARKET")
        check("McDonald's", "MC DONALDS")
        check("Total", "TOTALENERGIES 12")
        check("carefour", "CARREFOUR MAADI")
        check("ezaby", "EL EZABY")
        check("خالد", "خالد حسن")
    }

    @Test
    fun `finds a name said in the other script`() {
        check("أوبر", "UBER *TRIP")
        check("كارفور", "CARREFOUR MAADI")
        check("سعودي", "SEOUDI MARKET")
        check("ماكدونالدز", "MC DONALDS")
        check("نون", "NOON")
        check("توتال", "TOTALENERGIES 12")
        check("أمازون", "AMAZON.EG")
        check("طلبات", "TALABAT")
        check("ستاربكس", "STARBUCKS")
        check("ايكيا", "IKEA")
        check("العزبي", "EL EZABY")
        check("وي", "WE")
        check("منى", "Mona A")
        check("عمر", "OMAR EFFENDI")
        check("كنتاكي", "KFC")
        check("khaled", "خالد حسن")
    }

    @Test
    fun `does not take one name for another`() {
        // "كريم" is the ride, not the ice cream.
        check("كريم", "CAREEM")
        check("زارا", "ZARA")
        check("سارة", "Sara M")
        check("محمد", "Mohamed S")
        check("محمود", "Mahmoud F")
        check("مي")
        check("mona", "Mona A")
        check("we", "WE")
        check("spinneys")
        check("جوميا")
        check("؟")
    }

    @Test
    fun `an article makes no other name`() {
        assertTrue(isSameName("الجيم", "جيم"))
        assertTrue(isSameName("the gym", "Gym"))
        assertFalse(isSameName("gym", "Gym bag"))
        assertFalse(isSameName("", ""))
    }
}
