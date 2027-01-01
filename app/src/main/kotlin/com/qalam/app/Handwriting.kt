package com.qalam.app

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.Ink
import com.qalam.app.core.Stroke

/**
 * Turns Arabic handwriting into typed words on the device itself. The language file is downloaded the
 * first time, and after that it works without the internet.
 */
object Handwriting {
    fun read(strokes: List<Stroke>, waiting: () -> Unit, language: String = "ar", done: (String?) -> Unit) {
        val id = DigitalInkRecognitionModelIdentifier.fromLanguageTag(language) ?: return done(null)
        val model = DigitalInkRecognitionModel.builder(id).build()
        val store = RemoteModelManager.getInstance()
        store.isModelDownloaded(model).addOnSuccessListener { there ->
            if (!there) waiting()
            store.download(model, DownloadConditions.Builder().build())
                .addOnSuccessListener {
                    val reader = DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(model).build())
                    val lines = lines(strokes)
                    val words = ArrayList<String>()
                    fun next(i: Int) {
                        if (i == lines.size) {
                            reader.close()
                            done(words.joinToString("\n").ifBlank { null })
                            return
                        }
                        val ink = Ink.builder()
                        lines[i].forEach { s ->
                            val one = Ink.Stroke.builder()
                            s.points.forEach { one.addPoint(Ink.Point.create(it.x, it.y)) }
                            ink.addStroke(one.build())
                        }
                        reader.recognize(ink.build())
                            .addOnSuccessListener { r -> r.candidates.firstOrNull()?.let { words.add(it.text) }; next(i + 1) }
                            .addOnFailureListener { reader.close(); done(null) }
                    }
                    next(0)
                }
                .addOnFailureListener { done(null) }
        }.addOnFailureListener { done(null) }
    }

    /** Strokes that share the same height belong to one line; lines are read from the top down. */
    fun lines(strokes: List<Stroke>): List<List<Stroke>> {
        val tall = strokes.map { it.bounds.bottom - it.bounds.top }.sorted()
        // the usual letter height, so dots and marks join their line
        val usual = tall.getOrElse(tall.size * 3 / 4) { 20f }.coerceAtLeast(12f)
        val rows = ArrayList<MutableList<Stroke>>()
        var last = 0f
        strokes.sortedBy { it.bounds.centerY }.forEach { s ->
            if (rows.isEmpty() || s.bounds.centerY - last > usual) rows.add(mutableListOf())
            rows.last().add(s)
            last = s.bounds.centerY
        }
        return rows.map { row -> row.sortedBy { it.order } }
    }
}
