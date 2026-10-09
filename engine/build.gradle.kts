plugins {
    alias(libs.plugins.android.library)
}

val versiNdk = "28.2.13676358"
val versiCMake = "3.22.1"
val daftarAbi = listOf("arm64-v8a", "armeabi-v7a", "x86_64")

android {
    namespace = "com.larkpdf.engine"
    compileSdk = 37
    ndkVersion = versiNdk

    defaultConfig {
        // 28: SharedMemory (API 27) untuk piksel lintas proses + Android 9 ke atas.
        minSdk = 28
        ndk {
            abiFilters += daftarAbi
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
            version = versiCMake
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

// qpdf + libjpeg-turbo dibangun statis per ABI dari sumber resmi (SHA-256 di qpdf.lock), sekali saja.
val siapkanQpdf = tasks.register<Exec>("siapkanQpdf") {
    val skrip = file("third_party/siapkan-qpdf.ps1")
    val sdk = androidComponents.sdkComponents.sdkDirectory.get().asFile.absolutePath
    inputs.file(skrip)
    inputs.file(file("third_party/qpdf.lock"))
    daftarAbi.forEach { outputs.file(file("third_party/qpdf/$it/VERSI")) }
    listOf("LICENSE-qpdf.txt", "NOTICE-qpdf.md", "LICENSE-libjpeg-turbo.md").forEach { outputs.file(file("third_party/qpdf/$it")) }
    commandLine(
        "powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", skrip.absolutePath,
        "-Sdk", sdk, "-Ndk", versiNdk, "-CMakeVersi", versiCMake, "-Abi", daftarAbi.joinToString(","),
    )
}

tasks.named("preBuild") {
    dependsOn(ambilPdfium, siapkanQpdf)
}

/** Lisensi qpdf + libjpeg-turbo → assets/lisensi (PDFium sudah di src/main/assets), tampil di Setelan › Lisensi. */
abstract class LisensiMesin : DefaultTask() {
    @get:InputFiles
    abstract val sumber: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val keluar: DirectoryProperty

    @TaskAction
    fun salin() {
        val folder = keluar.get().dir("lisensi").asFile
        folder.deleteRecursively()
        folder.mkdirs()
        val qpdf = listOf("LICENSE-qpdf.txt", "NOTICE-qpdf.md").map { n -> sumber.files.first { it.name == n }.readText() }
        File(folder, "qpdf.txt").writeText(qpdf.joinToString("\n\n"))
        sumber.files.first { it.name == "LICENSE-libjpeg-turbo.md" }.copyTo(File(folder, "libjpeg-turbo.txt"))
    }
}

val lisensiMesin = tasks.register<LisensiMesin>("lisensiMesin") {
    dependsOn(siapkanQpdf)
    sumber.from(
        file("third_party/qpdf/LICENSE-qpdf.txt"),
        file("third_party/qpdf/NOTICE-qpdf.md"),
        file("third_party/qpdf/LICENSE-libjpeg-turbo.md"),
    )
}

androidComponents {
    onVariants { varian ->
        varian.sources.assets?.addGeneratedSourceDirectory(lisensiMesin, LisensiMesin::keluar)
    }
}
