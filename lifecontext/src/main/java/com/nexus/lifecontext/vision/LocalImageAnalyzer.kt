package com.nexus.lifecontext.vision

import com.nexus.core.result.NexusResult
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Objekterkennung mit ML Kit „Image Labeling“ (Basismodell, ca. 400 Allgemeinbegriffe wie „Jeans“ oder „Jacket“).
 * Das Modell ist im APK gebündelt und läuft offline auf dem Gerät. Es beschreibt keine freien Szenen
 * wie ein Sprach-Bild-Modell, sondern liefert nur Stichwörter mit Wahrscheinlichkeit.
 */
class MlKitImageLabeler(private val store: ImageStore) : ImageLabeler {

    override suspend fun label(path: String): NexusResult<List<ImageLabelResult>> {
        val bitmap = store.loadBitmap(path, 640)
            ?: return NexusResult.error("Das Bild konnte nicht geladen werden.")
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.5f).build())
        return try {
            suspendCancellableCoroutine<NexusResult<List<ImageLabelResult>>> { cont ->
                labeler.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { labels ->
                        if (cont.isActive) {
                            cont.resume(NexusResult.success(labels.map { ImageLabelResult(it.text, it.confidence) }.take(6)))
                        }
                    }
                    .addOnFailureListener { e ->
                        if (cont.isActive) cont.resume(NexusResult.error("Die Objekterkennung ist fehlgeschlagen: ${e.message}", e))
                    }
            }
        } finally {
            labeler.close()
            bitmap.recycle()
        }
    }
}

/** Kombiniert Farb-/Strukturanalyse (immer verfügbar) mit optionaler Objekterkennung. */
class LocalImageAnalyzer(
    private val store: ImageStore,
    private val labeler: ImageLabeler?
) : ImageAnalyzer {

    override suspend fun analyze(path: String): NexusResult<ImageAnalysis> {
        val small = store.loadBitmap(path, 128)
            ?: return NexusResult.error("Das Bild konnte nicht geladen werden.")
        val stats = try {
            val pixels = IntArray(small.width * small.height)
            small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
            PixelStats.analyze(pixels, small.width, small.height)
        } finally {
            small.recycle()
        }
        val notes = ArrayList<String>()
        var labels: List<ImageLabelResult> = emptyList()
        if (labeler == null) {
            notes.add("Hinweis: Objekterkennung ist nicht eingebunden – nur Farben und Oberfläche wurden bestimmt.")
        } else {
            when (val r = labeler.label(path)) {
                is NexusResult.Success -> labels = r.data
                is NexusResult.Error -> notes.add("Hinweis: ${r.message}")
                NexusResult.Loading -> Unit
            }
            if (labels.isEmpty() && notes.isEmpty()) notes.add("Hinweis: Die Objekterkennung hat nichts sicher erkannt.")
        }
        val result = stats
        val size = store.imageSize(path) ?: (0 to 0)
        return NexusResult.success(
            ImageAnalysis(size.first, size.second, result.colors, result.brightness, result.texture, labels, notes)
        )
    }
}
