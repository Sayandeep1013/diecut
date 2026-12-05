package app.diecut

import android.app.PendingIntent
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

/** What a design is shown on in the app. Android doesn't give apps the wallpaper itself, only its colours. */
enum class Backdrop(val label: String) { WALLPAPER("Wallpaper"), LIGHT("Light"), DARK("Dark"), CHECKER("Checker") }

/** A gradient in the wallpaper's own colours (no permission needed for those). */
@Composable
fun rememberWallpaperBrush(): Brush {
    val ctx = LocalContext.current
    return remember {
        val wc = runCatching { WallpaperManager.getInstance(ctx).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull()
        val colors = listOfNotNull(wc?.primaryColor, wc?.secondaryColor, wc?.tertiaryColor).map { Color(it.toArgb()) }
        Brush.linearGradient(
            when (colors.size) {
                0 -> listOf(Color(0xFF3F5E96), Color(0xFF9B7FB8), Color(0xFFE9A07A))
                1 -> listOf(colors[0], colors[0].copy(red = colors[0].red * 0.6f, green = colors[0].green * 0.6f, blue = colors[0].blue * 0.6f))
                else -> colors
            },
        )
    }
}

fun Modifier.backdrop(mode: Backdrop, wall: Brush): Modifier = when (mode) {
    Backdrop.WALLPAPER -> background(wall)
    Backdrop.LIGHT -> background(Color(0xFFECE8E1))
    Backdrop.DARK -> background(Color(0xFF141416))
    Backdrop.CHECKER -> drawBehind {
        val s = 12.dp.toPx()
        drawRect(Color(0xFFDDDDDD))
        var y = 0f
        var row = 0
        while (y < size.height) {
            var x = if (row % 2 == 0) 0f else s
            while (x < size.width) {
                drawRect(Color(0xFFBDBDBD), Offset(x, y), Size(s, s))
                x += 2 * s
            }
            y += s
            row++
        }
    }
}

/** [state] drawn as a widget of [cls] would be, with clocks drawn in. */
@Composable
fun DesignPicture(state: WidgetState, w: Float, h: Float, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, state, w, h) {
        value = withContext(Dispatchers.Default) {
            runCatching { Renderer.render(ctx, state, w, h, ctx.resources.displayMetrics.density, preview = true).bitmap }.getOrNull()
        }
    }
    bmp?.let { Image(it.asImageBitmap(), null, modifier) }
}

/**
 * The designs that come with the app, in their sets. With [fixed] it shows
 * only those for one size (a widget being added); otherwise chips choose it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Gallery(fixed: SizeClass?, contentPadding: PaddingValues, onPick: (Template, SizeClass) -> Unit) {
    val ctx = LocalContext.current
    var cls by remember { mutableStateOf(fixed ?: SizeClass.SMALL) }
    val wall = rememberWallpaperBrush()
    val apps by produceState(emptyList<String>()) { value = withContext(Dispatchers.Default) { Apps.suggested(ctx) } }
    val shown = Templates.forClass(cls)
    LazyVerticalGrid(
        columns = GridCells.Fixed(if (cls == SizeClass.WIDE) 1 else 2),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (fixed == null) item(span = { GridItemSpan(maxLineSpan) }) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in SizeClass.entries) {
                    FilterChip(selected = c == cls, onClick = { cls = c }, label = { Text("${c.label} ${c.cols}×${c.rows}") })
                }
            }
        }
        for (set in Templates.sets) {
            val inSet = shown.filter { it.design.set == set }
            if (inSet.isEmpty()) continue
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(set, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
            }
            items(inSet, key = { "${cls.name}/${it.design.id}" }) { t ->
                // Pictures show your apps where a design has an apps piece, as the widget will.
                val state = remember(t, apps) { previewState(t, apps) }
                ElevatedCard(onClick = { onPick(t, cls) }, modifier = Modifier.semantics { contentDescription = "${t.design.name}, ${t.design.set}" }) {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(if (cls == SizeClass.WIDE) 2.2f else 1f)
                            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)).backdrop(Backdrop.WALLPAPER, wall),
                        contentAlignment = Alignment.Center,
                    ) {
                        val k = 0.8f
                        DesignPicture(state, cls.w, cls.h, Modifier.fillMaxWidth(k * min(1f, cls.w / cls.h * (if (cls == SizeClass.WIDE) 1f / 2.2f else 1f))).aspectRatio(cls.w / cls.h))
                    }
                    Column(Modifier.padding(12.dp)) {
                        Text(t.design.name, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

/** A design as the gallery shows it: as it comes, with your first apps in any apps piece. */
private fun previewState(t: Template, apps: List<String>): WidgetState {
    var content = t.content
    for (p in t.design.layouts.values.flatten().filter { it.kind == PieceKind.APPS }) {
        content = content + (p.id to (content[p.id] ?: PieceContent()).copy(apps = apps))
    }
    return WidgetState(t.design, content)
}

/** Ask the launcher to add a widget of [cls] that starts as [t]. False when it can't, and the person adds it from the home screen. */
fun pin(ctx: Context, cls: SizeClass, t: Template?): Boolean {
    val mgr = AppWidgetManager.getInstance(ctx)
    if (!mgr.isRequestPinAppWidgetSupported) return false
    // The launcher fills in the new widget's id; the callback sets it up as the design picked.
    val done = PendingIntent.getBroadcast(
        ctx, 1,
        Intent(ctx, TapReceiver::class.java).setAction(TapReceiver.ACTION_PINNED).putExtra(TapReceiver.EXTRA_TEMPLATE, t?.design?.id),
        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    // Some launchers say yes, then refuse, or throw when asked from the background.
    return try {
        // The add dialog shows the design picked, not the size's showcase.
        val extras = t?.let {
            runCatching {
                Bundle().apply { putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, WidgetDraw.previewViews(ctx, Templates.state(ctx, it), cls)) }
            }.getOrNull()
        }
        mgr.requestPinAppWidget(ComponentName(ctx, WidgetDraw.providers.getValue(cls)), extras, done)
    } catch (e: Exception) {
        false
    }
}

/** How to add a widget where the launcher won't do it for the app. */
@Composable
fun AddByHand(cls: SizeClass, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add it from your home screen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Your launcher adds widgets itself:")
                Text("1. Touch and hold an empty spot on your home screen.")
                Text("2. Tap Widgets.")
                Text("3. Find Diecut and drag “Diecut ${cls.label.lowercase()}” onto the screen.")
                Text("It will ask which design to use. To change it later, open Diecut and tap it under “Home screen”.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                ctx.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text("Go to home screen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
