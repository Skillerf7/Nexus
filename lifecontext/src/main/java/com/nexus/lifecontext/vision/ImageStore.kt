package com.nexus.lifecontext.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import com.nexus.core.logging.NexusLogger
import com.nexus.core.result.NexusResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/**
 * Importiert vom Benutzer gewählte Fotos in den PRIVATEN App-Speicher (verkleinert, als JPEG neu kodiert –
 * dabei gehen EXIF-Daten wie GPS-Position verloren). Nichts wird hochgeladen.
 */
class ImageStore(private val context: Context) {

    private val dir: File get() = File(context.filesDir, "images").apply { mkdirs() }

    suspend fun importFromUri(uri: Uri): NexusResult<String> = withContext(Dispatchers.IO) {
        try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val longest = max(info.size.width, info.size.height)
                if (longest > MAX_SIDE) {
                    val scale = MAX_SIDE.toFloat() / longest
                    decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val file = File(dir, "img-${System.currentTimeMillis()}-${(Math.random() * 1000).toInt()}.jpg")
            FileOutputStream(file).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)) {
                    return@withContext NexusResult.error("Das Bild konnte nicht gespeichert werden.")
                }
            }
            bitmap.recycle()
            NexusResult.success(file.absolutePath)
        } catch (e: Exception) {
            NexusResult.error("Das Bild konnte nicht gelesen werden (${e.message ?: e.javaClass.simpleName}).", e)
        }
    }

    /** Lädt ein gespeichertes Bild verkleinert (für Vorschau und Analyse). */
    suspend fun loadBitmap(path: String, maxSide: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (!isOwnFile(path)) return@withContext null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0) return@withContext null
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (e: Exception) {
            NexusLogger.w("Bild konnte nicht geladen werden: ${e.message}")
            null
        }
    }

    /** Originalgröße (Breite, Höhe) ohne das Bild zu laden. */
    fun imageSize(path: String): Pair<Int, Int>? {
        if (!isOwnFile(path)) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        return if (bounds.outWidth > 0) bounds.outWidth to bounds.outHeight else null
    }

    fun delete(path: String) {
        if (isOwnFile(path)) File(path).delete()
    }

    /** Es werden nur Dateien im eigenen Bildordner gelesen oder gelöscht. */
    fun isOwnFile(path: String): Boolean = try {
        File(path).canonicalPath.startsWith(dir.canonicalPath + File.separator)
    } catch (e: Exception) {
        false
    }

    private companion object {
        const val MAX_SIDE = 1280
    }
}
