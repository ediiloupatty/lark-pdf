package com.larkpdf.app.data

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Bahasa app: 18 bahasa yang sama dengan Lark Audio, urutan pemilihnya juga sama.
 *
 * Android 13+: bahasa per app milik sistem (LocaleManager). Pilihan di Setelan app dan
 * di Setelan › Bahasa aplikasi sistem selalu sama, dan sistem sendiri yang memasangnya ke
 * seluruh proses (Activity, layanan, widget). Android 9–12: disimpan di SharedPreferences
 * (dibaca sinkron sebelum Activity dibuat) lalu dipasang lewat [bungkus].
 */
object Bahasa {
    const val SISTEM = "system"

    val TAG = listOf(
        "en", "id", "ja", "ko", "zh-Hans", "zh-Hant", "de", "fr", "es",
        "pt-BR", "ru", "it", "pl", "tr", "vi", "th", "hi", "ar",
    )

    /** Nama tiap bahasa dalam bahasanya sendiri: selalu terbaca penuturnya walau app sedang berbahasa lain. */
    val NAMA = mapOf(
        "en" to "English",
        "id" to "Bahasa Indonesia",
        "ja" to "日本語",
        "ko" to "한국어",
        "zh-Hans" to "简体中文",
        "zh-Hant" to "繁體中文",
        "de" to "Deutsch",
        "fr" to "Français",
        "es" to "Español",
        "pt-BR" to "Português (Brasil)",
        "ru" to "Русский",
        "it" to "Italiano",
        "pl" to "Polski",
        "tr" to "Türkçe",
        "vi" to "Tiếng Việt",
        "th" to "ไทย",
        "hi" to "हिन्दी",
        "ar" to "العربية",
    )

    private const val PREFS = "lark_bahasa"
    private const val KUNCI = "bahasa"

    /** Tag di [TAG] yang sedang dipakai, atau [SISTEM]. */
    fun pilihan(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val app = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            if (app == null || app.isEmpty) return SISTEM
            return cocokkan(app[0]) ?: SISTEM
        }
        val tag = prefs(context).getString(KUNCI, SISTEM) ?: SISTEM
        return if (tag in TAG) tag else SISTEM
    }

    /**
     * Android 13+: sistem membuat ulang Activity sendiri. Android 9–12: pemanggil
     * membuat ulang Activity ([android.app.Activity.recreate]) setelah ini.
     */
    fun atur(context: Context, tag: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                if (tag == SISTEM) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
            return
        }
        prefs(context).edit().putString(KUNCI, tag).commit()
        // Konteks Application dibungkus sekali saat proses lahir: ganti bahasanya di tempat,
        // supaya teks dari lapisan data (nama berkas hasil, notifikasi) ikut tanpa mulai ulang.
        val locales = if (tag == SISTEM) Resources.getSystem().configuration.locales else LocaleList(Locale.forLanguageTag(tag))
        Locale.setDefault(locales[0])
        val r = context.applicationContext.resources
        val config = Configuration(r.configuration)
        config.setLocales(locales)
        config.setLayoutDirection(locales[0])
        @Suppress("DEPRECATION")
        r.updateConfiguration(config, r.displayMetrics)
    }

    /**
     * Android 9–12: [base] dengan bahasa pilihan, untuk attachBaseContext Activity, Application,
     * dan layanan. Android 13+ (atau ikut sistem): [base] apa adanya.
     */
    fun bungkus(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = prefs(base).getString(KUNCI, SISTEM) ?: SISTEM
        if (tag == SISTEM || tag !in TAG) return base
        // forLanguageTag, bukan Locale(tag): aksara dan wilayah di "zh-Hans" dan "pt-BR"
        // harus sampai ke pencocokan sumber daya (values-b+zh+Hans, values-pt-rBR).
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        // setLocale juga menyetel arah tata letak: Arab jadi kanan-ke-kiri.
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    /** Konteks berbahasa app untuk bagian di luar Activity (widget, pintasan, notifikasi). */
    fun konteks(context: Context): Context = bungkus(context.applicationContext)

    /** Sumber daya bahasa Inggris: cadangan teks yang ditulis ke PDF dengan huruf standar (WinAnsi). */
    fun inggris(context: Context): Resources {
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale.ENGLISH)
        return context.createConfigurationContext(config).resources
    }

    /**
     * HP yang naik ke Android 13 membawa pilihan lama dari SharedPreferences: diserahkan
     * sekali ke sistem, supaya bahasanya tak tiba-tiba kembali ke bahasa sistem.
     */
    fun pindahkanKeSistem(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val p = prefs(context)
        val tag = p.getString(KUNCI, null) ?: return
        val lm = context.getSystemService(LocaleManager::class.java) ?: return
        if (tag in TAG && lm.applicationLocales.isEmpty) lm.applicationLocales = LocaleList.forLanguageTags(tag)
        p.edit().remove(KUNCI).apply()
    }

    /** Tag [TAG] untuk [locale]: zh-TW/HK/MO dan aksara Hant = Tradisional; pt apa pun = pt-BR. */
    fun cocokkan(locale: Locale): String? {
        val bahasa = when (locale.language) {
            "in" -> "id"
            else -> locale.language
        }
        return when (bahasa) {
            "zh" -> if (locale.script == "Hant" || (locale.script.isEmpty() && locale.country in setOf("TW", "HK", "MO"))) "zh-Hant" else "zh-Hans"
            "pt" -> "pt-BR"
            else -> bahasa.takeIf { it in TAG }
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
