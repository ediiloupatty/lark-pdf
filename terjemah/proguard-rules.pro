# Registrar ML Kit dimuat lewat refleksi dari manifest (lihat app/proguard-rules.pro).
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
