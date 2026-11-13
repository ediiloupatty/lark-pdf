import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Kunci unggah Play Console (Play App Signing). Berkas ada di luar git;
// tanpa berkas ini rilis tetap terbangun, hanya tak bertanda tangan.
val propertiKunci = Properties().apply {
    val berkas = rootProject.file("keystore.properties")
    if (berkas.exists()) berkas.inputStream().use(::load)
}

android {
    namespace = "com.larkpdf.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.larkpdf.app"
        minSdk = 28
        targetSdk = 37
        versionCode = 3
        versionName = "1.1.0"
        // Laporkan masalah dan laporan crash (data/Pelapor.kt, web/src/laporan.js). Semua build mengirim:
        // laporan hanya terkirim saat pengguna menekan Kirim.
        buildConfigField("String", "URL_LAPORAN", "\"https://larkpdf.com/api/laporan\"")
        // Sama dengan ABI Lark Engine. Tanpa ini pustaka androidx membawa lib/x86,
        // sehingga HP x86 bisa memasang app yang mesinnya tak ada.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    // Terjemah (ML Kit Translate, ±16 MB terpasang per HP) jadi modul on-demand: diunduh Play saat
    // pertama dipakai, bersama model bahasanya. Lihat data/ModulTerjemah.kt.
    dynamicFeatures += setOf(":terjemah")

    androidResources {
        // Hanya bahasa app (data/Bahasa.kt, 18 bahasa) yang ikut ke resources.arsc. Pustaka (Material,
        // Play services, Billing) membawa puluhan bahasa lain; di bahasa itu app tampil Inggris, jadi
        // teks pustakanya ikut Inggris. Varian wilayah zh/pt dari pustaka tetap disimpan.
        localeFilters += listOf(
            "en", "in", "id", "ja", "ko", "b+zh+Hans", "b+zh+Hant", "zh-rCN", "zh-rTW", "zh-rHK",
            "de", "fr", "es", "pt", "pt-rBR", "ru", "it", "pl", "tr", "vi", "th", "hi", "ar",
        )
    }

    // Semua bahasa ikut terpasang, bukan hanya bahasa HP. Tanpa ini Play hanya mengirim string bahasa
    // HP, jadi bahasa yang dipilih di Setelan › Bahasa jatuh ke Inggris di instalasi Play.
    bundle {
        language {
            enableSplit = false
        }
    }

    signingConfigs {
        if (propertiKunci.containsKey("storeFile")) {
            create("release") {
                storeFile = rootProject.file(propertiKunci.getProperty("storeFile"))
                storePassword = propertiKunci.getProperty("storePassword")
                keyAlias = propertiKunci.getProperty("keyAlias")
                keyPassword = propertiKunci.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        // Hitungan perangkat aktif anonim (data/Detak.kt, web/src/worker.js). Debug tak mengirim apa pun,
        // jadi uji di komputer tak ikut terhitung. Ganti host saat domain sendiri dipasang (workers.dev
        // diblokir DNS sebagian ISP).
        debug {
            buildConfigField("String", "URL_DETAK", "\"\"")
        }
        release {
            buildConfigField("String", "URL_DETAK", "\"https://larkpdf.com/api/detak\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
            // Simbol native ikut ke AAB: crash liblarkengine/libpdfium di Play Console terbaca nama fungsinya.
            ndk {
                debugSymbolLevel = "FULL"
            }
        }
        // Untuk MERASAKAN kecepatan di HP sendiri, bukan untuk dirilis: persis rilis
        // (R8, tak debuggable) tapi bertanda tangan debug, jadi bisa dipasang di atas build debug.
        create("cepat") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }

    // 18 bahasa (sama dengan Lark Audio): terjemahan yang hilang membuat UI campur bahasa.
    lint {
        error += "MissingTranslation"
    }
}

dependencies {
    implementation(project(":engine"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.mlkit.document.scanner)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.language.id)
    implementation(libs.play.feature.delivery)
    implementation(libs.billing)
    testImplementation(libs.junit)
}

// Gerbang tanpa iklan: build rilis GAGAL bila SDK iklan/analitik/pelacak ikut masuk
// (langsung atau lewat dependensi transitif), atau manifest gabungan memuat izin ID iklan.
val sdkTerlarang = listOf(
    "com.google.android.gms:play-services-ads",
    "com.google.android.gms:play-services-ads-identifier",
    "com.google.android.gms:play-services-measurement",
    "com.google.firebase:firebase-analytics",
    "com.google.firebase:firebase-crashlytics",
    "com.facebook.android",
    "com.applovin",
    "com.unity3d.ads",
    "com.ironsource",
    "com.appsflyer",
    "com.adjust.sdk",
    "io.branch.sdk",
)

val periksaTanpaIklan = tasks.register("periksaTanpaIklan") {
    group = "verification"
    description = "Gagal bila SDK iklan/pelacak atau izin AD_ID ikut masuk build rilis."
    dependsOn("processReleaseMainManifest")
    val klasspath = configurations.named("releaseRuntimeClasspath")
    val manifest = layout.buildDirectory.file("intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml")
    doLast {
        val modul = klasspath.get().incoming.resolutionResult.allComponents.mapNotNull {
            (it.id as? org.gradle.api.artifacts.component.ModuleComponentIdentifier)?.let { m -> "${m.group}:${m.module}" }
        }
        val temuan = modul.filter { m ->
            sdkTerlarang.any { t -> if (':' in t) m == t || m.startsWith("$t-") else m.startsWith("$t:") || m.startsWith("$t.") }
        }
        if (temuan.isNotEmpty()) throw GradleException("SDK iklan/pelacak terdeteksi: ${temuan.joinToString()}")
        val berkas = manifest.get().asFile
        if (!berkas.exists()) throw GradleException("Manifest gabungan rilis tidak ditemukan: $berkas")
        if ("com.google.android.gms.permission.AD_ID" in berkas.readText()) throw GradleException("Izin AD_ID ada di manifest gabungan rilis")
        logger.lifecycle("Gerbang tanpa iklan: ${modul.size} modul diperiksa, bersih.")
    }
}

tasks.configureEach {
    if (name == "assembleRelease" || name == "bundleRelease") dependsOn(periksaTanpaIklan)
}
