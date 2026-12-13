package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.os.Build
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.model.FileCategory
import com.example.model.FileItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * High-performance, scroll-safe thumbnail decoder & RAM cache for Ferrox.
 *
 * Extracts thumbnails for:
 * - Images (JPG, PNG, WEBP, GIF, BMP, HEIC, AVIF) via hardware-accelerated ImageDecoder / BitmapFactory
 * - Videos (MP4, MKV, WEBM, MOV, AVI, etc.) via ThumbnailUtils / MediaMetadataRetriever
 * - Audio (MP3, M4A, FLAC, OGG, etc.) embedded album art via MediaMetadataRetriever
 * - APK packages via PackageManager archive app icon extraction
 * - PDF documents (page 1 preview) via PdfRenderer
 *
 * Designed specifically for 60-120fps fast-fling scrolling:
 * - Synchronous O(1) RAM LruCache lookup (zero recomposition/flicker on cache hit)
 * - Negative miss cache so files without thumbnails are never re-probed
 * - Bounded 3-worker IO pool so thumbnail extraction never starves folder browsing
 */
object FileThumbnailEngine {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val decodeDispatcher = Dispatchers.IO.limitedParallelism(3)

    private val maxCacheKb: Int = run {
        val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        (maxMemoryKb / 10).coerceIn(8 * 1024, 28 * 1024)
    }

    private val memoryCache = object : LruCache<String, ImageBitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return ((value.width.toLong() * value.height.toLong() * 4L) / 1024L).toInt().coerceAtLeast(1)
        }
    }

    private val missingThumbKeys: MutableSet<String> = Collections.synchronizedSet(
        object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean {
                return size > 1000
            }
        }.let { Collections.newSetFromMap(it) }
    )

    fun cacheKey(item: FileItem, targetPx: Int): String =
        "${item.path}|${item.lastModified}|$targetPx"

    fun getCached(key: String): ImageBitmap? = memoryCache.get(key)

    fun isKnownMissing(key: String): Boolean = missingThumbKeys.contains(key)

    suspend fun loadThumbnail(
        context: Context,
        item: FileItem,
        targetPx: Int
    ): ImageBitmap? {
        if (!item.supportsThumbnail) return null
        val key = cacheKey(item, targetPx)
        memoryCache.get(key)?.let { return it }
        if (missingThumbKeys.contains(key)) return null

        val appContext = context.applicationContext
        val bitmap: Bitmap? = withContext(decodeDispatcher) {
            try {
                val file = File(item.path)
                if (!file.exists() || !file.canRead()) return@withContext null
                when {
                    item.category == FileCategory.IMAGE -> decodeImageThumbnail(file, targetPx)
                    item.category == FileCategory.VIDEO -> decodeVideoThumbnail(file, targetPx)
                    item.category == FileCategory.AUDIO -> decodeAudioAlbumArt(file, targetPx)
                    item.category == FileCategory.APK -> decodeApkIcon(appContext, file, targetPx)
                    item.extension == "pdf" -> decodePdfThumbnail(file, targetPx)
                    else -> null
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
        }

        if (bitmap == null) {
            missingThumbKeys.add(key)
            return null
        }

        val imageBitmap = bitmap.asImageBitmap()
        memoryCache.put(key, imageBitmap)
        return imageBitmap
    }

    private fun decodeImageThumbnail(file: File, targetPx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(file)
            return runCatching {
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM)
                    val srcW = info.size.width.coerceAtLeast(1)
                    val srcH = info.size.height.coerceAtLeast(1)
                    val scale = targetPx.toFloat() / min(srcW, srcH).toFloat()
                    if (scale < 1f) {
                        val outW = (srcW * scale).roundToInt().coerceIn(1, targetPx * 2)
                        val outH = (srcH * scale).roundToInt().coerceIn(1, targetPx * 2)
                        decoder.setTargetSize(outW, outH)
                    }
                }
            }.getOrNull()
        }
        return decodeBitmapFactorySampled(file.absolutePath, targetPx)
    }

    private fun decodeBitmapFactorySampled(path: String, targetPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, targetPx, targetPx)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    private suspend fun decodeVideoThumbnail(file: File, targetPx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                val bmp = runCatching {
                    ThumbnailUtils.createVideoThumbnail(file, Size(targetPx, targetPx), signal)
                }.getOrNull()
                if (cont.isActive) cont.resume(bmp)
            }
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    1_000_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    targetPx,
                    targetPx
                ) ?: retriever.getScaledFrameAtTime(
                    0L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    targetPx,
                    targetPx
                )
            } else {
                val raw = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L)
                raw?.let {
                    ThumbnailUtils.extractThumbnail(
                        it,
                        targetPx,
                        targetPx,
                        ThumbnailUtils.OPTIONS_RECYCLE_INPUT
                    )
                }
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeAudioAlbumArt(file: File, targetPx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val art = retriever.embeddedPicture ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(art, 0, art.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, targetPx, targetPx)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeByteArray(art, 0, art.size, opts)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    @Suppress("DEPRECATION")
    private fun decodeApkIcon(context: Context, file: File, targetPx: Int): Bitmap? {
        val pm = context.packageManager
        val pkgInfo = pm.getPackageArchiveInfo(file.absolutePath, 0) ?: return null
        val appInfo = pkgInfo.applicationInfo ?: return null
        appInfo.sourceDir = file.absolutePath
        appInfo.publicSourceDir = file.absolutePath
        val drawable = appInfo.loadIcon(pm) ?: return null

        val size = targetPx.coerceIn(48, 192)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        return bitmap
    }

    private fun decodePdfThumbnail(file: File, targetPx: Int): Bitmap? {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var page: PdfRenderer.Page? = null
        return try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            if (renderer.pageCount <= 0) return null
            page = renderer.openPage(0)
            val pageW = page.width.coerceAtLeast(1)
            val pageH = page.height.coerceAtLeast(1)
            val scale = targetPx.toFloat() / max(pageW, pageH).toFloat()
            val outW = (pageW * scale).roundToInt().coerceIn(32, targetPx)
            val outH = (pageH * scale).roundToInt().coerceIn(32, targetPx)
            val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { page?.close() }
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
    }

    private fun computeInSampleSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (srcH > reqH || srcW > reqW) {
            val halfH = srcH / 2
            val halfW = srcW / 2
            while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
