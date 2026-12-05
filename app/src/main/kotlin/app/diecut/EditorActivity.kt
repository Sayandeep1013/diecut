package app.diecut

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.min

/**
 * A widget's editor, with a live preview. It is also the widget's
 * configuration activity: a widget just added picks its design first.
 * Every change is saved and drawn at once.
 */
class EditorActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        // The defaults are a fine widget, so leaving early still keeps it.
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        setContent { DiecutTheme { Configure(id) { finish() } } }
    }
}

@Composable
fun DiecutTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx), content = content)
}

/** A new widget chooses its design from the gallery; one already set up goes straight to the editor. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Configure(id: Int, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var picking by remember { mutableStateOf(!Store.has(ctx, id)) }
    if (!picking) {
        Studio(id, onDone)
        return
    }
    val cls = remember { WidgetDraw.size(ctx, id).let { (w, h) -> Classes.of(w, h) } }
    val scope = rememberCoroutineScope()
    Scaffold(topBar = {
        TopAppBar(title = { Text("Choose a design") }, actions = { TextButton(onClick = { picking = false }) { Text("Skip") } })
    }) { pad ->
        Gallery(
            fixed = cls,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 24.dp),
        ) { t, _ ->
            scope.launch(Dispatchers.Default) {
                Store.put(ctx, id, Templates.state(ctx, t))
                WidgetDraw.draw(ctx, AppWidgetManager.getInstance(ctx), id)
                withContext(Dispatchers.Main) { picking = false }
            }
        }
    }
}

private val turns = listOf(0 to "On tap", 30 to "30 min", 60 to "Hourly", 360 to "6 hours", 1440 to "Daily")

private val formats = listOf("EEE d MMM", "EEE d", "EEEE", "d MMMM", "dd.MM", "MMMM")

private val steps = listOf("Layout", "Card", "Pieces", "Style")

/** The editor: a preview you can move pieces about on, and four steps under it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun Studio(id: Int, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val (w, h) = remember { WidgetDraw.size(ctx, id) }
    val cls = remember { Classes.of(w, h) }
    var state by remember { mutableStateOf(Store.state(ctx, id)) }
    val undo = remember { mutableStateListOf<WidgetState>() }
    val redo = remember { mutableStateListOf<WidgetState>() }
    var selected by remember { mutableStateOf<String?>(state.design.pieces(cls).lastOrNull()?.id) }
    var step by remember { mutableIntStateOf(if (state.design.single(cls) != null) 2 else 0) }
    var backdrop by remember { mutableStateOf(Backdrop.WALLPAPER) }
    var datesVersion by remember { mutableIntStateOf(0) }
    // Every picture this widget has held while editing: the ones it ends without are deleted on the way out.
    val seen = remember { mutableSetOf<String>().apply { addAll(state.allPhotos()) } }
    var saving by remember { mutableStateOf<Job?>(null) }

    fun save(s: WidgetState) {
        seen += s.allPhotos()
        saving?.cancel()
        saving = scope.launch(Dispatchers.Default) {
            delay(150)
            Store.put(ctx, id, s, prune = false)
            WidgetDraw.draw(ctx, AppWidgetManager.getInstance(ctx), id)
        }
    }

    fun update(s: WidgetState, record: Boolean = true) {
        if (record) {
            undo.add(state)
            if (undo.size > 60) undo.removeAt(0)
            redo.clear()
        }
        state = s
        save(s)
    }

    DisposableEffect(Unit) {
        onDispose {
            val final = state
            Store.put(ctx, id, final, prune = false)
            Store.drop(ctx, seen, final.allPhotos())
            WidgetDraw.draw(ctx, AppWidgetManager.getInstance(ctx), id)
        }
    }

    val pieces = state.design.pieces(cls)
    val piece = pieces.firstOrNull { it.id == selected }
    fun setPieces(ps: List<Piece>, record: Boolean = true) = update(state.copy(design = state.design.withPieces(cls, ps)), record)
    fun setPiece(p: Piece) = setPieces(pieces.map { if (it.id == p.id) p else it })

    var photoTarget by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        val target = pieces.firstOrNull { it.id == photoTarget } ?: return@rememberLauncherForActivityResult
        if (uris.isNotEmpty()) scope.launch {
            val names = withContext(Dispatchers.IO) { uris.mapNotNull { Photos.import(ctx, it) } }
            val c = state.of(target)
            update(state.with(target, c.copy(photos = c.photos + names)))
        }
    }
    var choosingApps by remember { mutableStateOf<Piece?>(null) }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Edit widget") }, actions = {
            TextButton(enabled = undo.isNotEmpty(), onClick = {
                redo.add(state)
                update(undo.removeAt(undo.lastIndex), record = false)
            }) { Text("Undo") }
            TextButton(enabled = redo.isNotEmpty(), onClick = {
                undo.add(state)
                update(redo.removeAt(redo.lastIndex), record = false)
            }) { Text("Redo") }
            TextButton(onClick = onDone) { Text("Done") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Stage(
                state = state, cls = cls, w = w, h = h, selected = selected, backdrop = backdrop, version = datesVersion,
                onSelect = { selected = it },
                onStart = { undo.add(state); redo.clear() },
                onMove = { p -> state = state.copy(design = state.design.withPieces(cls, state.design.pieces(cls).map { if (it.id == p.id) p else it })) },
                onEnd = { save(state) },
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (b in Backdrop.entries) FilterChip(selected = backdrop == b, onClick = { backdrop = b }, label = { Text(b.label) })
            }
            TabRow(selectedTabIndex = step) {
                steps.forEachIndexed { i, s -> Tab(selected = step == i, onClick = { step = i }, text = { Text(s) }) }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (step) {
                    0 -> LayoutStep(state, cls) { t, keep ->
                        update(Templates.relayout(state, t, keep))
                        selected = t.design.pieces(cls).lastOrNull()?.id
                    }
                    1 -> {
                        Section("Shape")
                        ShapeRow(state.design.card.shape, state.design.card.palette, w, h, withNone = false) { s ->
                            if (s != null) update(state.copy(design = state.design.copy(card = state.design.card.copy(shape = s))))
                        }
                        Section("Colour")
                        PaletteRow(state.design.card.palette) { update(state.copy(design = state.design.copy(card = state.design.card.copy(palette = it)))) }
                    }
                    2 -> {
                        Section("On the card")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (p in pieces) FilterChip(selected = p.id == selected, onClick = { selected = p.id }, label = { Text(p.kind.label) })
                        }
                        Text("Add a piece", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (k in PieceKind.entries) OutlinedButton(onClick = {
                                val p = newPiece(pieces, k)
                                setPieces(pieces + p)
                                selected = p.id
                            }) { Text("+ ${k.label}") }
                        }
                        if (piece == null) {
                            Text("Tap a piece on the card to change it.", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            PieceContentEditor(
                                piece = piece, content = state.of(piece), single = pieces.size == 1,
                                onPiece = { setPiece(it) },
                                onContent = { c -> update(state.with(piece, c)) },
                                onTyping = { c -> update(state.with(piece, c), record = false) },
                                onPhotos = { photoTarget = piece.id; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                onApps = { choosingApps = piece },
                                onDatesChanged = { datesVersion++ },
                            )
                            PieceFrameEditor(
                                piece = piece, palette = state.design.card.palette,
                                onPiece = { setPiece(it) },
                                onFill = { on -> setPieces(pieces.map { if (it.id == piece.id) it.copy(fill = on) else it.copy(fill = false) }) },
                                onFront = { setPieces(pieces.filter { it.id != piece.id } + piece) },
                                onSwap = { k -> setPiece(piece.copy(kind = k)) },
                                onRemove = {
                                    setPieces(pieces.filter { it.id != piece.id })
                                    selected = pieces.lastOrNull { it.id != piece.id }?.id
                                },
                            )
                        }
                    }
                    else -> StyleStep(piece) { setPiece(it) }
                }
            }
        }
    }

    choosingApps?.let { target ->
        AppPicker(state.of(target).apps, onDismiss = { choosingApps = null }) {
            choosingApps = null
            update(state.with(target, state.of(target).copy(apps = it)))
        }
    }
}

/** A new piece of [kind], in the middle of the card, sized for what it holds. */
private fun newPiece(pieces: List<Piece>, kind: PieceKind): Piece {
    val n = (pieces.mapNotNull { it.id.removePrefix("p").toIntOrNull() }.maxOrNull() ?: 0) + 1
    val (w, h) = when (kind) {
        PieceKind.TEXT -> 0.7f to 0.22f
        PieceKind.DATE -> 0.6f to 0.16f
        PieceKind.CLOCK -> 0.6f to 0.4f
        PieceKind.APPS -> 0.8f to 0.4f
        else -> 0.5f to 0.5f
    }
    return Piece("p$n", kind, x = (1 - w) / 2, y = (1 - h) / 2, w = w, h = h, font = if (kind == PieceKind.TEXT) Font.TYPEWRITER else Font.SANS)
}

