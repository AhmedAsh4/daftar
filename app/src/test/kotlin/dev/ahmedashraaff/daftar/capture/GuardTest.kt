package dev.ahmedashraaff.daftar.capture

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GuardTest {

    @Test
    fun `phone numbers are people, names and short codes are not`() {
        listOf("+201000000000", "01000000000", "+20 100 000 0000").forEach { assertTrue(isFromPerson(it), it) }
        listOf("CA-Egypt", "BanK-AlAhly", "19000", "5040", "e& Cash").forEach { assertFalse(isFromPerson(it), it) }
    }

    @Test
    fun `codes and passwords are secret`() {
        listOf(
            "Please use this password 000000 to confirm your payment of EGP 10.00",
            "Please use the below code 000000",
            "Please use the activation code ( 000000 ) to confirm",
            "Your OTP is 000000",
            "Please use 000000 to complete the registration of your account.",
            "Your channel banking login password is : aaaaaaaa",
            "هذا الكود سرى يرجى عدم مشاركته 000000",
            "عميلنا العزيز، الرقم السري المتغير هو 000000",
            "رمز التحقق الخاص بك 000000",
        ).forEach { assertTrue(isSecretCode(it), it) }
    }

    @Test
    fun `transactions are not secret`() {
        listOf(
            "خصم 10.00 جم من بطاقة ***4321 في 15/03 TEST SHOP الرصيد المتاح جم 5.00",
            "Your card/account 8765 was debited by EGP1.00 on 15/03 11:58 - IPN transfer to TEST ref 0a1b2c3d.",
            "تم رفض معاملة10.00 جم من بطاقه ***4321 - 15/03 11:00–رقم سرى غيرصحيح",
        ).forEach { assertFalse(isSecretCode(it), it) }
    }
}
