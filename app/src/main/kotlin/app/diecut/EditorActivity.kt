package app.diecut

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random
import androidx.compose.ui.semantics.Role as SemanticRole

/**
 * Make it yours: one widget's editor, with a live preview drawn by the real
 * renderer. Three ways in:
 *
 * - A new widget, from a finished design on Home ([WidgetDraw.EXTRA_STARTER]):
 *   its button asks the launcher to add it, then says whether it was added.
 * - A placed widget ([AppWidgetManager.EXTRA_APPWIDGET_ID]), from Home, a tap
 *   on the widget ([WidgetDraw.EXTRA_START]) or the launcher's own Edit: Save
 *   keeps the changes, going back offers to discard them.
 * - The launcher's set-up of a widget added from its own picker
 *   ([AppWidgetManager.ACTION_APPWIDGET_CONFIGURE], nothing saved yet): which
 *   design (of that picker entry's kind), then the editor.
 */
class EditorActivity : ComponentActivity() {
    /** Goes up each time the screen comes back, so dates changed elsewhere are drawn. */
    private var resumes by mutableIntStateOf(0)

    /** The widget the launcher last added for the app: how a new one learns it was added. */
    private var pinned by mutableIntStateOf(0)
    private var unwatch: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        edgeToEdgeDark()
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val placed = id != AppWidgetManager.INVALID_APPWIDGET_ID
        val configuring = intent.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
        val starter = Starter.named(intent.getStringExtra(WidgetDraw.EXTRA_STARTER))
        val startName = intent.getStringExtra(WidgetDraw.EXTRA_START)
        val start = Start.entries.firstOrNull { it.name == startName } ?: Start.NONE
        if (!placed && starter == null) {
            finish()
            return
        }
        // A widget the launcher is setting up is kept whatever happens here.
        if (placed) setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        val setUp = placed && configuring && Store.saved(this, id) == null
        val cls = starter?.size ?: SizeClass.SMALL
        val size: Pair<Float, Float> = if (placed) WidgetDraw.size(this, id) else cls.w to cls.h

        setContent {
            DiecutTheme {
                when {
                    setUp -> SetUp(
                        kind = WidgetDraw.kindOf(this, id), size = size, resumes = resumes,
                        onDone = { w, fromDraft -> save(id, w, clearDraft = fromDraft) },
                        onExit = { leave(emptySet()) },
                    )
                    placed -> {
                        val initial = remember { Store.widget(this, id) }
                        MakeItYours(
                            initial = initial, size = size, start = start, fresh = false, isNew = false,
                            primary = stringResource(R.string.common_save), resumes = resumes,
                            onPrimary = { w -> save(id, w, clearDraft = false); true },
                            onExit = { leave(emptySet()) },
                            onGoHome = {},
                        )
                    }
                    else -> MakeItYours(
                        initial = remember { (starter ?: Starter.PHOTO_STAMP).template }, size = size, start = start, fresh = true, isNew = true,
                        primary = stringResource(R.string.editor_add_to_home), resumes = resumes,
                        onPrimary = { w -> addToHome(w, cls) },
                        onExit = { leave(emptySet()) },
                        pinned = pinned,
                        onMakeAnother = { leave(emptySet()) },
                        onGoHome = { w ->
                            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            leave(w.photos.toSet())
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumes++
        // The launcher's "added" may have come while its dialog was up.
        pinned = Store.pinned(this)
        unwatch = Store.watchPinned(this) { runOnUiThread { pinned = Store.pinned(this) } }
    }

    override fun onPause() {
        unwatch?.invoke()
        unwatch = null
        super.onPause()
    }

    /**
     * Ask the launcher to add [w] at [cls]. The draft keeps it (and its
     * photos) until the launcher says which widget it became, and this screen
     * stays to say whether it was added. False: the launcher can't, and the
     * person is shown how to add it by hand.
     */
    private fun addToHome(w: Widget, cls: SizeClass): Boolean {
        Store.setDraft(this, w)
        return runCatching { WidgetDraw.pin(this, w, cls) }.getOrDefault(false)
    }

    private fun save(id: Int, w: Widget, clearDraft: Boolean) {
        Store.put(this, id, w)
        if (clearDraft) Store.setDraft(this, null)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        val app = applicationContext
        // Store.put has already deleted the pictures nothing uses any more.
        Thread { runCatching { WidgetDraw.draw(app, AppWidgetManager.getInstance(app), id) } }.start()
        finish()
    }

    /** Done here: photos only this editor was showing (and not kept in [keep]) can go. */
    private fun leave(keep: Set<String>) {
        val app = applicationContext
        Thread { runCatching { Store.pruneUnused(app, keep) } }.start()
        finish()
    }
}

private enum class Sheet { NONE, MORE, APPS, NOTE, DATES, WIDGETS }

private const val MAX_NOTE = 120
private const val MAX_CAPTION = 40
private const val PREVIEW_H = 290f

/**
 * The launcher's set-up for a widget added from its own picker: which design
 * of its [kind] (every design for 1.1's size widgets), then make it yours.
 */
@Composable
private fun SetUp(kind: Kind?, size: Pair<Float, Float>, resumes: Int, onDone: (Widget, Boolean) -> Unit, onExit: () -> Unit) {
    val ctx = LocalContext.current
    var chosen by rememberSaveable(stateSaver = MaybeWidgetSaver) { mutableStateOf<Widget?>(null) }
    var fromDraft by rememberSaveable { mutableStateOf(false) }
    val c = chosen
    if (c != null) {
        key(c.kind, fromDraft) {
            MakeItYours(
                initial = c, size = size, start = Start.NONE, fresh = !fromDraft, isNew = false,
                primary = stringResource(R.string.common_done), resumes = resumes,
                onPrimary = { w -> onDone(w, fromDraft); true },
                onExit = { chosen = null },
                onGoHome = {},
            )
        }
        return
    }
    // One made in the app that the launcher couldn't add: offer it first.
    val draft = remember { runCatching { Store.draft(ctx) }.getOrNull()?.takeIf { kind == null || it.kind == kind } }
    BackHandler(onBack = onExit)
    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
        TopBar(stringResource(R.string.editor_new_widget), onBack = onExit)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (draft != null) {
                SectionTitle(stringResource(R.string.editor_draft_title), Modifier.padding(top = 14.dp))
                DraftTile(draft) {
                    chosen = draft
                    fromDraft = true
                }
            }
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 18.dp)) {
                Text(
                    stringResource(R.string.editor_pick_design),
                    fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.9).sp, color = Ui.fg,
                    modifier = Modifier.padding(top = 14.dp),
                )
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.editor_pick_design_sub), fontSize = 14.sp, lineHeight = 21.sp, color = Ui.dim)
            }
            StarterGrid(if (kind == null) Starter.entries else Starter.of(kind)) { s ->
                chosen = s.template
                fromDraft = false
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun DraftTile(draft: Widget, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val s = draft.kind.size
    val k = min(124f / s.w, 60f / s.h)
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(shape).background(Ui.card).border(1.dp, Ui.line, shape)
            .clickable(role = SemanticRole.Button, onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(132.dp, 68.dp).clip(RoundedCornerShape(10.dp)).background(Ui.muted), contentAlignment = Alignment.Center) {
            WidgetPicture(draft, s.w, s.h, k, description = "")
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(draft.kind.title, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = Ui.fg)
            Text(stringResource(R.string.editor_use_it_here), fontSize = 12.5.sp, color = Ui.faint)
        }
    }
}

