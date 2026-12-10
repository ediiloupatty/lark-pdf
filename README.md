# Lark PDF Reader: Simple & Fast

A fast, simple PDF reader and editor for Android. Free, no ads, no tracking SDKs, and fully open source.

[Google Play](https://play.google.com/store/apps/details?id=com.larkpdf.app) · [larkpdf.com](https://larkpdf.com)

## Features

- **Read:** smooth zoom, page grid, search, reading mode, night mode, right-to-left paging, read aloud
- **Annotate:** highlight, draw, shapes, notes, fill forms, sign
- **Edit:** edit text and images, redact, check digital signatures
- **Pages:** merge, split, reorder, insert, password protect
- **Convert:** scan to PDF with OCR, PDF to Word, translate, compare two PDFs
- 18 languages and a home screen widget

All PDF work runs on the device. Network is used only for an anonymous active-device count (can be turned off in Settings), bug and crash reports you choose to send, and downloading translation models.

## How it works

The app runs on **Lark Engine**, its own PDF engine: a C++ JNI layer over [PDFium](https://pdfium.googlesource.com/pdfium/) for rendering and [qpdf](https://github.com/qpdf/qpdf) for writing, running in isolated processes so a broken file cannot crash the app.

| Folder | What |
| --- | --- |
| `app/` | Android app (Kotlin, Jetpack Compose) |
| `engine/` | Lark Engine (C++ / JNI, PDFium + qpdf) |
| `terjemah/` | On-demand translate module (ML Kit) |
| `web/` | Website and a small Cloudflare Worker API |
| `branding/` | Logo and store assets |

Code identifiers and comments are mostly in Indonesian.

## Build

Needs Android Studio (its bundled JDK), Android SDK and NDK. The first build downloads PDFium and builds qpdf from source, both pinned by SHA-256. These steps use PowerShell, so building currently works on Windows.

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat :engine:testDebugUnitTest :app:assembleDebug
```

Release builds are signed only when a `keystore.properties` file is present (not in this repo).

## Contributing

Issues and pull requests are welcome.

## License

[Apache License 2.0](LICENSE). Bundled libraries keep their own licenses: PDFium (BSD-3-Clause), qpdf (Apache 2.0), libjpeg-turbo (IJG / BSD-3-Clause).

The license covers the code, not the Lark PDF name and logo. Please use your own name and icon if you publish a fork.
