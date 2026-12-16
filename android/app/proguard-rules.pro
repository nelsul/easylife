# kotlinx.serialization keeps what it needs through its own consumer rules; OkHttp and Coil too.
# The rules below are the app's own.

# ML Kit (the NFC-e QR reader) finds its components by reflection, through their no-argument
# constructors: without these rules R8 strips them and scanning fails in release builds only.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-keep class com.google.mlkit.**.*Registrar { <init>(); }
