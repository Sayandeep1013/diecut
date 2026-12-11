package app.diecut

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.Role as SemanticRole

/** A card's picture and its shadow, ready to draw. */
private class CardArt(val face: ImageBitmap, val shadow: ImageBitmap)

private fun artKey(c: Card, palette: String) = "${c.photo}|${c.shape}|$palette"

/**
 * The collage at its real proportions over the wallpaper's colours. Touch a
 * card to lift it to the top; drag it, or use two fingers to turn and
 * resize it. An empty collage asks for photos.
 */
@Composable
internal fun CollageCanvas(
    state: Widget,
    w: Float,
    h: Float,
    selected: Int,
    onSelect: (Int) -> Unit,
    onCards: (List<Card>) -> Unit,
    onAdd: () -> Unit,
) {
    val ctx = LocalContext.current
    val wall = rememberWallpaperBrush()
    val shape = RoundedCornerShape(16.dp)
    val boxH = min(300f, LocalConfiguration.current.screenHeightDp * 0.42f).coerceAtLeast(170f)
    val density = LocalDensity.current.density

    // The cards as they move; saved when the fingers lift.
    var live by remember { mutableStateOf(state.cards) }
    LaunchedEffect(state.cards) { live = state.cards }
    val select by rememberUpdatedState(onSelect)
    val commit by rememberUpdatedState(onCards)
    val add by rememberUpdatedState(onAdd)
    val current by rememberUpdatedState(live)

    // Each card drawn once (upright, at a good size) and then only moved, turned and scaled.
    val art = remember { mutableStateMapOf<String, CardArt>() }
    val keys = live.map { artKey(it, state.palette) }.toSet()
    LaunchedEffect(keys) {
        for (c in live) {
            val key = artKey(c, state.palette)
            if (art.containsKey(key)) continue
            val made = withContext(Dispatchers.Default) {
                runCatching {
                    val ch = h * 0.9f
                    val cw = ch * CollageLayout.aspect(c.shape)
                    val face = Renderer.picture(ctx, Collage.cardWidget(c, state.palette, false, 0), cw, ch, 2f)
                    CardArt(face.asImageBitmap(), Collage.shadow(face, 6f).asImageBitmap())
                }.getOrNull()
            }
            if (made != null) art[key] = made
        }
    }

    val hint = when {
        live.isEmpty() -> stringResource(R.string.common_tap_to_add_photos)
        selected in live.indices -> stringResource(R.string.collage_hint_drag)
        else -> stringResource(R.string.common_touch_photo_to_move)
    }

    BoxWithConstraints(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp).fillMaxWidth().height(boxH.dp)
            .clip(shape).background(wall).border(1.dp, Ui.line, shape),
        contentAlignment = Alignment.Center,
    ) {
        val k = min(maxWidth.value * 0.94f / w, (boxH - 46f) / h)
        val px = k * density // canvas pixels per widget dp
        Box(
            Modifier.offset(y = (-10).dp).size((w * k).dp, (h * k).dp)
                // The widget's edges, faintly, so it's clear where the cards will be cut off.
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(4.dp))
                .semantics { contentDescription = "${describe(ctx, state)}. $hint" }
                .pointerInput(w, h, px) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val start = current
                        if (start.isEmpty()) {
                            add()
                            return@awaitEachGesture
                        }
                        val hit = CollageLayout.hit(start, down.position.x / px, down.position.y / px, w, h)
                        if (hit < 0) {
                            select(-1)
                            return@awaitEachGesture
                        }
                        // The touched card comes to the top.
                        val cards = start.toMutableList()
                        cards.add(cards.removeAt(hit))
                        val top = cards.lastIndex
                        live = cards.toList()
                        select(top)
                        down.consume()
                        do {
                            val event = awaitPointerEvent()
                            val pan = event.calculatePan()
                            val zoom = event.calculateZoom()
                            val turn = event.calculateRotation()
                            if (pan != Offset.Zero || zoom != 1f || turn != 0f) {
                                val c = cards[top]
                                cards[top] = c.copy(
                                    x = (c.x + pan.x / (w * px)).coerceIn(0f, 1f),
                                    y = (c.y + pan.y / (h * px)).coerceIn(0f, 1f),
                                    size = (c.size * zoom).coerceIn(Collage.SMALLEST, Collage.BIGGEST),
                                    angle = c.angle + turn,
                                )
                                live = cards.toList()
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                        commit(CollageLayout.keepIn(cards.toList(), w, h))
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                for ((i, c) in live.withIndex()) {
                    val (cwDp, chDp) = CollageLayout.dims(c, w, h)
                    val dw = cwDp * px
                    val dh = chDp * px
                    translate(c.x * w * px, c.y * h * px) {
                        rotate(c.angle, pivot = Offset.Zero) {
                            val a = art[artKey(c, state.palette)]
                            if (a == null) {
                                drawRect(Color.White.copy(alpha = 0.5f), topLeft = Offset(-dw / 2, -dh / 2), size = Size(dw, dh))
                            } else {
                                val s = dw / a.face.width
                                val sw = a.shadow.width * s
                                val sh = a.shadow.height * s
                                drawImage(
                                    a.shadow,
                                    dstOffset = IntOffset((-sw / 2).roundToInt(), (-sh / 2 + 1.5f * px).roundToInt()),
                                    dstSize = IntSize(sw.roundToInt(), sh.roundToInt()),
                                    colorFilter = ColorFilter.tint(Color.Black.copy(alpha = 0.35f), BlendMode.SrcIn),
                                )
                                drawImage(
                                    a.face,
                                    dstOffset = IntOffset((-dw / 2).roundToInt(), (-dh / 2).roundToInt()),
                                    dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
                                    filterQuality = FilterQuality.Medium,
                                )
                            }
                            if (i == selected) {
                                val m = 3.dp.toPx()
                                drawRect(
                                    Color.White, topLeft = Offset(-dw / 2 - m, -dh / 2 - m), size = Size(dw + 2 * m, dh + 2 * m),
                                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))),
                                )
                            }
                        }
                    }
                }
                if (live.isEmpty()) {
                    drawRoundRect(
                        Color.White.copy(alpha = 0.55f), topLeft = Offset(size.width * 0.3f, size.height * 0.14f),
                        size = Size(size.width * 0.4f, size.height * 0.72f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()),
                        style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
                    )
                }
            }
        }
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)
                .clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.72f))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(hint, fontSize = 12.sp, color = Ui.fg, maxLines = 1)
        }
    }
}

