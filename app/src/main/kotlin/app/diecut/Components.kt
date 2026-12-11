package app.diecut

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import androidx.compose.ui.semantics.Role as SemanticRole

// ---------- Buttons ----------

/** The one white button on a screen: what the screen is for. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.heightIn(min = 48.dp).clip(shape)
            .background(if (enabled) Ui.fg else Ui.fg.copy(alpha = 0.35f))
            .clickable(enabled = enabled, role = SemanticRole.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Ui.onFg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A quiet button: near-black with a thin border. */
@Composable
fun OutlineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.heightIn(min = 48.dp).clip(shape).background(Ui.card).border(1.dp, Ui.line, shape)
            .clickable(enabled = enabled, role = SemanticRole.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, color = if (enabled) Ui.fg else Ui.faint, fontWeight = FontWeight.Medium, fontSize = 14.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A plain text button, for dialogs and small links. */
@Composable
fun TextLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Ui.fg) {
    Box(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
            .clickable(role = SemanticRole.Button, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = color, fontWeight = FontWeight.Medium, fontSize = 14.sp)
    }
}

/** A back arrow in a small bordered square, with a full-size touch target. */
@Composable
fun BackButton(onClick: () -> Unit) {
    val back = stringResource(R.string.common_back)
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = SemanticRole.Button, onClick = onClick)
            .semantics { contentDescription = back },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Ui.card).border(1.dp, Ui.line, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(16.dp)) {
                val s = size.width
                val w = 1.6.dp.toPx()
                drawLine(Ui.fg, Offset(s * 0.85f, s / 2), Offset(s * 0.15f, s / 2), w, StrokeCap.Round)
                drawLine(Ui.fg, Offset(s * 0.15f, s / 2), Offset(s * 0.45f, s * 0.2f), w, StrokeCap.Round)
                drawLine(Ui.fg, Offset(s * 0.15f, s / 2), Offset(s * 0.45f, s * 0.8f), w, StrokeCap.Round)
            }
        }
    }
}

/** A gear in the same small bordered square as [BackButton], with a full-size touch target. */
@Composable
fun SettingsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.common_settings)
    Box(
        modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = SemanticRole.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Ui.card).border(1.dp, Ui.line, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(18.dp)) {
                val c = size.width / 2
                val outer = size.width * 0.47f
                val root = size.width * 0.35f
                val teeth = 8
                val step = 2 * PI / teeth
                val gear = Path()
                fun at(r: Float, a: Double) = Offset(c + r * cos(a).toFloat(), c + r * sin(a).toFloat())
                for (k in 0 until teeth) {
                    val mid = k * step - PI / 2
                    val pts = listOf(
                        at(root, mid - step * 0.36), at(outer, mid - step * 0.2),
                        at(outer, mid + step * 0.2), at(root, mid + step * 0.36),
                    ) + (1..3).map { at(root, mid + step * (0.36 + 0.28 * it / 4)) }
                    pts.forEachIndexed { i, p -> if (k == 0 && i == 0) gear.moveTo(p.x, p.y) else gear.lineTo(p.x, p.y) }
                }
                gear.close()
                val line = Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round)
                drawPath(gear, Ui.fg, style = line)
                drawCircle(Ui.fg, size.width * 0.14f, Offset(c, c), style = line)
            }
        }
    }
}

/** A screen's top bar: back, the title, and nothing else. A line under it. */
@Composable
fun TopBar(title: String, onBack: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Spacer(Modifier.width(4.dp))
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, letterSpacing = (-0.3).sp, color = Ui.fg)
        }
        Hairline()
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Ui.line))
}

// ---------- Text ----------

/** A row's title ("Look", "Colour"), with an optional quiet note on the right. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, note: String? = null) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Ui.fg)
        if (note != null) Text(note, fontSize = 12.sp, color = Ui.faint)
    }
}

// ---------- Choices ----------

/**
 * A segmented control: a muted track with the chosen segment raised.
 * With [fill] the segments share the whole width.
 */
@Composable
fun <T> Segmented(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier.clip(RoundedCornerShape(9.dp)).background(Ui.muted).border(1.dp, Ui.line, RoundedCornerShape(9.dp))
            .padding(2.dp).selectableGroup(),
    ) {
        for (o in options) {
            val on = o == selected
            val back by animateColorAsState(if (on) Ui.raised else Color.Transparent, label = "segment")
            Box(
                (if (fill) Modifier.weight(1f) else Modifier)
                    .heightIn(min = 40.dp).clip(RoundedCornerShape(7.dp)).background(back)
                    .selectable(selected = on, role = SemanticRole.RadioButton, onClick = { onSelect(o) })
                    .padding(horizontal = if (fill) 4.dp else 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(o), fontSize = 13.sp, color = if (on) Ui.fg else Ui.dim, textAlign = TextAlign.Center,
                    fontWeight = if (on) FontWeight.Medium else FontWeight.Normal, maxLines = 1,
                )
            }
        }
    }
}

