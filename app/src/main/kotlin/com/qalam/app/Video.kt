package com.qalam.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import com.qalam.app.core.*
import java.io.File
import java.io.OutputStream

/** Plays a page's writing back stroke by stroke and saves it as an MP4 (no sound). */
object Video {
    fun export(library: Library, notebook: String, info: PageInfo, out: OutputStream, seconds: Int = 14, fps: Int = 15) {
        val w = 720
        val strokes = Journal(library.journalFile(notebook, info.id)).load().strokes().sortedBy { it.id }
        val frame = frameOf(info, strokes)
        val h = (w * frame.height() / frame.width()).toInt().coerceIn(2, 4000) and 1.inv()
        val total = strokes.sumOf { if (it.isBox) 3 else it.points.size }.coerceAtLeast(1)
        val renderer = Renderer().apply { images = Pdf.images(library, notebook); view = frame }
        val background = Pdf.background(library, notebook, info, w)

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 2_500_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val file = File.createTempFile("video", ".mp4")
        val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        val buffer = MediaCodec.BufferInfo()

        fun drain(end: Boolean) {
            while (true) {
                val i = codec.dequeueOutputBuffer(buffer, if (end) 10_000 else 0)
                when {
                    i == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!end) return
                    i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { track = muxer.addTrack(codec.outputFormat); muxer.start() }
                    i >= 0 -> {
                        val data = codec.getOutputBuffer(i)!!
                        if (buffer.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) buffer.size = 0
                        if (buffer.size > 0 && track >= 0) muxer.writeSampleData(track, data, buffer)
                        codec.releaseOutputBuffer(i, false)
                        if (buffer.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }
        }

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val pixels = IntArray(w * h)
            val frames = seconds * fps
            // hold the finished page for the last second
            val drawing = (frames - fps).coerceAtLeast(1)
            for (f in 0 until frames) {
                var left = (total.toLong() * minOf(f, drawing) / drawing).toInt()
                val shown = ArrayList<Stroke>()
                for (s in strokes) {
                    val cost = if (s.isBox) 3 else s.points.size
                    if (left >= cost) { shown.add(s); left -= cost }
                    else { if (!s.isBox && left > 0) shown.add(s.copy(points = s.points.take(left))); break }
                }
                bitmap.eraseColor(Color.WHITE)
                canvas.save()
                canvas.scale(w / frame.width(), h / frame.height())
                canvas.translate(-frame.left, -frame.top)
                renderer.page(canvas, info, background, shown)
                canvas.restore()
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

                var index: Int
                while (true) {
                    index = codec.dequeueInputBuffer(10_000)
                    if (index >= 0) break
                    drain(false)
                }
                fill(codec.getInputImage(index)!!, pixels, w, h)
                codec.queueInputBuffer(index, 0, w * h * 3 / 2, f * 1_000_000L / fps, 0)
                drain(false)
            }
            var last: Int
            while (true) {
                last = codec.dequeueInputBuffer(10_000)
                if (last >= 0) break
                drain(false)
            }
            codec.queueInputBuffer(last, 0, 0, frames * 1_000_000L / fps, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            drain(true)
            muxer.stop()
            file.inputStream().use { it.copyTo(out) }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            runCatching { muxer.release() }
            file.delete()
            background?.recycle()
        }
    }

    private fun fill(image: android.media.Image, argb: IntArray, w: Int, h: Int) {
        val (y, u, v) = image.planes.toList()
        for (row in 0 until h) for (col in 0 until w) {
            val c = argb[row * w + col]
            val r = c shr 16 and 255
            val g = c shr 8 and 255
            val b = c and 255
            y.buffer.put(row * y.rowStride + col * y.pixelStride, (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).toByte())
        }
        for (row in 0 until h / 2) for (col in 0 until w / 2) {
            val c = argb[row * 2 * w + col * 2]
            val r = c shr 16 and 255
            val g = c shr 8 and 255
            val b = c and 255
            u.buffer.put(row * u.rowStride + col * u.pixelStride, (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).toByte())
            v.buffer.put(row * v.rowStride + col * v.pixelStride, (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).toByte())
        }
    }
}