/**
 * The widget as it will look, on a backdrop, with each piece outlined: tap
 * one to choose it, drag it to move it, pinch to size it and twist to turn it.
 */
@Composable
private fun Stage(
    state: WidgetState, cls: SizeClass, w: Float, h: Float, selected: String?, backdrop: Backdrop, version: Int,
    onSelect: (String?) -> Unit, onStart: () -> Unit, onMove: (Piece) -> Unit, onEnd: () -> Unit,
) {
    val ctx = LocalContext.current
    val wall = rememberWallpaperBrush()
    val bmp by produceState<Bitmap?>(null, state, w, h, version) {
        value = withContext(Dispatchers.Default) {
            runCatching { Renderer.render(ctx, state, w, h, ctx.resources.displayMetrics.density, preview = true).bitmap }.getOrNull()
        }
    }
    val pieces by rememberUpdatedState(state.design.pieces(cls))
    var guideX by remember { mutableFloatStateOf(Float.NaN) }
    var guideY by remember { mutableFloatStateOf(Float.NaN) }
    val accent = MaterialTheme.colorScheme.primary
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(280.dp).padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(28.dp)).backdrop(backdrop, wall)
            .semantics { contentDescription = "Widget preview" },
        contentAlignment = Alignment.Center,
    ) {
        val k = min(1.5f, min(maxWidth.value * 0.88f / w, maxHeight.value * 0.86f / h))
        Box(
            Modifier.size((w * k).dp, (h * k).dp).pointerInput(cls) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val fx = down.position.x / size.width
                    val fy = down.position.y / size.height
                    val hit = pieces.lastOrNull { !it.fill && fx in it.x..(it.x + it.w) && fy in it.y..(it.y + it.h) }
                        ?: pieces.firstOrNull { it.fill }
                    onSelect(hit?.id)
                    if (hit == null || hit.fill) return@awaitEachGesture
                    // Moved as you move it; it catches on the guide lines only as drawn, so it can be pulled off them.
                    var raw = floatArrayOf(hit.x, hit.y, hit.w, hit.h)
                    var turn = hit.rotation
                    var moved = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        if (ev.changes.none { it.pressed }) break
                        val pan = ev.calculatePan()
                        val zoom = ev.calculateZoom()
                        val rot = ev.calculateRotation()
                        if (pan == Offset.Zero && zoom == 1f && rot == 0f) continue
                        if (!moved) { onStart(); moved = true }
                        raw = Nudge.move(raw[0], raw[1], raw[2], raw[3], pan.x / size.width, pan.y / size.height, zoom, near = 0f)
                        turn += rot
                        val snapped = Nudge.move(raw[0], raw[1], raw[2], raw[3], 0f, 0f, 1f)
                        guideX = snapped[4]
                        guideY = snapped[5]
                        val shownTurn = if (abs(turn) < 3f) 0f else turn
                        onMove(hit.copy(x = snapped[0], y = snapped[1], w = snapped[2], h = snapped[3], rotation = if (hit.turns) shownTurn else hit.rotation))
                        ev.changes.forEach { it.consume() }
                    }
                    guideX = Float.NaN
                    guideY = Float.NaN
                    if (moved) onEnd()
                }
            },
        ) {
            bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
            Canvas(Modifier.fillMaxSize()) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                for (p in pieces) {
                    if (p.fill && p.id != selected) continue
                    val on = p.id == selected
                    val topLeft = if (p.fill) Offset.Zero else Offset(p.x * size.width, p.y * size.height)
                    val box = if (p.fill) size else Size(p.w * size.width, p.h * size.height)
                    val centre = topLeft + Offset(box.width / 2, box.height / 2)
                    rotate(if (p.turns && !p.fill) p.rotation else 0f, centre) {
                        drawRect(Color.Black.copy(alpha = 0.35f), topLeft, box, style = Stroke(3.dp.toPx(), pathEffect = if (on) null else dash))
                        drawRect(if (on) accent else Color.White, topLeft, box, style = Stroke(1.5.dp.toPx(), pathEffect = if (on) null else dash))
                    }
                }
                if (!guideX.isNaN()) drawLine(accent, Offset(guideX * size.width, 0f), Offset(guideX * size.width, size.height), 1.dp.toPx())
                if (!guideY.isNaN()) drawLine(accent, Offset(0f, guideY * size.height), Offset(size.width, guideY * size.height), 1.dp.toPx())
            }
        }
    }
}

