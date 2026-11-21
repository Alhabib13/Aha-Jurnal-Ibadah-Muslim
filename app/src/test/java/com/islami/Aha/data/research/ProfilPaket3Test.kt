package com.islami.Aha.data.research

import com.islami.Aha.data.research.ResearchSchema.Profil
import com.islami.Aha.util.AgeRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilPaket3Test {

    @Test
    fun `umur diisi angka 5 sampai 120`() {
        assertEquals(21, Profil.parseUmur(" 21 "))
        assertEquals(5, Profil.parseUmur("5"))
        assertEquals(120, Profil.parseUmur("120"))
        assertNull(Profil.parseUmur("4"))
        assertNull(Profil.parseUmur("121"))
        assertNull(Profil.parseUmur("2l"))
        assertNull(Profil.parseUmur("-3"))
        assertNull(Profil.parseUmur(""))
        assertNull(Profil.parseUmur(null))
    }

    @Test
    fun `di bawah 18 tidak ditawari penelitian, pengguna lama dari rentangnya`() {
        assertTrue(Profil.bolehIkutPenelitian(18, null))
        assertFalse(Profil.bolehIkutPenelitian(17, "19-25")) // umur angka menang atas rentang
        assertFalse(Profil.bolehIkutPenelitian(null, "<15"))
        assertTrue(Profil.bolehIkutPenelitian(null, "15-18")) // ditanya umurnya kemudian
        assertTrue(Profil.bolehIkutPenelitian(null, "19-25"))
        assertTrue(Profil.bolehIkutPenelitian(null, null))
    }

    @Test
    fun `status login dari penyedia Firebase`() {
        assertEquals(Profil.LOGIN_GOOGLE, Profil.statusLogin(false, listOf("firebase", "google.com")))
        assertEquals(Profil.LOGIN_EMAIL, Profil.statusLogin(false, listOf("firebase", "password")))
        // Anonim yang menautkan Google: penyedianya google.com.
        assertEquals(Profil.LOGIN_GOOGLE, Profil.statusLogin(false, listOf("google.com", "password")))
        assertEquals(Profil.LOGIN_ANONIM, Profil.statusLogin(true, listOf("firebase")))
        assertNull(Profil.statusLogin(false, emptyList()))
    }

    @Test
    fun `rentang lama diturunkan dari umur (meta-profile)`() {
        assertEquals(AgeRange.UNDER_15, AgeRange.dariUmur(14))
        assertEquals(AgeRange.AGE_15_18, AgeRange.dariUmur(18))
        assertEquals(AgeRange.AGE_19_25, AgeRange.dariUmur(19))
        assertEquals(AgeRange.AGE_26_35, AgeRange.dariUmur(35))
        assertEquals(AgeRange.OVER_35, AgeRange.dariUmur(36))
    }
}
