package com.example.engine

/**
 * JNI bridge for the Rust `ferrox_core` native shared library (`rust_core/`).
 *
 * When `libferrox_core.so` is compiled into `app/src/main/jniLibs/` (automatically via
 * `.github/workflows/build-rust-apk.yml` or locally via `cargo-ndk`), native Rust
 * functions execute directly. Otherwise Ferrox transparently falls back to its
 * built-in Kotlin/JVM engine with identical semantics.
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
            runCatching { nativeVersion() }.getOrDefault("ferrox_core 0.2.0 (Rust Native JNI)")
        } else {
            "Ferrox Kotlin Engine (Rust JNI Ready)"
        }

    val engineModeBadge: String
        get() = if (isRustNativeLoaded) "RUST NATIVE" else "KOTLIN CORE"

    fun computeSha256OrNull(filePath: String): String? {
        if (!isRustNativeLoaded) return null
        return runCatching {
            nativeSha256(filePath).takeIf { it.length == 64 }
        }.getOrNull()
    }

    fun computeMd5OrNull(filePath: String): String? {
        if (!isRustNativeLoaded) return null
        return runCatching {
            nativeMd5(filePath).takeIf { it.length == 32 }
        }.getOrNull()
    }

    fun computeCrc32OrNull(filePath: String): String? {
        if (!isRustNativeLoaded) return null
        return runCatching {
            nativeCrc32(filePath).takeIf { it.length == 8 }
        }.getOrNull()
    }

    fun createTarGzNativeOrFalse(sourcePath: String, outputPath: String): Boolean {
        if (!isRustNativeLoaded) return false
        return runCatching { nativeCreateTarGz(sourcePath, outputPath) }.getOrDefault(false)
    }

    fun extractTarGzNativeOrNull(archivePath: String, destDir: String): Int? {
        if (!isRustNativeLoaded) return null
        return runCatching {
            nativeExtractTarGz(archivePath, destDir).takeIf { it >= 0 }
        }.getOrNull()
    }

    fun extractZipNativeOrNull(archivePath: String, destDir: String): Int? {
        if (!isRustNativeLoaded) return null
        return runCatching {
            nativeExtractZip(archivePath, destDir).takeIf { it >= 0 }
        }.getOrNull()
    }

    private external fun nativeVersion(): String
    private external fun nativeSha256(path: String): String
    private external fun nativeMd5(path: String): String
    private external fun nativeCrc32(path: String): String
    private external fun nativeCreateTarGz(sourcePath: String, outputPath: String): Boolean
    private external fun nativeExtractTarGz(archivePath: String, destDir: String): Int
    private external fun nativeExtractZip(archivePath: String, destDir: String): Int
}
