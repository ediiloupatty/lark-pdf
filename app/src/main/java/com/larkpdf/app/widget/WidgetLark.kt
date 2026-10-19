package com.larkpdf.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle

/**
 * Penerima widget "Lanjutkan membaca". Isinya ditulis [Widget]; di sini hanya saat sistem
 * meminta. Selagi app berjalan, Wadah menulis ulang widget setiap Terbaru atau tema berubah.
 */
class WidgetLark : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        Widget.segarkan(context, goAsync())
    }

    // Android 12+ memilih bentuk sendiri dari kumpulan ukuran; sebelum itu bentuk dipilih app.
    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) Widget.segarkan(context, goAsync())
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        // Bahasa sistem berganti saat app tak berjalan: teks widget ikut (bila app memakai bahasa sistem).
        if (intent.action == Intent.ACTION_LOCALE_CHANGED) Widget.segarkan(context, goAsync())
    }
}