/**
 * The editor. [initial] is where it starts (and what "changed" is measured
 * against); [fresh] means a new widget, which opens straight into the one
 * thing it needs. [onPrimary] returns false when it couldn't be done (the
 * launcher won't add widgets), and the add-by-hand help shows.
 *
 * A new widget ([isNew]) waits after asking the launcher: [pinned] turning
 * non-zero means it was added ("It's on your home screen"); coming back from
 * the launcher's dialog without that means it wasn't, and the design stays.
 */
@Composable
private fun MakeItYours(
    initial: Widget,
    size: Pair<Float, Float>,
    start: Start,
    fresh: Boolean,
    isNew: Boolean,
    primary: String,
    resumes: Int,
    onPrimary: (Widget) -> Boolean,
    onExit: () -> Unit,
    onGoHome: (Widget) -> Unit,
    pinned: Int = 0,
    onMakeAnother: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val (w, h) = size
    var state by rememberSaveable(stateSaver = WidgetSaver) { mutableStateOf(initial) }
    var sheet by rememberSaveable { mutableStateOf(Sheet.NONE) }
    var started by rememberSaveable { mutableStateOf(false) }
    var askDiscard by remember { mutableStateOf(false) }
    var byHand by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    val changed = state != initial
    // Adding to the home screen: asked at which resume, and what came of it.
    var askedAt by rememberSaveable { mutableIntStateOf(-1) }
    var outcome by rememberSaveable { mutableStateOf(Outcome.NONE) }
    // A collage: the card picked on the canvas (-1: none), and whether there are photo widgets to gather from.
    var picked by rememberSaveable { mutableIntStateOf(-1) }
    val hasPhotoWidgets = remember { state.kind == Kind.COLLAGE && photoWidgets(ctx).isNotEmpty() }

    val pickContract = remember { ActivityResultContracts.PickMultipleVisualMedia(Widget.MAX_PHOTOS) }
    val pick = rememberLauncherForActivityResult(pickContract) { uris ->
        val collage = state.kind == Kind.COLLAGE
        val room = max(0, if (collage) Collage.MAX_CARDS - state.cards.size else Widget.MAX_PHOTOS - state.photos.size)
        val chosen = uris.take(room)
        if (chosen.isNotEmpty()) {
            importing = true
            scope.launch {
                val names = withContext(Dispatchers.IO) { chosen.mapNotNull { runCatching { Photos.import(ctx, it) }.getOrNull() } }
                importing = false
                if (names.isNotEmpty()) {
                    state = if (collage) {
                        state.withCards(state.cards + CollageLayout.keepIn(CollageLayout.place(state.cards, names, Random.nextInt()), w, h))
                    } else {
                        state.copy(photos = state.photos + names)
                    }
                }
            }
        }
    }

    fun pickPhotos() {
        if (state.kind == Kind.COLLAGE && state.cards.size >= Collage.MAX_CARDS) return
        if (state.photos.size >= Widget.MAX_PHOTOS) return
        runCatching { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }

    fun back() {
        if (changed && outcome != Outcome.ADDED) askDiscard = true else onExit()
    }

    fun add() {
        outcome = Outcome.NONE
        if (onPrimary(state)) {
            if (isNew) askedAt = resumes
        } else {
            byHand = true
        }
    }

    // The launcher said it added it: say so. Back from its dialog without that: it wasn't (some launchers are slow to say).
    LaunchedEffect(pinned, resumes, askedAt) {
        if (!isNew || askedAt < 0) return@LaunchedEffect
        if (pinned != 0) {
            outcome = Outcome.ADDED
            askedAt = -1
        } else if (resumes > askedAt && outcome == Outcome.NONE) {
            delay(2500)
            outcome = Outcome.NOT_ADDED
        }
    }

    // With no dates yet there is nothing to choose: the dates book is where to start.
    fun openDates() {
        if (runCatching { DayBook.all(ctx) }.getOrDefault(emptyList()).isEmpty()) ctx.startActivity(Intent(ctx, DatesActivity::class.java))
        else sheet = Sheet.DATES
    }

    fun tapPreview() {
        when (state.kind) {
            Kind.PHOTO -> pickPhotos()
            Kind.NOTE -> sheet = Sheet.NOTE
            Kind.APPS -> sheet = Sheet.APPS
            Kind.COUNTDOWN -> openDates()
            Kind.CLOCK -> sheet = Sheet.MORE
            Kind.COLLAGE -> pickPhotos()
        }
    }

    // Every prompt leads to its action: open straight into what this widget needs.
    LaunchedEffect(Unit) {
        if (!started) {
            when (start) {
                Start.PHOTOS -> if (state.kind == Kind.PHOTO || state.kind == Kind.COLLAGE) pickPhotos()
                Start.APPS -> sheet = Sheet.APPS
                Start.NOTE -> sheet = Sheet.NOTE
                Start.DATES -> openDates()
                Start.NONE -> if (fresh) {
                    if (state.kind == Kind.PHOTO && state.photos.isEmpty()) pickPhotos()
                    // A new collage: gather the photo widgets already placed, or choose photos.
                    if (state.kind == Kind.COLLAGE && state.cards.isEmpty()) {
                        if (hasPhotoWidgets) sheet = Sheet.WIDGETS else pickPhotos()
                    }
                    if (state.kind == Kind.APPS && state.apps.isEmpty()) sheet = Sheet.APPS
                    if (state.kind == Kind.NOTE && state.note.isBlank()) sheet = Sheet.NOTE
                    if (state.kind == Kind.COUNTDOWN && runCatching { DayBook.all(ctx) }.getOrDefault(emptyList()).isEmpty()) openDates()
                }
            }
            started = true
        }
    }

    BackHandler { back() }

    if (outcome == Outcome.ADDED) {
        Added(state, w, h, resumes, onGoHome = { onGoHome(state) }, onMakeAnother = onMakeAnother)
        return
    }

    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
        TopBar(state.kind.title, onBack = { back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (state.kind == Kind.COLLAGE) {
                CollageCanvas(
                    state, w, h, picked,
                    onSelect = { picked = it },
                    onCards = { state = state.withCards(it) },
                    onAdd = { pickPhotos() },
                )
                Spacer(Modifier.height(16.dp))
                CollageParts(
                    state = state, selected = picked, importing = importing, hasWidgets = hasPhotoWidgets,
                    onSelect = { picked = it },
                    onState = { state = it },
                    onAddPhotos = { pickPhotos() },
                    onFromWidgets = { sheet = Sheet.WIDGETS },
                    onShuffle = {
                        picked = -1
                        state = state.withCards(CollageLayout.scatter(state.cards, w, h, Random.nextInt()))
                    },
                )
            } else {
                Preview(state, w, h, resumes, stringResource(hint(state, importing))) { tapPreview() }
                Spacer(Modifier.height(16.dp))
                WhatsOnIt(
                    state = state, resumes = resumes, importing = importing,
                    onState = { state = it },
                    onAddPhotos = { pickPhotos() },
                    onSheet = { sheet = it },
                )
            }
            if (state.kind.looks.size > 1) LookRow(state, w, h, resumes) { state = state.copy(shape = it) }
            ColourRow(state.palette) { state = state.copy(palette = it) }
            Spacer(Modifier.height(8.dp))
        }
        Hairline()
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasMore(state)) OutlineButton(stringResource(R.string.common_more), onClick = { sheet = Sheet.MORE })
            PrimaryButton(primary, onClick = { add() }, modifier = Modifier.weight(1f), enabled = !importing)
        }
    }

    when (sheet) {
        Sheet.NONE -> {}
        Sheet.MORE -> MoreSheet(state, onState = { state = it }, onDismiss = { sheet = Sheet.NONE })
        Sheet.APPS -> AppsSheet(state.apps, onApps = { state = state.copy(apps = it) }, onDismiss = { sheet = Sheet.NONE })
        Sheet.NOTE -> NoteSheet(state.note, onNote = { state = state.copy(note = it) }, onDismiss = { sheet = Sheet.NONE })
        Sheet.DATES -> DatesSheet(state, resumes, onState = { state = it }, onDismiss = { sheet = Sheet.NONE })
        Sheet.WIDGETS -> FromWidgetsSheet(
            room = Collage.MAX_CARDS - state.cards.size,
            onPick = { ws ->
                val photos = ws.mapNotNull { it.currentPhoto() }
                val placed = CollageLayout.place(state.cards, photos, Random.nextInt()).mapIndexed { i, c ->
                    c.copy(shape = ws.getOrNull(i)?.shape?.takeIf { it in Collage.SHAPES } ?: Shape.STAMP)
                }
                state = state.withCards(state.cards + CollageLayout.keepIn(placed, w, h))
            },
            onPhotos = { pickPhotos() },
            onDismiss = { sheet = Sheet.NONE },
        )
    }

    if (askDiscard) {
        AlertDialog(
            onDismissRequest = { askDiscard = false },
            title = { Text(stringResource(R.string.editor_discard_title)) },
            text = { Text(if (isNew) stringResource(R.string.editor_discard_new) else stringResource(R.string.editor_discard_placed), color = Ui.dim) },
            confirmButton = {
                TextLink(stringResource(R.string.editor_discard), onClick = {
                    askDiscard = false
                    onExit()
                })
            },
            dismissButton = { TextLink(stringResource(R.string.editor_keep_editing), onClick = { askDiscard = false }, color = Ui.dim) },
            containerColor = Ui.muted,
        )
    }
    if (byHand) AddByHand(state.kind, onDismiss = { byHand = false }, onGoHome = { onGoHome(state) })
    if (outcome == Outcome.NOT_ADDED) {
        NotAdded(
            onTryAgain = { add() },
            onByHand = {
                outcome = Outcome.NONE
                askedAt = -1
                byHand = true
            },
            // Closed without choosing: not asked again on every return to the screen.
            // The sheet also reports closing after Try again; by then a new ask is waiting, so leave it.
            onDismiss = {
                if (outcome == Outcome.NOT_ADDED) {
                    outcome = Outcome.NONE
                    askedAt = -1
                }
            },
        )
    }
}

