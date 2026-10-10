package com.larkpdf.engine

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * Buka berkas [uri] untuk dibaca (pemanggil menutupnya). Berkas hilang, izin dari app
 * asal sudah habis (mis. lampiran WhatsApp yang dibuka kemarin), atau URI tak valid
 * menjadi [GalatMesin] ([Galat.BERKAS]), bukan pengecualian yang menjatuhkan app.
 */
@SuppressLint("Recycle")
fun ContentResolver.bukaBerkas(uri: Uri): ParcelFileDescriptor = akses(uri) { openFileDescriptor(uri, "r") }

/** Seperti [bukaBerkas], sebagai aliran. */
@SuppressLint("Recycle")
fun ContentResolver.bacaBerkas(uri: Uri): InputStream = akses(uri) { openInputStream(uri) }

private inline fun <T : Any> akses(uri: Uri, aksi: () -> T?): T {
    val hasil = try {
        aksi()
    } catch (e: FileNotFoundException) {
        Log.w("LarkBerkas", "tak bisa dibuka (${uri.scheme}://${uri.authority}): ${e.message}")
        null
    } catch (e: SecurityException) {
        Log.w("LarkBerkas", "izin habis (${uri.scheme}://${uri.authority})")
        null
    } catch (e: IllegalArgumentException) {
        Log.w("LarkBerkas", "URI tak valid: ${uri.scheme}")
        null
    }
    return hasil ?: throw GalatMesin(Galat.BERKAS)
}