/** A small switch, drawn to match the rest (white when on). Only the picture: the row around it toggles. */
@Composable
fun SmallSwitch(checked: Boolean) {
    val x by animateDpAsState(if (checked) 20.dp else 2.dp, label = "thumb")
    val track by animateColorAsState(if (checked) Ui.fg else Ui.off, label = "track")
    val thumb by animateColorAsState(if (checked) Ui.onFg else Ui.fg, label = "knob")
    Box(Modifier.size(40.dp, 22.dp).clip(CircleShape).background(track)) {
        Box(Modifier.offset(x = x, y = 2.dp).size(18.dp).clip(CircleShape).background(thumb))
    }
}

/** A label and a switch; the whole row is the touch target. */
@Composable
fun SwitchRow(label: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp)
            .toggleable(value = checked, role = SemanticRole.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), fontSize = 14.sp, color = Ui.fg)
        SmallSwitch(checked)
    }
}

/** One option in a sheet: its name on the left, its control on the right, a line under it. */
@Composable
fun OptionRow(label: String, last: Boolean = false, control: @Composable () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f).padding(end = 12.dp), fontSize = 14.sp, color = Ui.fg)
            control()
        }
        if (!last) Hairline()
    }
}

/** An option whose control is too wide to sit beside its name: name above, control below. */
@Composable
fun OptionStack(label: String, last: Boolean = false, control: @Composable () -> Unit) {
    Column {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Text(label, fontSize = 14.sp, color = Ui.fg)
            Spacer(Modifier.height(10.dp))
            control()
        }
        if (!last) Hairline()
    }
}

/**
 * The white selection ring: a 1dp white edge with a faint halo, fading in.
 * Unselected, a thin zinc border.
 */
private fun Modifier.ring(edge: Color, halo: Color, radius: Dp): Modifier {
    val shape = RoundedCornerShape(radius)
    val outer = RoundedCornerShape(radius + 3.dp)
    return this
        .border(3.dp, halo, outer)
        .padding(3.dp)
        .clip(shape)
        .background(Ui.card)
        .border(1.dp, edge, shape)
}

@Composable
fun Modifier.selectionRing(selected: Boolean, radius: Dp = 12.dp): Modifier {
    val edge by animateColorAsState(if (selected) Ui.fg else Ui.line, label = "ring")
    val halo by animateColorAsState(if (selected) Ui.fg.copy(alpha = 0.12f) else Color.Transparent, label = "halo")
    return ring(edge, halo, radius)
}

// ---------- Sheets ----------

/**
 * A bottom sheet in the app's style: near-black, a small handle, sliding in
 * and out. [content] gets a `close` that slides it away before [onDismiss].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiecutSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        scope.launch { state.hide() }.invokeOnCompletion { onDismiss() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        containerColor = Ui.card,
        contentColor = Ui.fg,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.6f),
        dragHandle = {
            Box(Modifier.padding(top = 10.dp, bottom = 12.dp).size(36.dp, 4.dp).clip(RoundedCornerShape(4.dp)).background(Ui.line2))
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            content(close)
        }
    }
}

/** A sheet's heading. */
@Composable
fun SheetTitle(text: String, sub: String? = null) {
    Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, letterSpacing = (-0.3).sp, color = Ui.fg)
    if (sub != null) {
        Spacer(Modifier.height(2.dp))
        Text(sub, fontSize = 13.sp, color = Ui.dim)
    }
    Spacer(Modifier.height(6.dp))
}

// ---------- Widgets as pictures ----------

/** A gradient in the wallpaper's own colours (no permission needed for those). The editor's backdrop. */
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

/**
 * [w] drawn by the real renderer, as a widget of [wDp] x [hDp] dp shown
 * [scale] times its size. Drawn off the main thread; the last picture stays
 * up until the next is ready, so changes look instant. [version] redraws it
 * when something it shows changed elsewhere (the dates).
 */