/** Start again from a layout for this size, with what your pieces hold moved across. */
@Composable
private fun LayoutStep(state: WidgetState, cls: SizeClass, pick: (Template, Boolean) -> Unit) {
    var keepCard by remember { mutableStateOf(true) }
    Text("Start from a layout for this size, or a blank card. Your photos, apps and words move to the new pieces.", style = MaterialTheme.typography.bodyMedium)
    if (!state.design.fits(cls)) {
        Text("This design was made for another size. Changes you make here are kept for this size.", style = MaterialTheme.typography.bodySmall)
    }
    Toggle("Keep my card's shape and colour", keepCard) { keepCard = it }
    val options = remember(cls) { Templates.forClass(cls) + Templates.blank(state.design.card) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(options, key = { it.design.id }) { t ->
            val shown = remember(t, state, keepCard) { Templates.relayout(state, t, keepCard) }
            Column(
                Modifier.clip(RoundedCornerShape(14.dp)).clickable { pick(t, keepCard) }.padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val th = 84f
                val tw = th * cls.w / cls.h
                Box(Modifier.size(tw.dp, th.dp), contentAlignment = Alignment.Center) {
                    DesignPicture(shown, cls.w, cls.h, Modifier.size(tw.dp, th.dp))
                }
                Spacer(Modifier.height(4.dp))
                Text(t.design.name, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** What a piece holds: its photos, apps, dates or words, and the settings that go with them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PieceContentEditor(
    piece: Piece, content: PieceContent, single: Boolean,
    onPiece: (Piece) -> Unit, onContent: (PieceContent) -> Unit, onTyping: (PieceContent) -> Unit,
    onPhotos: () -> Unit, onApps: () -> Unit, onDatesChanged: () -> Unit,
) {
    val ctx = LocalContext.current
    Section(piece.kind.label)
    when (piece.kind) {
        PieceKind.PHOTO -> {
            OutlinedButton(onClick = onPhotos) { Text(if (content.photos.isEmpty()) "Choose photos" else "Add photos") }
            if (content.photos.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(content.photos, key = { it }) { name ->
                        PhotoThumb(name, current = name == content.currentPhoto()) {
                            onContent(content.copy(photos = content.photos - name, photoIndex = 0))
                        }
                    }
                }
                Text("Tap a picture to remove it.", style = MaterialTheme.typography.bodySmall)
            }
            if (content.photos.size > 1) {
                Text("Next photo", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((minutes, label) in turns) {
                        FilterChip(selected = content.turnMinutes == minutes, onClick = {
                            onContent(content.copy(turnMinutes = minutes, lastTurn = System.currentTimeMillis()))
                        }, label = { Text(label) })
                    }
                }
            }
        }
        PieceKind.CLOCK -> {
            Toggle("Analogue", piece.analogue) { onPiece(piece.copy(analogue = it)) }
            if (!piece.analogue) Toggle("Show the date", piece.showDate) { onPiece(piece.copy(showDate = it)) }
        }
        PieceKind.DATE -> {
            Text("How the date reads", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (f in formats) {
                    FilterChip(selected = piece.format == f, onClick = { onPiece(piece.copy(format = f)) }, label = {
                        Text(android.text.format.DateFormat.format(f, java.util.Date()).toString())
                    })
                }
            }
        }
        PieceKind.TEXT -> {
            OutlinedTextField(
                value = content.text, onValueChange = { onTyping(content.copy(text = it)) },
                modifier = Modifier.fillMaxWidth(), placeholder = { Text("A note, a quote, a name") }, minLines = 2,
            )
        }
        PieceKind.APPS -> {
            if (content.apps.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { for (a in content.apps) AppIcon(ctx, a) }
            }
            OutlinedButton(onClick = onApps) {
                Text(if (content.apps.isEmpty()) "Choose apps (up to 8)" else "Change apps (${content.apps.size} of 8)")
            }
            if (single && piece.fill) {
                Toggle("Grow with the apps", piece.fit) { onPiece(piece.copy(fit = it)) }
                Text(
                    "Like a dock: the card gets longer with each app. Resizing the widget on the home screen turns this off and fills the size you set.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Toggle("Monochrome icons", piece.mono) { onPiece(piece.copy(mono = it)) }
            Toggle("Show names", piece.labels) { onPiece(piece.copy(labels = it)) }
        }
        PieceKind.DATES -> {
            Toggle("Count down to every date", content.allDates) { onContent(content.copy(allDates = it)) }
            Text(
                if (content.allDates) "Shows whichever date comes next. Turn this off to pick the dates (or the one date) this piece follows."
                else "Tick the dates this piece follows.",
                style = MaterialTheme.typography.bodySmall,
            )
            DatesManager(
                selected = if (content.allDates) null else content.dates,
                onToggle = { d -> onContent(content.copy(dates = if (d in content.dates) content.dates - d else content.dates + d)) },
                onChanged = onDatesChanged,
            )
        }
    }
}

/** How a piece sits on the card: filling it or free, its own cut, its kind, its place in the stack. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PieceFrameEditor(
    piece: Piece, palette: String,
    onPiece: (Piece) -> Unit, onFill: (Boolean) -> Unit, onFront: () -> Unit, onSwap: (PieceKind) -> Unit, onRemove: () -> Unit,
) {
    Toggle("Fill the card", piece.fill) { onFill(it) }
    if (!piece.fill) {
        Text("Cut", style = MaterialTheme.typography.labelLarge)
        ShapeRow(piece.cut, palette, piece.w * 100, piece.h * 100, withNone = true) { onPiece(piece.copy(cut = it)) }
        if (piece.turns && piece.rotation != 0f) {
            TextButton(onClick = { onPiece(piece.copy(rotation = 0f)) }) { Text("Straighten") }
        }
    }
    Text("Swap for", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (k in PieceKind.entries) if (k != piece.kind) FilterChip(selected = false, onClick = { onSwap(k) }, label = { Text(k.label) })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onFront) { Text("Bring to front") }
        OutlinedButton(onClick = onRemove) { Text("Remove") }
    }
}

/** The look of a piece's type: font, colour and (for words) alignment. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StyleStep(piece: Piece?, onPiece: (Piece) -> Unit) {
    if (piece == null) {
        Text("Tap a piece on the card to style it.", style = MaterialTheme.typography.bodyMedium)
        return
    }
    val typed = piece.kind == PieceKind.TEXT || piece.kind == PieceKind.DATE || (piece.kind == PieceKind.CLOCK && !piece.analogue)
    if (typed) {
        Section("Font")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (f in Font.entries) FilterChip(selected = piece.font == f, onClick = { onPiece(piece.copy(font = f)) }, label = { Text(f.label) })
        }
    }
    if (piece.kind != PieceKind.PHOTO && piece.kind != PieceKind.APPS) {
        Section("Colour")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (r in Role.entries) FilterChip(selected = piece.color == r, onClick = { onPiece(piece.copy(color = r)) }, label = { Text(r.label) })
        }
    }
    if (piece.kind == PieceKind.TEXT) {
        Section("Align")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (a in Align.entries) FilterChip(selected = piece.align == a, onClick = { onPiece(piece.copy(align = a)) }, label = { Text(a.label) })
        }
    }
    if (!typed && (piece.kind == PieceKind.PHOTO || piece.kind == PieceKind.APPS)) {
        Text("Photos and apps have no type to style. Their shape is under Pieces, Cut.", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun Toggle(label: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { set(!on) }, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = set)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaletteRow(current: String, pick: (String) -> Unit) {
    val ctx = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (p in Palettes.all(ctx)) {
            val on = p.id == current
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Color(p.paper))
                    .border(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { pick(p.id) }
                    .semantics { contentDescription = p.label },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(12.dp).clip(CircleShape).background(Color(p.ink))) }
        }
    }
    Text(Palettes.resolve(ctx, current).label, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun PhotoThumb(name: String, current: Boolean, onRemove: () -> Unit) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, name) {
        value = withContext(Dispatchers.IO) { Renderer.load(File(Store.photoDir(ctx), name), 200) }
    }
    Box(
        Modifier.size(72.dp).clip(RoundedCornerShape(12.dp))
            .border(if (current) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onRemove)
            .semantics { contentDescription = "Remove photo" },
    ) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.size(72.dp), contentScale = ContentScale.Crop) }
    }
}

/** The shapes to cut with, drawn in [palette] at [w] x [h]'s proportions; [withNone] offers no cut at all. */
@Composable
private fun ShapeRow(current: Shape?, palette: String, w: Float, h: Float, withNone: Boolean, pick: (Shape?) -> Unit) {
    val ctx = LocalContext.current
    val th = 56f
    val tw = th * (w / h).coerceIn(0.75f, 2.2f)
    val thumbs by produceState<Map<Shape, Bitmap>>(emptyMap(), palette, tw) {
        value = withContext(Dispatchers.Default) {
            Shape.entries.associateWith { Renderer.thumb(ctx, it, palette, tw, th, ctx.resources.displayMetrics.density) }
        }
    }
    val options: List<Shape?> = (if (withNone) listOf<Shape?>(null) else emptyList()) + Shape.entries
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options, key = { it?.name ?: "none" }) { s ->
            val on = s == current
            Column(
                Modifier.clip(RoundedCornerShape(14.dp))
                    .background(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .clickable { pick(s) }
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(tw.dp, th.dp), contentAlignment = Alignment.Center) {
                    if (s == null) {
                        Box(Modifier.size(tw.dp * 0.8f, th.dp * 0.8f).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp)))
                    } else {
                        thumbs[s]?.let { Image(it.asImageBitmap(), null, Modifier.size(tw.dp, th.dp)) }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(s?.label ?: "None", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun AppPicker(initial: List<String>, onDismiss: () -> Unit, onDone: (List<String>) -> Unit) {
    val ctx = LocalContext.current
    val all by produceState(emptyList<AppEntry>()) { value = withContext(Dispatchers.Default) { Apps.launchable(ctx) } }
    var chosen by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onDone(chosen) }) { Text("Done") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Apps (${chosen.size} of 8)") },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Search") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    // The ones chosen first, in their order, then the rest.
                    val shown = all.sortedBy { initial.indexOf(it.component).let { i -> if (i < 0) Int.MAX_VALUE else i } }
                        .filter { it.label.contains(query, ignoreCase = true) }
                    items(shown, key = { it.component }) { app ->
                        val on = app.component in chosen
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                chosen = when {
                                    on -> chosen - app.component
                                    chosen.size < 8 -> chosen + app.component
                                    else -> chosen
                                }
                            }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppIcon(ctx, app.component)
                            Spacer(Modifier.width(12.dp))
                            Text(app.label, Modifier.weight(1f))
                            Checkbox(checked = on, onCheckedChange = null)
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun AppIcon(ctx: Context, component: String) {
    val bmp = remember(component) { Apps.icon(ctx, component)?.toBitmap(96, 96)?.asImageBitmap() }
    if (bmp != null) Image(bmp, null, Modifier.size(36.dp)) else Spacer(Modifier.size(36.dp))
}
