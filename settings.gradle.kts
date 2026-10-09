pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "LarkPdfReader"

// :app    — Activity, navigasi, layar
// :engine — Lark Engine: JNI C++ di atas PDFium, berjalan di proses terisolasi
include(":app", ":engine")
