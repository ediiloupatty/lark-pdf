# Metode native (NativeMesin) sudah dijaga aturan bawaan proguard-android-optimize.txt.

# ML Kit (pemindai) dan datatransport-nya memuat registrar lewat refleksi dari
# manifest (Class.getDeclaredConstructor()). R8 mode penuh membuang konstruktor
# kosongnya, lalu MlKitContext tak punya SharedPrefManager dan Pindai crash.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-keep class * implements com.google.android.datatransport.runtime.backends.BackendFactory { <init>(); }
