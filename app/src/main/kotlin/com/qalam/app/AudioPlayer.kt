package com.qalam.app

import android.media.MediaPlayer
import android.media.PlaybackParams
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.delay

private val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

private fun clock(ms: Int): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

/** Plays the sound files that belong to the notebook, over the page, and can be tucked away. */
@Composable
fun BoxScope.AudioPlayer(files: List<File>) {
    if (files.isEmpty()) return
    var open by remember { mutableStateOf(true) }
    var which by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var length by remember { mutableIntStateOf(0) }
    var position by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1f) }
    val player = remember(which) { MediaPlayer() }

    DisposableEffect(which) {
        ready = false; failed = false; playing = false; position = 0
        runCatching {
            player.setDataSource(files[which].path)
            player.setOnPreparedListener { length = it.duration; ready = true }
            player.setOnCompletionListener { playing = false; position = length }
            player.setOnErrorListener { _, _, _ -> failed = true; playing = false; true }
            player.prepareAsync()
        }.onFailure { failed = true }
        onDispose { runCatching { player.release() } }
    }
    LaunchedEffect(playing, which) {
        while (playing) {
            if (!dragging) position = runCatching { player.currentPosition }.getOrDefault(position)
            delay(250)
        }
    }
    fun applySpeed(value: Float) {
        speed = value
        if (!ready) return
        val wasPlaying = player.isPlaying
        runCatching { player.playbackParams = PlaybackParams().setSpeed(value) }
        // setting the speed can start a paused player
        if (!wasPlaying) runCatching { player.pause() }
    }
    fun toggle() {
        if (!ready) return
        if (playing) { player.pause(); playing = false }
        else {
            if (position >= length - 200) { player.seekTo(0); position = 0 }
            player.start(); applySpeed(speed); playing = true
        }
    }
    fun jump(by: Int) {
        if (!ready) return
        position = (position + by).coerceIn(0, length)
        player.seekTo(position)
    }

    if (!open) {
        FilledTonalButton({ open = true }, Modifier.align(Alignment.BottomStart).padding(12.dp)) { Text(if (playing) "🎧 ▶" else L("🎧 صوت")) }
        return
    }
    Surface(
        Modifier.align(Alignment.BottomCenter).padding(12.dp).widthIn(max = 520.dp).fillMaxWidth(),
        shape = RoundedCornerShape(26.dp), color = BarColor, contentColor = BarContent, shadowElevation = 14.dp,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (failed) L("تعذر تشغيل الصوت") else "${clock(position)} / ${clock(length)}", Modifier.weight(1f))
                if (files.size > 1) TextButton({ which = (which + 1) % files.size }) { Text(L("ملف ${which + 1} من ${files.size}", "File ${which + 1} of ${files.size}"), color = BarContent) }
                TextButton({ open = false }) { Text(L("إخفاء"), color = BarContent) }
            }
            Slider(
                position.toFloat(), { position = it.toInt(); dragging = true },
                valueRange = 0f..length.coerceAtLeast(1).toFloat(),
                onValueChangeFinished = { dragging = false; if (ready) player.seekTo(position) },
                enabled = ready,
            )
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                TextButton({ jump(-10_000) }, enabled = ready) { Text("⏪ 10", color = BarContent) }
                FilledIconButton({ toggle() }, enabled = ready) { Text(if (playing) "⏸" else "▶") }
                TextButton({ jump(10_000) }, enabled = ready) { Text("10 ⏩", color = BarContent) }
                TextButton({ applySpeed(speeds[(speeds.indexOf(speed) + 1) % speeds.size]) }) { Text("${speed}x", color = BarContent) }
            }
        }
    }
}
