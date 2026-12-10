package com.larkpdf.app.data

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration

/**
 * Ukuran cache gambar (halaman, sampul, kisi) mengikuti RAM HP. Di HP 2–3 GB, cache penuh ikut
 * mendesak app lain keluar dari memori; halaman yang terbuang cukup dirender ulang.
 */
object Memori {
    @Volatile private var skalaTersimpan = 0f

    /** 1 di HP 4 GB ke atas, ¾ di HP 3 GB, ½ di HP 2 GB ke bawah atau bertanda RAM rendah. */
    fun skala(context: Context): Float {
        skalaTersimpan.takeIf { it > 0f }?.let { return it }
        val am = context.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        // totalMem sedikit di bawah angka iklan (HP 4 GB ≈ 3,6–3,8 GB).
        val gb = info.totalMem / (1024.0 * 1024 * 1024)
        val s = when {
            am.isLowRamDevice || gb < 2.5 -> 0.5f
            gb < 3.4 -> 0.75f
            else -> 1f
        }
        skalaTersimpan = s
        return s
    }

    /** [penuh] bita disesuaikan dengan RAM HP. */
    fun bita(context: Context, penuh: Int): Int = (penuh * skala(context)).toInt()

    /**
     * Dipanggil saat app di latar dan sistem butuh memori ([ComponentCallbacks2.TRIM_MEMORY_BACKGROUND]).
     * Hasilnya didaftarkan ke Context; lepaskan dengan unregisterComponentCallbacks.
     */
    fun saatDiLatar(context: Context, aksi: () -> Unit): ComponentCallbacks2 {
        val cb = object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) aksi()
            }

            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Diganti onTrimMemory")
            override fun onLowMemory() = aksi()
        }
        context.applicationContext.registerComponentCallbacks(cb)
        return cb
    }
}
