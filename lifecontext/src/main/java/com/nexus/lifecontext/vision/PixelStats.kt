package com.nexus.lifecontext.vision

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Reine Pixel-Mathematik ohne Android-Klassen (damit sie auf der JVM testbar ist). */
object ColorNamer {

    fun name(r: Int, g: Int, b: Int): String {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val maxV = max(rf, max(gf, bf))
        val minV = min(rf, min(gf, bf))
        val delta = maxV - minV
        val v = maxV
        val s = if (maxV == 0f) 0f else delta / maxV

        if (v < 0.15f) return "schwarz"
        if (s < 0.12f) {
            return when {
                v < 0.35f -> "dunkelgrau"
                v < 0.65f -> "grau"
                v < 0.88f -> "hellgrau"
                else -> "weiß"
            }
        }
        val hue = when {
            delta == 0f -> 0f
            maxV == rf -> 60f * (((gf - bf) / delta + 6f) % 6f)
            maxV == gf -> 60f * ((bf - rf) / delta + 2f)
            else -> 60f * ((rf - gf) / delta + 4f)
        }
        return when {
            hue < 15f || hue >= 345f -> when {
                v < 0.45f -> "dunkelrot"
                s < 0.4f && v > 0.8f -> "rosa"
                else -> "rot"
            }
            hue < 45f -> when {
                s < 0.35f && v > 0.7f -> "beige"
                v < 0.6f -> "braun"
                else -> "orange"
            }
            hue < 70f -> when {
                s < 0.35f -> "beige"
                v < 0.6f -> "oliv"
                else -> "gelb"
            }
            hue < 160f -> if (v < 0.4f) "dunkelgrün" else "grün"
            hue < 200f -> "türkis"
            hue < 250f -> when {
                v < 0.45f -> "dunkelblau"
                v > 0.8f && s < 0.5f -> "hellblau"
                else -> "blau"
            }
            hue < 290f -> "lila"
            else -> if (v > 0.7f) "rosa" else "lila"
        }
    }
}

object PixelStats {

    data class Result(val colors: List<ColorShare>, val brightness: Float, val texture: TextureLevel)

    /**
     * @param argb Pixel (Zeile für Zeile) eines kleinen, bereits verkleinerten Bildes
     * Ausgewertet wird nur die Bildmitte, damit Hintergrund und Rand weniger zählen.
     */
    fun analyze(argb: IntArray, width: Int, height: Int): Result {
        require(argb.size >= width * height && width > 0 && height > 0) { "Ungültige Bildgröße" }
        val x0 = (width * 0.2f).toInt()
        val x1 = max(x0 + 1, (width * 0.8f).toInt())
        val y0 = (height * 0.15f).toInt()
        val y1 = max(y0 + 1, (height * 0.85f).toInt())

        val counts = HashMap<String, Int>()
        var total = 0
        var lumSum = 0.0
        var gradSum = 0.0
        var gradCount = 0

        for (y in y0 until y1) {
            var prevLum = -1
            for (x in x0 until x1) {
                val p = argb[y * width + x]
                if ((p ushr 24) < 128) continue
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                counts.merge(ColorNamer.name(r, g, b), 1, Int::plus)
                total++
                val lum = (0.299 * r + 0.587 * g + 0.114 * b).toInt()
                lumSum += lum
                if (prevLum >= 0) {
                    gradSum += abs(lum - prevLum)
                    gradCount++
                }
                prevLum = lum
            }
        }
        if (total == 0) return Result(emptyList(), 0f, TextureLevel.SMOOTH)

        val colors = counts.entries
            .map { ColorShare(it.key, it.value.toFloat() / total) }
            .filter { it.share >= 0.05f }
            .sortedByDescending { it.share }
            .take(3)
        val meanGrad = if (gradCount == 0) 0.0 else gradSum / gradCount
        val texture = when {
            meanGrad < 6.0 -> TextureLevel.SMOOTH
            meanGrad < 14.0 -> TextureLevel.MODERATE
            else -> TextureLevel.STRUCTURED
        }
        return Result(colors, (lumSum / total / 255.0).toFloat(), texture)
    }
}
