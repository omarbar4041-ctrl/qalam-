package com.qalam.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** The settings: one page that slides in from the right side of the screen and back out again. */
@Composable
fun SettingsDrawer(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val shown = remember { MutableTransitionState(false) }
    var leaving by remember { mutableStateOf(false) }
    val done by rememberUpdatedState(close)
    LaunchedEffect(Unit) { shown.targetState = true }
    fun leave() { leaving = true; shown.targetState = false }
    if (leaving && shown.isIdle && !shown.currentState) LaunchedEffect(Unit) { done() }
    Dialog(::leave, DialogProperties(usePlatformDefaultWidth = false)) {
        val direction = LocalLayoutDirection.current
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { leave() } }) {
            AnimatedVisibility(
                shown, Modifier.align(AbsoluteAlignment.CenterRight),
                enter = slideInHorizontally(tween(220)) { it }, exit = slideOutHorizontally(tween(180)) { it },
            ) {
                Surface(
                    Modifier.fillMaxHeight().widthIn(max = 340.dp).fillMaxWidth(0.88f)
                        // a tap on the panel itself does not close it
                        .pointerInput(Unit) { detectTapGestures {} },
                    shape = RoundedCornerShape(0.dp), color = BarColor, contentColor = BarContent, shadowElevation = 12.dp,
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        Column(Modifier.safeDrawingPadding().padding(horizontal = 18.dp)) {
                            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(L("الإعدادات"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                                Text("✕", Modifier.clip(CircleShape).clickable { leave() }.padding(10.dp))
                            }
                            HorizontalDivider()
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp), content = content)
                        }
                    }
                }
            }
        }
    }
}

/** The name over each part of the settings. */
@Composable
fun PartTitle(text: String) = Column(Modifier.padding(top = 18.dp, bottom = 4.dp)) {
    Text(text, color = Color(0xFF2E7D74), style = MaterialTheme.typography.titleMedium)
    HorizontalDivider(Modifier.padding(top = 4.dp))
}