@Composable
fun rememberWidgetPicture(w: Widget?, wDp: Float, hDp: Float, scale: Float, version: Int = 0): ImageBitmap? {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    // A clock is drawn again on every new minute, so it never shows a stopped time.
    val minute = if (w?.kind == Kind.CLOCK) rememberMinute() else 0
    val pic by produceState<ImageBitmap?>(null, w, wDp, hDp, scale, version, minute) {
        if (w == null || wDp <= 0f || hDp <= 0f) return@produceState
        // Sharp at the size shown, but never a huge bitmap.
        val u = min(density * scale, 1400f / max(wDp, hDp))
        val bmp = withContext(Dispatchers.Default) { runCatching { Renderer.picture(ctx, w, wDp, hDp, u) }.getOrNull() }
        if (bmp != null) value = bmp.asImageBitmap()
    }
    return pic
}

/** Counts the minutes as the clock turns over, for pictures of clocks. */
@Composable
private fun rememberMinute(): Int {
    val minute by produceState(0) {
        while (true) {
            val now = System.currentTimeMillis()
            delay(60_000L - now % 60_000L + 50L)
            value++
        }
    }
    return minute
}

/** A widget's picture at [scale] times its dp size, with a description for TalkBack. */
@Composable
fun WidgetPicture(w: Widget?, wDp: Float, hDp: Float, scale: Float, modifier: Modifier = Modifier, version: Int = 0, description: String? = null) {
    val pic = rememberWidgetPicture(w, wDp, hDp, scale, version)
    val ctx = LocalContext.current
    // No description given: say what it is. An empty one: decorative (the tile around it speaks).
    val said = when {
        description == null -> w?.let { describe(ctx, it) }
        description.isEmpty() -> null
        else -> description
    }
    Box(modifier.size((wDp * scale).dp, (hDp * scale).dp)) {
        if (pic != null) {
            Image(pic, said, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
        }
    }
}

/** "A photo, stamp, paper": what a widget is, for TalkBack. */
fun describe(ctx: Context, w: Widget): String =
    if (w.kind == Kind.COLLAGE) ctx.resources.getQuantityString(R.plurals.common_describe_collage, w.cards.size, w.cards.size, Palettes.resolve(ctx, w.palette).label.lowercase())
    else "${w.kind.label}, ${w.shape.label.lowercase()}, ${Palettes.resolve(ctx, w.palette).label.lowercase()}"

/** The kind's one-word name: "Photo", "Clock". */
val Kind.noun: String
    get() = when (this) {
        Kind.PHOTO -> "Photo"
        Kind.CLOCK -> "Clock"
        Kind.COUNTDOWN -> "Countdown"
        Kind.NOTE -> "Note"
        Kind.APPS -> "Apps"
        Kind.COLLAGE -> "Collage"
    }

/** A widget's state kept across rotation and process death, as its own JSON. */
val WidgetSaver: Saver<Widget, String> = Saver(save = { it.toJson() }, restore = { Widget.fromJson(it) })
val MaybeWidgetSaver: Saver<Widget?, String> = Saver(save = { it?.toJson() }, restore = { Widget.fromJson(it) })

/** A photo from app storage, small, for a strip of thumbnails. */
fun loadThumb(ctx: Context, name: String, px: Int): Bitmap? = try {
    val f = File(Store.photoDir(ctx), name)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.path, bounds)
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
    BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
} catch (e: Exception) {
    null
}

// ---------- Finished designs, as tiles ----------

/** [starters] two to a row, each the real widget it makes, over the wallpaper's colours. */
@Composable
fun StarterGrid(starters: List<Starter>, modifier: Modifier = Modifier, onPick: (Starter) -> Unit) {
    val ctx = LocalContext.current
    // The dock shows the person's own apps: read once, off the main thread.
    val apps by produceState(emptyList<String>()) {
        value = withContext(Dispatchers.Default) { runCatching { Apps.suggested(ctx) }.getOrDefault(emptyList()) }
    }
    val wall = rememberWallpaperBrush()
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (row in starters.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (s in row) StarterTile(s, s.showcase(apps), wall, Modifier.weight(1f), onPick)
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StarterTile(s: Starter, w: Widget, wall: Brush, modifier: Modifier, onPick: (Starter) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val size = s.size
    val k = min(124f / size.w, 88f / size.h)
    Column(
        modifier.clip(shape).background(Ui.card).border(1.dp, Ui.line, shape)
            .clickable(role = SemanticRole.Button, onClickLabel = stringResource(R.string.common_make_one)) { onPick(s) }
            .semantics { contentDescription = "${s.title}. ${s.blurb}" },
    ) {
        Box(Modifier.fillMaxWidth().height(112.dp).background(wall), contentAlignment = Alignment.Center) {
            WidgetPicture(w, size.w, size.h, k, description = "")
        }
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 11.dp)) {
            Text(s.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ui.fg, letterSpacing = (-0.1).sp, maxLines = 1)
            Text(s.blurb, fontSize = 12.5.sp, color = Ui.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
