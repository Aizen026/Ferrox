# Keep Ferrox Rust JNI bridge entrypoints intact under R8 minification
-keep class com.example.engine.RustEngineBridge {
    *;
}

# Keep Zstd-JNI native bindings
-keep class com.github.luben.zstd.** { *; }
-dontwarn com.github.luben.zstd.**

# Keep Junrar, Zip4j & Apache Commons Compress codecs
-keep class com.github.junrar.** { *; }
-dontwarn com.github.junrar.**
-dontwarn org.slf4j.**

-keep class net.lingala.zip4j.** { *; }
-dontwarn net.lingala.zip4j.**

-keep class org.apache.commons.compress.archivers.sevenz.** { *; }
-keep class org.apache.commons.compress.compressors.** { *; }
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn javax.naming.**
-dontwarn java.lang.instrument.**
-dontwarn java.nio.file.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

# Preserve clean stack trace line numbers for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
