plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.larkpdf.engine"
    compileSdk = 37
    ndkVersion = "28.2.13676358"

    defaultConfig {
        // 28: SharedMemory (API 27) untuk piksel lintas proses + Android 9 ke atas.
        minSdk = 28
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_static"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildFeatures {
        aidl = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}

// Biner PDFium tidak masuk git: diunduh + diverifikasi SHA-256 (pdfium.lock).
val ambilPdfium = tasks.register<Exec>("ambilPdfium") {
    val skrip = file("third_party/ambil-pdfium.ps1")
    inputs.file(skrip)
    inputs.file(file("third_party/pdfium.lock"))
    outputs.dir(file("third_party/pdfium"))
    commandLine("powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", skrip.absolutePath)
}

tasks.named("preBuild") {
    dependsOn(ambilPdfium)
}
