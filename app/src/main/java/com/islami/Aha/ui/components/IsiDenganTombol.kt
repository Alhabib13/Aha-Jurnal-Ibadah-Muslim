package com.islami.Aha.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Di bawah tinggi ini (ruang di atas keyboard + bilah sistem), tombol bawah ikut digulir bersama isi;
 * di atasnya tombol tetap di bawah dan hanya isi yang digulir.
 */
val TINGGI_MIN_TOMBOL_TETAP: Dp = 240.dp

/** Tombol tetap di bawah hanya bila ruangnya cukup ([TINGGI_MIN_TOMBOL_TETAP]). */
fun tombolTetapDiBawah(tinggiTersedia: Dp): Boolean = tinggiTersedia >= TINGGI_MIN_TOMBOL_TETAP

/**
 * Isi bergulir dengan tombol utama di bawahnya, untuk layar yang memiliki kotak isian. Saat keyboard
 * terbuka di layar kecil ruangnya menyempit; bila tidak cukup, tombol masuk ke area gulir sehingga
 * tetap bisa dijangkau. Pemanggil harus memberi ruang keyboard (WindowInsets.safeDrawing, mis. LayarPenuh).
 *
 * [isi] selalu anak pertama Column yang sama, jadi kotak isian tidak kehilangan fokus (keyboard tidak
 * tertutup) saat tombol berpindah.
 */
@Composable
fun ColumnScope.IsiDenganTombol(
    isi: @Composable ColumnScope.() -> Unit,
    tombol: @Composable ColumnScope.() -> Unit
) {
    PakaiAdjustResize()
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val tetap = tombolTetapDiBawah(maxHeight)
        Column(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = isi
                )
                if (!tetap) Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp), content = tombol)
            }
            if (tetap) Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp), content = tombol)
        }
    }
}

/**
 * Selama layar ini tampil, jendela "resize" (bukan digeser) saat keyboard muncul. Tanpa ini Android 10
 * ke bawah tidak memberi inset keyboard ke Compose: jendela digeser dan tombol bawah tertutup keyboard.
 */
@Suppress("DEPRECATION")
@Composable
private fun PakaiAdjustResize() {
    val activity = LocalContext.current.cariActivity() ?: return
    DisposableEffect(activity) {
        val jendela = activity.window
        val lama = jendela.attributes.softInputMode
        jendela.setSoftInputMode(
            (lama and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )
        onDispose { jendela.setSoftInputMode(lama) }
    }
}

private tailrec fun Context.cariActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.cariActivity()
    else -> null
}
