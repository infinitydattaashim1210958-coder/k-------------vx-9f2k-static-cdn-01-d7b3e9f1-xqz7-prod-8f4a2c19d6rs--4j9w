# CloudShelf ProGuard / R8 rules
-keepattributes *Annotation*, InnerClasses, Signature
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# JNA and UniFFI native bindings
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.Library { *; }
-keep class * implements com.sun.jna.Structure { *; }
-keep class uniffi.artefact.** { *; }
-dontwarn java.awt.**
-dontwarn com.sun.jna.**