/** What came of asking the launcher to add a new widget. */
private enum class Outcome { NONE, ADDED, NOT_ADDED }

/** Added: the widget as it now is on the home screen, and where to go next. */
@Composable
private fun Added(state: Widget, w: Float, h: Float, version: Int, onGoHome: () -> Unit, onMakeAnother: () -> Unit) {
    val wall = rememberWallpaperBrush()
    val ctx = LocalContext.current
    BackHandler(onBack = onMakeAnother)
    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding().padding(16.dp)) {
        Box(
            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp)).background(wall).border(1.dp, Ui.line, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val k = min(1.6f, min(maxWidth.value * 0.8f / w, maxHeight.value * 0.7f / h))
                WidgetPicture(state, w, h, k, version = version, description = describe(ctx, state))
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.editor_added_title), fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp, color = Ui.fg)
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.editor_added_body) +
                if (state.kind == Kind.COLLAGE) " " + stringResource(R.string.editor_added_collage) else "",
            fontSize = 14.sp, lineHeight = 20.sp, color = Ui.dim,
        )
        Spacer(Modifier.height(20.dp))
        PrimaryButton(stringResource(R.string.editor_go_home), onClick = onGoHome, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlineButton(stringResource(R.string.editor_make_another), onClick = onMakeAnother, modifier = Modifier.fillMaxWidth())
    }
}

