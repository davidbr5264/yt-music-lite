# ---- NewPipeExtractor (see its README + NewPipe app rules) ----
-keep class org.schabi.newpipe.extractor.** { *; }
-dontwarn org.schabi.newpipe.extractor.**
-keep class org.ocpsoft.prettytime.i18n.Resources* { *; }

# Protobuf-lite messages used by the YouTube extractor
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    <fields>;
}

# ---- Rhino JS engine (YouTube signature / throttling-param decoding) ----
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.JavaToJSONConverters
-dontwarn org.mozilla.javascript.tools.**
-dontwarn org.mozilla.classfile.**
-keep class javax.script.** { *; }
-dontwarn javax.script.**
-keep class jdk.dynalink.** { *; }
-dontwarn jdk.dynalink.**
-dontwarn java.beans.**

# ---- Misc optional references that R8 would otherwise fail on ----
-dontwarn org.jspecify.annotations.**
-dontwarn javax.annotation.**
-dontwarn okhttp3.internal.platform.**
