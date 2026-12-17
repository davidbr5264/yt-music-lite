# Rules mirror the ones the official NewPipe app ships with the same extractor.
# Obfuscation stays off: the extractor/Rhino/protobuf use reflection, and readable
# stack traces matter more than a few KB for a personal app. Shrinking still applies.
-dontobfuscate

# Extractor: localized "time ago" patterns are loaded by name at runtime
-keep class org.schabi.newpipe.extractor.timeago.patterns.** { *; }

# Rhino + Rhino Engine (used for YouTube JS evaluation)
-keep class org.mozilla.javascript.* { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.javascript.engine.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.JavaToJSONConverters
-dontwarn org.mozilla.javascript.tools.**
-keep class javax.script.** { *; }
-dontwarn javax.script.**
-keep class jdk.dynalink.** { *; }
-dontwarn jdk.dynalink.**

# Protobuf-lite generated messages (extractor uses it for YouTube requests)
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    <fields>;
}

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn com.google.re2j.**
