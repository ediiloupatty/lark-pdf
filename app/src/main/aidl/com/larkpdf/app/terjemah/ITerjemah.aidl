package com.larkpdf.app.terjemah;

/**
 * Terjemahan ML Kit di proses :terjemah (modul fitur on-demand "terjemah", LayananTerjemah).
 * Kode bahasa = kode ML Kit ("id", "en"). Galat sampai di app sebagai IllegalStateException.
 */
interface ITerjemah {
    /** Model bahasa [kode] sudah ada di perangkat (Inggris selalu ada). */
    boolean adaModel(String kode);

    /** Siapkan pasangan [dari] -> [ke]; model yang belum ada diunduh dulu (memblokir sampai selesai). */
    void siapkan(String dari, String ke);

    /** Terjemahkan tiap teks; teks kosong dikembalikan apa adanya. */
    String[] terjemahkan(String dari, String ke, in String[] teks);
}
