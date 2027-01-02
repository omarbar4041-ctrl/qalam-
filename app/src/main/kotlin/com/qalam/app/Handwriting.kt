package com.qalam.app

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.Ink
import com.google.mlkit.vision.digitalink.RecognitionContext
import com.google.mlkit.vision.digitalink.WritingArea
import com.qalam.app.core.HandLines
import com.qalam.app.core.Stroke

/**
 * Turns handwriting into typed words on the device itself. The language file is downloaded the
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
                    val arabic = language.startsWith("ar")
                    // every line, cut at its commas and full stops
                    val pieces = lines(strokes).flatMapIndexed { row, line -> HandLines.parts(line, arabic).map { row to it } }
                    val rows = LinkedHashMap<Int, StringBuilder>()
                    var before = ""
                    fun next(i: Int) {
                        if (i == pieces.size) {
                            reader.close()
                            done(rows.values.joinToString("\n") { it.toString().trim() }.ifBlank { null })
                            return
                        }
                        val (row, part) = pieces[i]
                        val text = rows.getOrPut(row) { StringBuilder() }
                        fun add(words: String) {
                            if (words.isNotEmpty()) { if (text.isNotEmpty()) text.append(' '); text.append(words) }
                            text.append(part.mark)
                            before = (before + " " + words + part.mark).takeLast(20)
                            next(i + 1)
                        }
                        if (part.strokes.isEmpty()) return add("")
                        // the size of the writing tells a comma from a letter, and a small letter from a capital
                        val left = part.strokes.minOf { it.bounds.left }
                        val right = part.strokes.maxOf { it.bounds.right }
                        val top = part.strokes.minOf { it.bounds.top }
                        val bottom = part.strokes.maxOf { it.bounds.bottom }
                        val tall = maxOf(bottom - top, HandLines.usual(part.strokes))
                        val ink = Ink.builder()
                        var time = 0L
                        part.strokes.forEach { s ->
                            val one = Ink.Stroke.builder()
                            s.points.forEach { time += 8; one.addPoint(Ink.Point.create(it.x - left, it.y - top, time)) }
                            ink.addStroke(one.build())
                            time += 120
                        }
                        val context = RecognitionContext.builder()
                            .setPreContext(before)
                            .setWritingArea(WritingArea(maxOf(right - left, tall) * 1.2f, tall * 1.3f))
                            .build()
                        reader.recognize(ink.build(), context)
                            .addOnSuccessListener { r ->
                                val best = r.candidates.firstOrNull()?.text.orEmpty()
                                // the mark was already read from its own stroke
                                add(if (part.mark.isEmpty()) best else best.trimEnd('.', ',', '،'))
                            }
                            .addOnFailureListener { reader.close(); done(null) }
                    }
                    next(0)
                }
                .addOnFailureListener { done(null) }
        }.addOnFailureListener { done(null) }
    }

    fun lines(strokes: List<Stroke>): List<List<Stroke>> = HandLines.lines(strokes)
}
