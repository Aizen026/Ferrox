# Keep Ferrox Rust JNI bridge entrypoints intact under R8 minification
-keep class com.example.engine.RustEngineBridge {
    *;
}

# Keep Zip4j & Apache Commons Compress codecs used reflectively or via service loaders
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
