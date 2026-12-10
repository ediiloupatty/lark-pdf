// Modul fitur on-demand "terjemah": ML Kit Translate (libtranslate_jni.so ±16 MB terpasang per ABI)
// tak ikut unduhan pertama. Play mengirimnya saat Terjemah pertama dipakai (app/data/ModulTerjemah.kt).
// Terjemahan berjalan di proses :terjemah (LayananTerjemah) karena ML Kit mendaftarkan komponennya
// saat proses mulai; proses utama sudah mulai sebelum modul ini terpasang.
plugins {
    alias(libs.plugins.android.dynamic.feature)
}

android {
    namespace = "com.larkpdf.terjemah"
    compileSdk = 37

    defaultConfig {
        minSdk = 28
        // Sama dengan ABI app dan Lark Engine.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    buildTypes {
        release {
            proguardFiles("proguard-rules.pro")
        }
        create("cepat") {
            proguardFiles("proguard-rules.pro")
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":app"))
    implementation(libs.mlkit.translate)
}
