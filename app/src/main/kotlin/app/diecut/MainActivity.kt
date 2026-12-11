package app.diecut

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import androidx.compose.ui.semantics.Role as SemanticRole

/**
 * Home: finished designs to start from, in two rows (for the people you
 * love, for a home screen that looks good), the widgets already placed (tap
 * to change one), and the dates book.
 */
class MainActivity : ComponentActivity() {
    /** Goes up whenever the placed widgets may have changed, so the list is read again. */
    private var tick by mutableIntStateOf(0)
    private var unwatch: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        edgeToEdgeDark()
        DayAlarms.schedule(this)
        // The widget picker's pictures, drawn by the app (Android 15 and later); off the main thread.
        val app = applicationContext
        Thread {
            runCatching { WidgetDraw.publishPreviews(app) }
            // Opening the app puts right any widget a phone's battery saver left behind.
            runCatching { WidgetDraw.drawAll(app) }
        }.start()
        setContent {
            DiecutTheme {
                Home(
                    tick = tick,
                    onStarter = { s -> startActivity(Intent(this, EditorActivity::class.java).putExtra(WidgetDraw.EXTRA_STARTER, s.name)) },
                    onPlaced = { id -> startActivity(WidgetDraw.editorIntent(this, id)) },
                    onDates = { startActivity(Intent(this, DatesActivity::class.java)) },
                    onSettings = { startActivity(Intent(this, SettingsActivity::class.java)) },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        tick++
        // A widget just added from the editor: the launcher often reports it
        // after this screen is back, so keep listening while it is open.
        Store.takePending(this)
        unwatch = Store.watchPending(this) {
            runOnUiThread {
                Store.takePending(this)
                tick++
            }
        }
    }

    override fun onPause() {
        unwatch?.invoke()
        unwatch = null
        super.onPause()
    }
}

@Composable
private fun Home(tick: Int, onStarter: (Starter) -> Unit, onPlaced: (Int) -> Unit, onDates: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val ids by produceState(emptyList<Int>(), tick) {
        value = withContext(Dispatchers.Default) { runCatching { WidgetDraw.allIds(ctx) }.getOrDefault(emptyList()) }
    }
    val dateCount = remember(tick) { DayBook.all(ctx).size }
    // A newer Diecut on GitHub, offered as the app opens (asked at most every six hours).
    var update by remember { mutableStateOf<AppUpdate?>(null) }
    LaunchedEffect(Unit) {
        val found = withContext(Dispatchers.IO) { runCatching { AppUpdates.check(ctx, force = false) }.getOrNull() }
        if (found != null && AppUpdates.shouldOffer(ctx, found)) update = found
    }
    update?.let { UpdateOffer(it, unasked = true, resumes = tick, onDone = { update = null }) }
    Column(
        Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding().verticalScroll(rememberScrollState()),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Brand()
                Spacer(Modifier.weight(1f))
                // Its visible square lines up with the text's right edge; the touch target spills past it.
                SettingsButton(onSettings, Modifier.offset(x = 6.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(R.string.home_headline),
                fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.9).sp, color = Ui.fg,
            )
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.home_subhead), fontSize = 14.sp, lineHeight = 21.sp, color = Ui.dim)
        }
        for (group in Starter.Group.entries) {
            ShelfTitle(group.title, null)
            StarterGrid(Starter.entries.filter { it.group == group }, onPick = onStarter)
        }

        ShelfTitle(stringResource(R.string.home_on_home_screen), if (ids.isEmpty()) null else pluralStringResource(R.plurals.home_widgets, ids.size, ids.size))
        if (ids.isEmpty()) {
            Text(
                stringResource(R.string.home_nothing_yet),
                Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp), fontSize = 14.sp, color = Ui.faint,
            )
        } else {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(ids, key = { it }) { id -> PlacedItem(id, tick, onPlaced) }
            }
        }

        Spacer(Modifier.height(18.dp))
        DatesRow(dateCount, onDates)
        Spacer(Modifier.height(24.dp))
    }
}

/** The app's mark (a little stamp, its top edge perforated) and name. */
@Composable
private fun Brand() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(18.dp)) {
            val r = 5.dp.toPx()
            drawRoundRect(Ui.fg, cornerRadius = CornerRadius(r, r))
            val hole = 1.6.dp.toPx()
            for (i in 0..2) drawCircle(Ui.bg, hole, Offset(size.width * (0.2f + 0.3f * i), 0f))
        }
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.home_brand), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = (-0.15).sp, color = Ui.fg)
    }
}

@Composable
private fun ShelfTitle(text: String, note: String?) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 8.dp)) {
        Text(text, Modifier.weight(1f), fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Ui.dim)
        if (note != null) Text(note, fontSize = 13.sp, color = Ui.faint)
    }
}

/** One placed widget, drawn at its real proportions; tap to change it. */
@Composable
private fun PlacedItem(id: Int, tick: Int, onPlaced: (Int) -> Unit) {
    val ctx = LocalContext.current
    val placed by produceState<Placed?>(null, id, tick) {
        value = withContext(Dispatchers.Default) { runCatching { Placed(Store.widget(ctx, id), WidgetDraw.size(ctx, id)) }.getOrNull() }
    }
    val shape = RoundedCornerShape(14.dp)
    val p = placed
    val name = p?.let { if (it.widget.kind == Kind.COLLAGE) pluralStringResource(R.plurals.home_placed_collage, it.widget.cards.size, it.widget.cards.size) else "${it.widget.kind.noun} · ${it.widget.shape.label}" } ?: ""
    Column(
        Modifier.width(108.dp).clip(shape).background(Ui.card).border(1.dp, Ui.line, shape)
            .clickable(role = SemanticRole.Button, onClickLabel = stringResource(R.string.home_change_it)) { onPlaced(id) }
            .semantics { contentDescription = p?.let { ctx.getString(R.string.home_placed_description, describe(ctx, it.widget)) } ?: ctx.getString(R.string.home_placed_unknown) }
            .padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(84.dp), contentAlignment = Alignment.Center) {
            if (p != null) {
                val (w, h) = p.size
                val k = min(88f / w, 80f / h)
                WidgetPicture(p.widget, w, h, k, version = tick, description = "")
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(name, fontSize = 12.sp, color = Ui.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private class Placed(val widget: Widget, val size: Pair<Float, Float>)

/** The way into the dates book, which countdowns count down to. */
@Composable
private fun DatesRow(count: Int, onDates: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(min = 64.dp).clip(shape).background(Ui.card).border(1.dp, Ui.line, shape)
            .clickable(role = SemanticRole.Button, onClick = onDates).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.dates_title), fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = Ui.fg)
            Text(
                when (count) {
                    0 -> stringResource(R.string.home_dates_empty)
                    else -> pluralStringResource(R.plurals.common_dates, count, count)
                },
                fontSize = 12.5.sp, color = Ui.faint,
            )
        }
        Chevron()
    }
}

@Composable
fun Chevron() {
    Canvas(Modifier.size(14.dp)) {
        val s = size.width
        val w = 1.6.dp.toPx()
        drawLine(Ui.dim, Offset(s * 0.35f, s * 0.15f), Offset(s * 0.7f, s * 0.5f), w, StrokeCap.Round)
        drawLine(Ui.dim, Offset(s * 0.7f, s * 0.5f), Offset(s * 0.35f, s * 0.85f), w, StrokeCap.Round)
    }
}