/**
 * The collage's photos in a row (tap one to pick it), adding more, taking
 * them from the photo widgets already placed, and, for the picked one, its
 * look and removing it. Shuffle scatters them all afresh.
 */
@Composable
internal fun CollageParts(
    state: Widget,
    selected: Int,
    importing: Boolean,
    hasWidgets: Boolean,
    onSelect: (Int) -> Unit,
    onState: (Widget) -> Unit,
    onAddPhotos: () -> Unit,
    onFromWidgets: () -> Unit,
    onShuffle: () -> Unit,
) {
    val n = state.cards.size
    SectionTitle(stringResource(R.string.common_photos), note = stringResource(R.string.common_n_of_m, n, Collage.MAX_CARDS))
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(state.cards, key = { i, c -> "$i:${c.photo}" }) { i, c ->
            CardThumb(c.photo, picked = i == selected) { onSelect(if (i == selected) -1 else i) }
        }
        if (importing) {
            item(key = "adding") { Tile(stringResource(R.string.common_adding)) {} }
        } else if (n < Collage.MAX_CARDS) {
            item(key = "add") { Tile(if (n == 0) stringResource(R.string.common_add_photos) else stringResource(R.string.common_add)) { onAddPhotos() } }
            if (hasWidgets) item(key = "widgets") { Tile(stringResource(R.string.collage_from_widgets)) { onFromWidgets() } }
        }
    }
    Spacer(Modifier.height(14.dp))
    val card = state.cards.getOrNull(selected)
    if (card != null) {
        SectionTitle(stringResource(R.string.collage_this_photo))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Segmented(Collage.SHAPES, card.shape, { it.label }, Modifier.weight(1f), fill = true) { s ->
                onState(state.withCards(state.cards.mapIndexed { i, c -> if (i == selected) c.copy(shape = s) else c }))
            }
            OutlineButton(stringResource(R.string.common_remove), onClick = {
                onSelect(-1)
                onState(state.withCards(state.cards.filterIndexed { i, _ -> i != selected }))
            })
        }
        Spacer(Modifier.height(14.dp))
    }
    if (n >= 2) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            OutlineButton(stringResource(R.string.collage_shuffle), onClick = onShuffle, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun CardThumb(name: String, picked: Boolean, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val px = with(LocalDensity.current) { 64.dp.roundToPx() }
    val pic by produceState<ImageBitmap?>(null, name) {
        value = withContext(Dispatchers.IO) { loadThumb(ctx, name, px)?.asImageBitmap() }
    }
    Box(
        Modifier.size(70.dp).selectionRing(picked, radius = 10.dp)
            .clickable(role = SemanticRole.Button, onClickLabel = if (picked) stringResource(R.string.collage_let_go) else stringResource(R.string.collage_pick_photo), onClick = onClick)
            .semantics { contentDescription = if (picked) ctx.getString(R.string.collage_photo_picked) else ctx.getString(R.string.common_photo) },
    ) {
        pic?.let { Image(it, null, Modifier.fillMaxSize().padding(3.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun Tile(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(13.dp)
    Box(
        Modifier.padding(3.dp).width(if (label.length > 5) 108.dp else 64.dp).height(64.dp)
            .clip(shape).background(Ui.card).border(1.dp, Ui.line2, shape)
            .clickable(role = SemanticRole.Button, onClick = onClick).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 12.sp, color = Ui.dim, fontWeight = FontWeight.Medium, maxLines = 2)
    }
}

/** The photo widgets on the home screen that have a photo, newest last. */
internal fun photoWidgets(ctx: Context): List<Widget> = runCatching {
    WidgetDraw.allIds(ctx).mapNotNull { id ->
        Store.saved(ctx, id)?.let { Photos.present(ctx, it) }?.takeIf { it.kind == Kind.PHOTO && it.photos.isNotEmpty() }
    }
}.getOrDefault(emptyList())

/**
 * The photo widgets already on the home screen, to gather into the collage:
 * each one's photo becomes a card in its look. The widgets themselves stay
 * until the person removes them; the sheet says how.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FromWidgetsSheet(room: Int, onPick: (List<Widget>) -> Unit, onPhotos: () -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val sources = remember { photoWidgets(ctx) }
    var picked by remember { mutableStateOf(emptySet<Int>()) }
    DiecutSheet(onDismiss) { close ->
        SheetTitle(
            stringResource(R.string.collage_from_photo_widgets),
            sub = stringResource(R.string.collage_from_widgets_sub),
        )
        Spacer(Modifier.height(12.dp))
        if (sources.isEmpty()) {
            Text(stringResource(R.string.collage_no_photo_widgets), fontSize = 14.sp, color = Ui.faint)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                sources.forEachIndexed { i, w ->
                    val on = i in picked
                    val full = !on && picked.size >= room
                    Box(
                        Modifier.size(92.dp).selectionRing(on, radius = 12.dp)
                            .clickable(enabled = !full, role = SemanticRole.Checkbox, onClickLabel = if (on) stringResource(R.string.collage_leave_out) else stringResource(R.string.collage_add_to_collage)) {
                                picked = if (on) picked - i else picked + i
                            }
                            .padding(10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        WidgetPicture(w, 150f, 150f, 72f / 150f, description = if (on) stringResource(R.string.collage_picked_description, describe(ctx, w)) else describe(ctx, w))
                    }
                }
            }
            if (picked.size >= room) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.collage_holds, Collage.MAX_CARDS), fontSize = 13.sp, color = Ui.faint)
            }
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton(
            if (picked.isEmpty()) stringResource(R.string.collage_pick_some) else stringResource(R.string.collage_add_n, picked.size),
            onClick = {
                onPick(picked.sorted().map { sources[it] })
                close()
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = picked.isNotEmpty(),
        )
        Spacer(Modifier.height(8.dp))
        OutlineButton(stringResource(R.string.collage_choose_instead), onClick = {
            close()
            onPhotos()
        }, modifier = Modifier.fillMaxWidth())
    }
}
