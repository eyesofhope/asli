# ML Kit finds its component registrars through manifest metadata and reflection.
# The registrar constructor and getComponents() must survive R8 shrinking for the
# scanner clients (BarcodeScanning / TextRecognition) to find their components.
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    <init>();
    java.util.List getComponents();
}

# Room, OkHttp and kotlinx.serialization ship their own consumer rules; nothing else
# app-specific needs reflection, so keep this file small and intentional.
