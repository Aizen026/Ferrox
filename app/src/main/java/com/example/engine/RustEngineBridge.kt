package com.example.engine

/**
 * JNI bridge for the multi-threaded Rust `ferrox_core` native library (`rust_core/`).
 *
 * When `libferrox_core.so` is bundled inside `app/src/main/jniLibs/` (built automatically
 * via `.github/workflows/build-rust-apk.yml`), Ferrox dispatches hashing, parallel folder
 * search, folder sizing, ZIP, TAR.GZ, and ZSTD operations directly to native Rust.
 */
object RustEngineBridge {

    val isRustNativeLoaded: Boolean = try {
        System.loadLibrary("ferrox_core")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: SecurityException) {
        false
    }

    val activeEngineName: String
        get() = if (isRustNativeLoaded) {
            runCatching { nativeVersion() }.getOrDefault("ferrox_core 0.3.0 (Rust Rayon + Zstd JNI)")
        } else {
            "Ferrox Kotlin Engine (Rust JNI Ready)"
        }

    val engineModeBadge: String
        get() = if (isRustNativeLoaded) "RUST NATIVE" else "KOTLIN CORE"

    fun computeSha256OrNull(filePath: String): String? =
        if (!isRustNativeLoaded) null
        else runCatching { nativeSha256(filePath).takeIf { it.length == 64 } }.getOrNull()

    fun computeMd5OrNull(filePath: String): String? =
        if (!isRustNativeLoaded) null
        else runCatching { nativeMd5(filePath).takeIf { it.length == 32 } }.getOrNull()

    fun computeCrc32OrNull(filePath: String): String? =
        if (!isRustNativeLoaded) null
        else runCatching { nativeCrc32(filePath).takeIf { it.length == 8 } }.getOrNull()

    fun fastDirSizeOrNull(dirPath: String): Long? =
        if (!isRustNativeLoaded) null
        else runCatching { nativeFastDirSize(dirPath).takeIf { it >= 0L } }.getOrNull()

    fun fastSearchOrNull(rootPath: String, query: String, includeHidden: Boolean, limit: Int): List<String>? =
        if (!isRustNativeLoaded) null
        else runCatching {
            nativeFastSearch(rootPath, query, includeHidden, limit)
                .lineSequence()
                .filter { it.isNotBlank() }
                .toList()
        }.getOrNull()

    fun createZipNativeOrFalse(sourcePath: String, outputPath: String): Boolean =
        if (!isRustNativeLoaded) false
        else runCatching { nativeCreateZip(sourcePath, outputPath) }.getOrDefault(false)

    fun createTarGzNativeOrFalse(sourcePath: String, outputPath: String): Boolean =
        if (!isRustNativeLoaded) false
        else runCatching { nativeCreateTarGz(sourcePath, outputPath) }.getOrDefault(false)

    fun extractTarGzNativeOrNull(archivePath: String, destDir: String): Int? =
        if (!isRustNativeLoaded) null
        else runCatching { nativeExtractTarGz(archivePath, destDir).takeIf { it >= 0 } }.getOrNull()

    fun extractZipNativeOrNull(archivePath: String, destDir: String): Int? =
        if (!isRustNativeLoaded) null
        else runCatching { nativeExtractZip(archivePath, destDir).takeIf { it >= 0 } }.getOrNull()

    fun createZstNativeOrFalse(sourcePath: String, outputPath: String, level: Int = 3): Boolean =
        if (!isRustNativeLoaded) false
        else runCatching { nativeCreateZst(sourcePath, outputPath, level) }.getOrDefault(false)

    fun extractZstNativeOrFalse(archivePath: String, outputPath: String): Boolean =
        if (!isRustNativeLoaded) false
        else runCatching { nativeExtractZst(archivePath, outputPath) }.getOrDefault(false)

    private external fun nativeVersion(): String
    private external fun nativeSha256(path: String): String
    private external fun nativeMd5(path: String): String
    private external fun nativeCrc32(path: String): String
    private external fun nativeFastDirSize(path: String): Long
    private external fun nativeFastSearch(rootPath: String, query: String, includeHidden: Boolean, limit: Int): String
    private external fun nativeCreateZip(sourcePath: String, outputPath: String): Boolean
    private external fun nativeCreateTarGz(sourcePath: String, outputPath: String): Boolean
    private external fun nativeExtractTarGz(archivePath: String, destDir: String): Int
    private external fun nativeExtractZip(archivePath: String, destDir: String): Int
    private external fun nativeCreateZst(sourcePath: String, outputPath: String, level: Int): Boolean
    private external fun nativeExtractZst(archivePath: String, outputPath: String): Boolean
}