/** The launcher didn't add it (cancelled, or it quietly refused): the design stays here. */
@Composable
private fun NotAdded(onTryAgain: () -> Unit, onByHand: () -> Unit, onDismiss: () -> Unit) {
    DiecutSheet(onDismiss) { close ->
        SheetTitle(stringResource(R.string.editor_not_added_title), sub = stringResource(R.string.editor_not_added_sub))
        Spacer(Modifier.height(10.dp))
        PrimaryButton(stringResource(R.string.editor_try_again), onClick = {
            close()
            onTryAgain()
        }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlineButton(stringResource(R.string.editor_place_myself), onClick = {
            close()
            onByHand()
        }, modifier = Modifier.fillMaxWidth())
    }
}

/** What tapping the preview does, said under it. */
@StringRes
private fun hint(w: Widget, importing: Boolean): Int = when {
    importing -> R.string.editor_hint_adding
    else -> when (w.kind) {
        Kind.PHOTO -> if (w.photos.isEmpty()) R.string.editor_hint_add_photo else R.string.editor_hint_add_more
        Kind.NOTE -> if (w.note.isBlank()) R.string.editor_hint_write_note else R.string.editor_hint_edit_words
        Kind.APPS -> if (w.apps.isEmpty()) R.string.editor_hint_choose_apps else R.string.editor_hint_icons
        Kind.COUNTDOWN -> R.string.editor_hint_days
        Kind.CLOCK -> R.string.editor_hint_clock
        Kind.COLLAGE -> if (w.cards.isEmpty()) R.string.common_tap_to_add_photos else R.string.common_touch_photo_to_move
    }
}

/** Whether the More sheet has anything in it right now (docs/DESIGN.md, the More table). */
private fun hasMore(w: Widget): Boolean = when (w.kind) {
    Kind.PHOTO -> w.shape == Shape.POLAROID
    Kind.CLOCK, Kind.NOTE, Kind.APPS -> true
    Kind.COUNTDOWN, Kind.COLLAGE -> false
}

/** The widget at its real size and proportions over the wallpaper's colours. Tapping it does what its prompt says. */
@Composable
private fun Preview(state: Widget, w: Float, h: Float, version: Int, hint: String, onTap: () -> Unit) {
    val wall = rememberWallpaperBrush()
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(16.dp)
    // At most about two fifths of the screen, so in landscape the looks and colours stay in view.
    val boxH = min(PREVIEW_H, LocalConfiguration.current.screenHeightDp * 0.42f).coerceAtLeast(150f)
    BoxWithConstraints(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp).fillMaxWidth().height(boxH.dp)
            .clip(shape).background(wall).border(1.dp, Ui.line, shape),
        contentAlignment = Alignment.Center,
    ) {
        val k = min(1.6f, min(maxWidth.value * 0.86f / w, (boxH - 70f) / h))
        WidgetPicture(
            state, w, h, k, version = version, description = "${describe(ctx, state)}. $hint",
            modifier = Modifier.offset(y = (-12).dp).clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                onClickLabel = hint, role = SemanticRole.Button, onClick = onTap,
            ),
        )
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

/** What the widget holds, by kind: photos, apps, words or dates. A clock needs nothing. */
@Composable
private fun WhatsOnIt(
    state: Widget,
    resumes: Int,
    importing: Boolean,
    onState: (Widget) -> Unit,
    onAddPhotos: () -> Unit,
    onSheet: (Sheet) -> Unit,
) {
    val ctx = LocalContext.current
    when (state.kind) {
        Kind.PHOTO -> {
            val n = state.photos.size
            SectionTitle(stringResource(R.string.common_photos), note = if (n > 0) stringResource(R.string.common_n_of_m, n, Widget.MAX_PHOTOS) else null)
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(state.photos, key = { _, name -> name }) { i, name ->
                    PhotoThumb(
                        name = name, first = i == 0, shown = name == state.currentPhoto(),
                        onFirst = { onState(state.copy(photos = listOf(name) + (state.photos - name), photoIndex = 0)) },
                        onRemove = {
                            val current = state.currentPhoto()
                            val left = state.photos - name
                            onState(state.copy(photos = left, photoIndex = left.indexOf(current).coerceAtLeast(0)))
                        },
                    )
                }
                if (importing) item(key = "adding") { AddTile(stringResource(R.string.common_adding), onClick = {}) }
                else if (n < Widget.MAX_PHOTOS) item(key = "add") { AddTile(if (n == 0) stringResource(R.string.common_add_a_photo) else stringResource(R.string.common_add), onClick = onAddPhotos) }
            }
            Spacer(Modifier.height(18.dp))
            // With a few photos, how they take turns is the next thing to choose.
            if (n >= 2) {
                SectionTitle(stringResource(R.string.editor_change_photo), note = changeNote(ctx, state.change))
                Segmented(
                    Change.entries, state.change, { it.label },
                    Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()),
                ) { onState(state.copy(change = it, lastTurn = System.currentTimeMillis())) }
                Spacer(Modifier.height(18.dp))
            }
        }
        Kind.APPS -> {
            val n = state.apps.size
            SectionTitle(stringResource(R.string.editor_apps), note = stringResource(R.string.common_n_of_m, n, Widget.MAX_APPS))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (n == 0) {
                    OutlineButton(stringResource(R.string.common_add_apps), onClick = { onSheet(Sheet.APPS) }, modifier = Modifier.fillMaxWidth())
                } else {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (a in state.apps) AppIcon(a, 32.dp)
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlineButton(stringResource(R.string.common_edit), onClick = { onSheet(Sheet.APPS) })
                }
            }
            Spacer(Modifier.height(18.dp))
        }
        Kind.NOTE -> {
            SectionTitle(stringResource(R.string.editor_words))
            val shape = RoundedCornerShape(12.dp)
            Box(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(Ui.card).border(1.dp, Ui.line, shape)
                    .clickable(role = SemanticRole.Button, onClickLabel = stringResource(R.string.editor_edit_words)) { onSheet(Sheet.NOTE) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (state.note.isBlank()) Text(stringResource(R.string.common_write_note), fontSize = 14.sp, color = Ui.faint)
                else Text(state.note, fontSize = 14.sp, color = Ui.fg, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(18.dp))
        }
        Kind.COUNTDOWN -> {
            val all = remember(resumes) { DayBook.all(ctx) }
            val count = if (state.allDates) all.size else state.dates.count { id -> all.any { it.id == id } }
            val what = when {
                all.isEmpty() -> stringResource(R.string.editor_no_dates_yet)
                state.allDates -> stringResource(R.string.editor_every_date_count, count)
                count == 0 -> stringResource(R.string.editor_no_dates_chosen)
                else -> pluralStringResource(R.plurals.common_dates, count, count)
            }
            val shape = RoundedCornerShape(12.dp)
            Row(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(shape).background(Ui.card).border(1.dp, Ui.line, shape)
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.editor_counting_down_to_what, what), Modifier.weight(1f), fontSize = 14.sp, color = Ui.fg)
                // With no dates there is nothing to choose: go straight to the dates book.
                OutlineButton(if (all.isEmpty()) stringResource(R.string.common_add_dates) else stringResource(R.string.editor_change), onClick = {
                    if (all.isEmpty()) ctx.startActivity(Intent(ctx, DatesActivity::class.java)) else onSheet(Sheet.DATES)
                })
            }
            Spacer(Modifier.height(18.dp))
        }
        Kind.CLOCK, Kind.COLLAGE -> {}
    }
}

