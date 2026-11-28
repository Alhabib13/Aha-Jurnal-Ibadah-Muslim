package com.islami.Aha.data.research

import com.islami.Aha.data.research.ResearchLogRepository.Companion.fieldLamaUntukDihapus
import org.junit.Assert.assertEquals
import org.junit.Test

/** 1.3.0: kode_responden selalu dihapus; rentang_umur hanya setelah umur terisi. */
class FieldLamaTest {
    private val server = setOf("jenis_kelamin", "rentang_umur", "kode_responden", "tanggal_mulai")

    @Test
    fun `umur belum terisi - hanya kode responden`() {
        assertEquals(listOf("kode_responden"), fieldLamaUntukDihapus(server, hapusKode = true, hapusRentang = false))
    }

    @Test
    fun `umur terisi - keduanya`() {
        assertEquals(listOf("kode_responden", "rentang_umur"), fieldLamaUntukDihapus(server, hapusKode = true, hapusRentang = true))
    }

    @Test
    fun `field tidak ada di server - tidak ada yang dihapus`() {
        assertEquals(emptyList<String>(), fieldLamaUntukDihapus(setOf("jenis_kelamin", "umur"), hapusKode = true, hapusRentang = true))
    }
}
