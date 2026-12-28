package com.learn.deutsch.features.whiteboard

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * German handwriting → text with ML Kit Digital Ink Recognition (model "de-DE", recognizes ä, ö,
 * ü, ß). The model (~20 MB) downloads once, then recognition works offline on the phone.
 * Only recognition: grammar correction is the AI's job, separately.
 */
@Singleton
open class InkRecognizer @Inject constructor() {
    private val model by lazy {
        DigitalInkRecognitionModel.builder(
            requireNotNull(DigitalInkRecognitionModelIdentifier.fromLanguageTag("de-DE")),
        ).build()
    }
    private val models by lazy { RemoteModelManager.getInstance() }
    private var recognizer: DigitalInkRecognizer? = null

    open suspend fun isDownloaded(): Boolean = models.isModelDownloaded(model).await()

    /** Downloads the German model if needed (any network; it's small). */
    open suspend fun download() {
        if (!isDownloaded()) models.download(model, DownloadConditions.Builder().build()).await()
    }

    /**
     * The best guesses for [strokes], most likely first (up to ML Kit's ~10 candidates), so the
     * user picks instead of the app silently taking a possibly wrong word. Empty: nothing read.
     */
    open suspend fun recognize(strokes: List<InkStroke>): List<String> {
        if (strokes.isEmpty()) return emptyList()
        download()
        val ink = Ink.builder().apply {
            strokes.forEach { s ->
                addStroke(Ink.Stroke.builder().apply { s.points.forEach { addPoint(Ink.Point.create(it.x, it.y, it.t)) } }.build())
            }
        }.build()
        val r = recognizer ?: DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(model).build())
            .also { recognizer = it }
        return r.recognize(ink).await().candidates.map { it.text.trim() }.filter { it.isNotEmpty() }.distinct()
    }
}