/** What a way of changing photos means on the home screen. */
private fun changeNote(ctx: Context, c: Change): String = when (c) {
    Change.TAP -> ctx.getString(R.string.editor_change_tap)
    Change.SWIPE -> ctx.getString(R.string.editor_change_swipe)
    Change.HOUR -> ctx.getString(R.string.editor_change_hour)
    Change.DAY -> ctx.getString(R.string.editor_change_day)
    else -> ctx.getString(R.string.editor_change_slideshow, c.label)
}

/** One chosen photo: tap for "Show first" or "Remove". The one showing now has the ring. */
@Composable
private fun PhotoThumb(name: String, first: Boolean, shown: Boolean, onFirst: () -> Unit, onRemove: () -> Unit) {
    val ctx = LocalContext.current
    val px = with(LocalDensity.current) { 64.dp.roundToPx() }
    val pic by produceState<ImageBitmap?>(null, name) {
        value = withContext(Dispatchers.IO) { loadThumb(ctx, name, px)?.asImageBitmap() }
    }
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier.size(70.dp).selectionRing(shown, radius = 10.dp)
                .clickable(role = SemanticRole.Button, onClickLabel = stringResource(R.string.editor_photo_options)) { open = true }
                .semantics { contentDescription = if (shown) ctx.getString(R.string.editor_photo_showing) else ctx.getString(R.string.common_photo) },
        ) {
            pic?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (!first) DropdownMenuItem(text = { Text(stringResource(R.string.editor_show_first)) }, onClick = {
                open = false
                onFirst()
            })
            DropdownMenuItem(text = { Text(stringResource(R.string.common_remove)) }, onClick = {
                open = false
                onRemove()
            })
        }
    }
}

