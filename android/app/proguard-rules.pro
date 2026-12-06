# kotlinx.serialization brings its own consumer rules; these keep Kvick's serializable classes and their
# generated serializers as well, since rules.toml, settings and history are read through them.
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class io.github.hexagon.kvick.**$$serializer { *; }
-keepclassmembers class io.github.hexagon.kvick.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class net.peanuuutz.tomlkt.** { *; }
-dontwarn org.slf4j.**

# ML Kit GenAI (play build) is a beta and talks to AICore through reflection-heavy AIDL; keep it whole so R8 cannot
# break the on-device model in release builds.
-keep class com.google.mlkit.genai.** { *; }
-keep class com.google.android.gms.internal.mlkit_genai** { *; }
-dontwarn com.google.mlkit.genai.**
