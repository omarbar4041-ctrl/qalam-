package com.qalam.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.qalam.app.core.Library
import com.qalam.app.core.PageInfo
import java.io.File

private val irlen = listOf(0xFFA9F2A0, 0xFFFFFF8F, 0xFFFFDD75, 0xFFE0AEAE, 0xFFFBD5B5, 0xFFD9D9D9, 0xFFDCE6F2, 0xFFC095DD, 0xFF99B8FA, 0xFFA6F7E2)
private val general = listOf(0xFF5E8564, 0xFF405A43, 0xFF1B1B1B, 0xFFFAFAFA, 0xFFFFFFFF, 0xFF7600BF, 0xFF0D33BF, 0xFFFFCF20, 0xFFFF8F26, 0xFFFF5252)

/** Copies a chosen picture into the notebook, small enough to draw quickly. */
private fun import(context: android.content.Context, library: Library, notebook: String, uri: Uri): String {
    val source = ImageDecoder.createSource(context.contentResolver, uri)
    val image = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > 2000) decoder.setTargetSampleSize((longest + 1999) / 2000)
    }
    val name = "bg-" + System.currentTimeMillis().toString(36) + ".png"
    File(library.dir(notebook), name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return name
}

/**
 * What lies behind the writing: a ready-made background, a picture from the device, or a colour.
 * [change] is given what to do to a page, and whether to do it to every page.
 */
@Composable
fun BackgroundDialog(
    library: Library, notebook: String, info: PageInfo,
    change: ((PageInfo) -> PageInfo, Boolean) -> Unit, close: () -> Unit,
) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var everyPage by remember { mutableStateOf(false) }
    var added by remember { mutableIntStateOf(0) }
    fun use(bg: String) = change({ it.copy(bg = bg, fill = 0, fillType = 0, tint = 0) }, everyPage)
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching { import(context, library, notebook, uri) }
            .onSuccess { added++; use("img:$it") }
            .onFailure { android.widget.Toast.makeText(context, L("تعذر فتح الصورة"), android.widget.Toast.LENGTH_SHORT).show() }
    }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(16.dp).widthIn(max = 640.dp).fillMaxHeight(0.88f), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(L("خلفية الصفحة"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(close) { Text(L("✕ إغلاق")) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    listOf(L("جاهزة"), L("من الجهاز"), L("ألوان")).forEachIndexed { i, name ->
                        FilterChip(tab == i, { tab = i }, { Text(name) })
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(L("طبّق على كل صفحات الدفتر"), Modifier.weight(1f))
                    Switch(everyPage, { on ->
                        everyPage = on
                        // switched on after choosing: the other pages take what this one has now
                        if (on) change({ it.copy(bg = info.bg, fill = info.fill, fillType = info.fillType, grid = info.grid, tint = info.tint) }, true)
                    })
                }
                when (tab) {
                    0 -> Designs(info.bg, { use(it) }, Modifier.weight(1f))
                    1 -> {
                        Button({ choose.launch("image/*") }, Modifier.fillMaxWidth().padding(vertical = 8.dp)) { Text(L("اختر صورة من جهازك")) }
                        val mine = remember(added) {
                            (library.dir(notebook).listFiles() ?: emptyArray()).filter { it.name.startsWith("bg-") }.sortedByDescending { it.name }
                        }
                        LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(mine, key = { it.name }) { file ->
                                val small = remember(file.name) {
                                    BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
                                }
                                Box(Modifier.aspectRatio(1.6f).clip(RoundedCornerShape(12.dp))
                                    .border(if (info.bg == "img:${file.name}") 3.dp else 1.dp, if (info.bg == "img:${file.name}") Accent else Color.Gray.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                    .clickable { use("img:${file.name}") }) {
                                    if (small != null) Image(small, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                }
                            }
                        }
                    }
                    else -> Colours(info, { change(it, everyPage) }, { change({ p -> p.copy(bg = info.bg, fill = info.fill, fillType = info.fillType, grid = info.grid, tint = info.tint) }, true) }, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Designs(current: String, pick: (String) -> Unit, modifier: Modifier) =
    LazyVerticalGrid(GridCells.Adaptive(150.dp), modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            OutlinedButton({ pick("") }, Modifier.fillMaxWidth()) { Text(L("بدون خلفية")) }
        }
        Backdrops.all.groupBy { it.group }.forEach { (group, list) ->
            item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle(L(group)) }
            items(list, key = { it.id }) { design ->
                val image = remember(design.id) { Backdrops.preview(design).asImageBitmap() }
                Column(Modifier.clickable { pick(design.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        image, L(design.name),
                        Modifier.fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(12.dp))
                            .border(if (current == design.id) 3.dp else 1.dp, if (current == design.id) Accent else Color.Gray.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop,
                    )
                    Text(L(design.name), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Colours(info: PageInfo, change: ((PageInfo) -> PageInfo) -> Unit, all: () -> Unit, modifier: Modifier) =
    Column(modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        @Composable
        fun swatches(list: List<Long>) = FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = 5) {
            list.forEach { value ->
                val c = Color(value)
                val on = info.fill == c.toArgb()
                Box(
                    Modifier.size(54.dp, 38.dp).clip(RoundedCornerShape(6.dp)).background(c)
                        .border(if (on) 3.dp else 1.dp, if (on) Accent else Color.Gray.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                        .clickable { change { it.copy(fill = c.toArgb(), tint = 0) } },
                )
            }
        }
        SectionTitle(L("ألوان فلتر Irlen (مريحة للعين في القراءة)"))
        swatches(irlen)
        SectionTitle(L("الألوان العامة"))
        swatches(general)
        SectionTitle(L("النوع"))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val dark = Color(0xFF4D4D4D)
            val pale = Color(0xFFEDEDED)
            listOf(
                Brush.linearGradient(listOf(dark, dark)),
                Brush.verticalGradient(listOf(pale, dark)),
                Brush.horizontalGradient(listOf(pale, dark)),
                Brush.linearGradient(listOf(pale, dark)),
                Brush.radialGradient(listOf(dark, pale)),
            ).forEachIndexed { i, brush ->
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                        .border(if (info.fillType == i) 3.dp else 0.dp, if (info.fillType == i) Accent else Color.Transparent, RoundedCornerShape(10.dp))
                        .padding(6.dp).clip(RoundedCornerShape(6.dp)).background(brush)
                        .clickable {
                            // a shade needs a colour to shade: blue, until another is chosen
                            change { it.copy(fillType = i, fill = if (it.fill == 0 && i > 0) 0xFF99B8FA.toInt() else it.fill, tint = 0) }
                        },
                )
            }
        }
        SectionTitle(L("الشبكة"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!info.grid, { change { it.copy(grid = false) } }, { Text(L("بدون")) })
            FilterChip(info.grid, { change { it.copy(grid = true) } }, { Text(L("▦ مربعات")) })
        }
        OutlinedButton({ change { it.copy(fill = 0, fillType = 0) } }, Modifier.fillMaxWidth()) { Text(L("استعادة اللون الأصلي")) }
        Button(all, Modifier.fillMaxWidth()) { Text(L("تطبيق على كافة الصفحات")) }
    }