/** A dashed-feeling empty tile that adds: "Add a photo". */
@Composable
private fun AddTile(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(13.dp)
    Box(
        Modifier.padding(3.dp).heightIn(min = 64.dp).width(if (label.length > 5) 104.dp else 64.dp).height(64.dp)
            .clip(shape).background(Ui.card).border(1.dp, Ui.line2, shape)
            .clickable(role = SemanticRole.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("+", fontSize = 20.sp, color = Ui.fg, fontWeight = FontWeight.Light)
            Text(label, fontSize = 12.sp, color = Ui.dim, maxLines = 1)
        }
    }
}

/** How many looks and colours show before "More". */
private const val FIRST_LOOKS = 4
private val FIRST_COLOURS = listOf("paper", "cream", "kraft", "ink", "red", "navy", "wall_light")

/** The kind's best looks, each drawn with what the widget holds; the rest behind "More". */
@Composable
private fun LookRow(state: Widget, w: Float, h: Float, version: Int, onShape: (Shape) -> Unit) {
    SectionTitle(stringResource(R.string.editor_look), note = state.shape.label)
    val k = 62f / max(w, h)
    val all = state.kind.looks
    var more by rememberSaveable { mutableStateOf(false) }
    // A look further along is never hidden while it's the one chosen.
    val open = more || all.indexOf(state.shape) >= FIRST_LOOKS
    val shown = if (open) all else all.take(FIRST_LOOKS)
    LazyRow(contentPadding = PaddingValues(horizontal = 13.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        items(shown, key = { it.name }) { s ->
            val on = s == state.shape
            val description = stringResource(R.string.editor_look_description, s.label)
            Column(
                Modifier.width(84.dp)
                    .selectable(selected = on, role = SemanticRole.RadioButton, onClick = { onShape(s) })
                    .semantics { contentDescription = description },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(84.dp).selectionRing(on), contentAlignment = Alignment.Center) {
                    // Keyed on the look's own widget, so choosing another look draws nothing again.
                    WidgetPicture(state.copy(shape = s), w, h, k, version = version, description = "")
                }
                Spacer(Modifier.height(4.dp))
                Text(s.label, fontSize = 12.sp, color = if (on) Ui.fg else Ui.faint, maxLines = 1)
            }
        }
        if (!open && all.size > FIRST_LOOKS) item(key = "more") { MoreTile("+${all.size - FIRST_LOOKS}", 84.dp) { more = true } }
    }
    Spacer(Modifier.height(16.dp))
}

/** "+4 / More": opens the rest of a row. */
@Composable
private fun MoreTile(count: String, side: Dp, onClick: () -> Unit) {
    Column(
        Modifier.width(side).clickable(role = SemanticRole.Button, onClickLabel = stringResource(R.string.editor_show_more)) { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(side).selectionRing(false), contentAlignment = Alignment.Center) {
            Text(count, fontSize = 14.sp, color = Ui.dim, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.common_more), fontSize = 12.sp, color = Ui.faint, maxLines = 1)
    }
}

/** The palettes as round swatches of their paper; the chosen one ringed in white. */
@Composable
private fun ColourRow(current: String, onPalette: (String) -> Unit) {
    val ctx = LocalContext.current
    val palettes = remember { Palettes.all(ctx) }
    var more by rememberSaveable { mutableStateOf(false) }
    // The chosen colour is never hidden behind "More".
    val open = more || current !in FIRST_COLOURS
    val shown = if (open) palettes else palettes.filter { it.id in FIRST_COLOURS }
    SectionTitle(stringResource(R.string.editor_colour), note = palettes.firstOrNull { it.id == current }?.label)
    LazyRow(contentPadding = PaddingValues(horizontal = 10.dp)) {
        items(shown, key = { it.id }) { p ->
            val on = p.id == current
            Box(
                Modifier.size(48.dp)
                    .selectable(selected = on, role = SemanticRole.RadioButton, onClick = { onPalette(p.id) })
                    .semantics { contentDescription = p.label },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(38.dp).border(1.5.dp, if (on) Ui.fg else Color.Transparent, CircleShape).padding(4.dp)
                        .clip(CircleShape).background(Color(p.paper)).border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                )
            }
        }
        if (!open && palettes.size > shown.size) item(key = "more") {
            Box(
                Modifier.size(48.dp).clickable(role = SemanticRole.Button, onClickLabel = stringResource(R.string.editor_more_colours)) { more = true },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(Ui.card).border(1.dp, Ui.line2, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text("+${palettes.size - shown.size}", fontSize = 11.sp, color = Ui.dim) }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}

/** An app's icon, loaded off the main thread. */
@Composable
private fun AppIcon(component: String, size: Dp) {
    val ctx = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val icon by produceState<ImageBitmap?>(null, component, px) {
        value = withContext(Dispatchers.IO) {
            runCatching { Apps.icon(ctx, component)?.toBitmap(px, px)?.asImageBitmap() }.getOrNull()
        }
    }
    Box(Modifier.size(size)) {
        icon?.let { Image(it, null, Modifier.fillMaxSize()) }
    }
}

// ---------- Sheets ----------

/** Only the options that mean something now (docs/DESIGN.md, the More table). */
@Composable
private fun MoreSheet(state: Widget, onState: (Widget) -> Unit, onDismiss: () -> Unit) {
    DiecutSheet(onDismiss) { close ->
        SheetTitle(stringResource(R.string.editor_more_for, state.kind.title.replaceFirstChar { it.lowercase() }))
        when (state.kind) {
            Kind.PHOTO -> {
                val polaroid = state.shape == Shape.POLAROID
                if (polaroid) OptionStack(stringResource(R.string.editor_caption), last = true) {
                    OutlinedTextField(
                        value = state.caption,
                        onValueChange = { onState(state.copy(caption = it.take(MAX_CAPTION))) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.editor_caption_placeholder), color = Ui.faint) },
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                }
            }
            Kind.CLOCK -> {
                OptionRow(stringResource(R.string.editor_show_time_with), last = state.analogue) {
                    val hands = stringResource(R.string.editor_hands)
                    val numbers = stringResource(R.string.editor_numbers)
                    Segmented(listOf(true, false), state.analogue, { if (it) hands else numbers }) { onState(state.copy(analogue = it)) }
                }
                if (!state.analogue) {
                    SwitchRow(stringResource(R.string.editor_show_date), state.showDate) { onState(state.copy(showDate = it)) }
                    Hairline()
                    OptionStack(stringResource(R.string.editor_font), last = true) {
                        Segmented(
                            Font.entries, state.font, { it.label },
                            Modifier.horizontalScroll(rememberScrollState()),
                        ) { onState(state.copy(font = it)) }
                    }
                }
            }
            Kind.NOTE -> OptionStack(stringResource(R.string.editor_font), last = true) {
                Segmented(listOf(Font.SANS, Font.SERIF, Font.TYPEWRITER, Font.BOLD), state.font, { it.label }, Modifier.fillMaxWidth(), fill = true) {
                    onState(state.copy(font = it))
                }
            }
            Kind.APPS -> {
                SwitchRow(stringResource(R.string.editor_mono_icons), state.mono) { onState(state.copy(mono = it)) }
                Hairline()
                SwitchRow(stringResource(R.string.editor_show_names), state.labels) { onState(state.copy(labels = it)) }
            }
            Kind.COUNTDOWN, Kind.COLLAGE -> {}
        }
        Spacer(Modifier.height(14.dp))
        PrimaryButton(stringResource(R.string.common_done), onClick = close, modifier = Modifier.fillMaxWidth())
    }
}

/** The launchable apps with a search: up to six, in the order picked. */
@Composable
private fun AppsSheet(chosen: List<String>, onApps: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val all by produceState<List<AppEntry>?>(null) {
        value = withContext(Dispatchers.Default) { runCatching { Apps.launchable(ctx) }.getOrDefault(emptyList()) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val full = chosen.size >= Widget.MAX_APPS
    DiecutSheet(onDismiss) { close ->
        Column(Modifier.fillMaxHeight(0.92f)) {
            SheetTitle(
                stringResource(R.string.editor_choose_apps),
                sub = if (full) stringResource(R.string.editor_apps_full, chosen.size, Widget.MAX_APPS)
                else stringResource(R.string.editor_apps_order, chosen.size, Widget.MAX_APPS),
            )
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                singleLine = true,
                placeholder = { Text(stringResource(R.string.editor_search_apps), color = Ui.faint) },
                shape = RoundedCornerShape(10.dp),
            )
            Spacer(Modifier.height(8.dp))
            val list = all
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (list == null) {
                    Text(stringResource(R.string.editor_finding_apps), Modifier.padding(vertical = 16.dp), color = Ui.faint, fontSize = 14.sp)
                } else {
                    val shown = list.filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) }
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(shown, key = { it.component }) { app ->
                            val at = chosen.indexOf(app.component)
                            val on = at >= 0
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                    .toggleable(value = on, enabled = on || !full, role = SemanticRole.Checkbox) {
                                        onApps(if (on) chosen - app.component else chosen + app.component)
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AppIcon(app.component, 36.dp)
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    app.label, Modifier.weight(1f), fontSize = 14.sp,
                                    color = if (on || !full) Ui.fg else Ui.faint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                if (on) Text("${at + 1}", fontSize = 12.sp, color = Ui.dim, modifier = Modifier.padding(end = 4.dp))
                                Checkbox(checked = on, onCheckedChange = null, enabled = on || !full)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton(stringResource(R.string.common_done), onClick = close, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** The note's words, with the keyboard up. */
@Composable
private fun NoteSheet(note: String, onNote: (String) -> Unit, onDismiss: () -> Unit) {
    DiecutSheet(onDismiss) { close ->
        SheetTitle(stringResource(R.string.editor_your_note), sub = stringResource(R.string.editor_note_sub, MAX_NOTE))
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        var value by remember { mutableStateOf(TextFieldValue(note, TextRange(note.length))) }
        OutlinedTextField(
            value = value,
            onValueChange = { v ->
                val t = v.text.take(MAX_NOTE)
                value = if (t == v.text) v else TextFieldValue(t, TextRange(t.length))
                onNote(t)
            },
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).focusRequester(focus),
            minLines = 3,
            placeholder = { Text(stringResource(R.string.editor_note_placeholder), color = Ui.faint) },
            supportingText = { Text("${value.text.length} / $MAX_NOTE", color = Ui.faint) },
            shape = RoundedCornerShape(10.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        LaunchedEffect(Unit) {
            delay(250)
            runCatching { focus.requestFocus() }
            keyboard?.show()
        }
        Spacer(Modifier.height(10.dp))
        PrimaryButton(stringResource(R.string.common_done), onClick = {
            keyboard?.hide()
            close()
        }, modifier = Modifier.fillMaxWidth())
    }
}

private val shortDate = DateTimeFormatter.ofPattern("d MMM")

/** Which dates the countdown follows: every one, or the ones ticked. A way into the dates book. */
@Composable
private fun DatesSheet(state: Widget, resumes: Int, onState: (Widget) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val today = remember(resumes) { LocalDate.now() }
    val all = remember(resumes) { DayBook.all(ctx).sortedBy { Upcoming.next(it, today) } }
    DiecutSheet(onDismiss) { close ->
        SheetTitle(stringResource(R.string.editor_counting_down_to))
        if (all.isNotEmpty()) {
            SwitchRow(stringResource(R.string.editor_every_date), state.allDates) { onState(state.copy(allDates = it)) }
            Hairline()
        }
        when {
            all.isEmpty() -> Text(
                stringResource(R.string.editor_dates_none),
                Modifier.padding(vertical = 14.dp), fontSize = 14.sp, color = Ui.dim,
            )
            state.allDates -> Text(
                if (all.size == 1) stringResource(R.string.editor_dates_one) else stringResource(R.string.editor_dates_next, all.size),
                Modifier.padding(vertical = 14.dp), fontSize = 14.sp, color = Ui.dim,
            )
            else -> LazyColumn(Modifier.heightIn(max = 340.dp).padding(vertical = 6.dp)) {
                items(all, key = { it.id }) { d ->
                    val on = d.id in state.dates
                    val next = Upcoming.next(d, today)
                    val away = ChronoUnit.DAYS.between(today, next).toInt()
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = on, role = SemanticRole.Checkbox) {
                            onState(state.copy(dates = if (on) state.dates - d.id else state.dates + d.id))
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = on, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.name, fontSize = 14.sp, color = Ui.fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${d.kind.label} · ${next.format(shortDate)} · ${Upcoming.countdown(away).lowercase()}",
                                fontSize = 12.5.sp, color = Ui.faint,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        OutlineButton(
            if (all.isEmpty()) stringResource(R.string.common_add_dates) else stringResource(R.string.editor_add_or_change_dates),
            onClick = { ctx.startActivity(Intent(ctx, DatesActivity::class.java)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        PrimaryButton(stringResource(R.string.common_done), onClick = close, modifier = Modifier.fillMaxWidth())
    }
}

/** How to add a widget where the launcher won't do it for the app. What was made here is kept for it. */
@Composable
private fun AddByHand(kind: Kind, onDismiss: () -> Unit, onGoHome: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.editor_by_hand_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.editor_by_hand_intro), color = Ui.dim)
                Text(stringResource(R.string.editor_by_hand_step1), color = Ui.fg)
                Text(stringResource(R.string.editor_by_hand_step2), color = Ui.fg)
                Text(stringResource(R.string.editor_by_hand_step3, kind.noun.lowercase()), color = Ui.fg)
                Text(stringResource(R.string.editor_by_hand_waiting), color = Ui.dim, fontSize = 13.sp)
            }
        },
        confirmButton = {
            TextLink(stringResource(R.string.editor_go_to_home_screen), onClick = {
                onDismiss()
                onGoHome()
            })
        },
        dismissButton = { TextLink(stringResource(R.string.common_close), onClick = onDismiss, color = Ui.dim) },
        containerColor = Ui.muted,
    )
}
