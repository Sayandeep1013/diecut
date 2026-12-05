package app.diecut

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.min

/** The app: pick a design for the home screen, change one already there, keep the dates. */
class MainActivity : ComponentActivity() {
    private var tick by mutableIntStateOf(0)
    private var unwatch: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        DayAlarms.schedule(this)
        // The widget picker's pictures, drawn by the app (Android 15 and later); off the main thread.
        val app = applicationContext
        Thread { runCatching { WidgetDraw.publishPreviews(app) } }.start()
        setContent { DiecutTheme { Home(tick) } }
    }

    override fun onResume() {
        super.onResume()
        tick++
        // A widget just added from here goes straight to its editor. The launcher
        // often reports it after this screen is back, so keep listening while open.
        openPending()
        unwatch = Store.watchPending(this) { runOnUiThread { openPending() } }
    }

    override fun onPause() {
        unwatch?.invoke()
        unwatch = null
        super.onPause()
    }

    private fun openPending() {
        Store.takePending(this)?.let { id ->
            tick++
            if (id in WidgetDraw.allIds(this)) startActivity(WidgetDraw.editorIntent(this, id))
        }
    }
}

private val tabs = listOf("Gallery", "Home screen", "Dates")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Home(tick: Int) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var byHand by remember { mutableStateOf<SizeClass?>(null) }
    byHand?.let { AddByHand(it) { byHand = null } }
    Scaffold(topBar = {
        Column {
            TopAppBar(title = { Text("Diecut") })
            TabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { i, s -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(s) }) }
            }
        }
    }) { pad ->
        val padding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 12.dp, bottom = pad.calculateBottomPadding() + 24.dp)
        when (tab) {
            0 -> Gallery(fixed = null, contentPadding = padding) { t, cls -> if (!pin(ctx, cls, t)) byHand = cls }
            1 -> Placed(tick, padding)
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Birthdays, anniversaries and special days, with a message for each. Countdowns on your widgets follow them.", style = MaterialTheme.typography.bodyMedium)
                DatesManager(selected = null, onToggle = null)
            }
        }
    }
}

/** The widgets on the home screen as a contact sheet: tap one to change it. */
@Composable
private fun Placed(tick: Int, padding: PaddingValues) {
    val ctx = LocalContext.current
    val ids = remember(tick) { WidgetDraw.allIds(ctx) }
    val wall = rememberWallpaperBrush()
    LazyColumn(contentPadding = padding, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        if (ids.isEmpty()) item {
            Text("None yet. Pick a design in the Gallery and it is added to your home screen.", style = MaterialTheme.typography.bodyMedium)
        }
        items(ids, key = { it }) { id ->
            val state = remember(tick, id) { Store.state(ctx, id) }
            val (w, h) = remember(tick, id) { WidgetDraw.size(ctx, id) }
            val cls = Classes.of(w, h)
            val k = min(88f / h, 140f / w)
            ElevatedCard(onClick = { ctx.startActivity(WidgetDraw.editorIntent(ctx, id)) }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(150.dp, 96.dp).clip(RoundedCornerShape(12.dp)).backdrop(Backdrop.WALLPAPER, wall),
                        contentAlignment = Alignment.Center,
                    ) {
                        DesignPicture(state, w, h, Modifier.size((w * k).dp, (h * k).dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(state.design.name.ifBlank { "My design" }, style = MaterialTheme.typography.titleMedium)
                        Text("${cls.label} · ${state.design.card.shape.label} · ${Palettes.resolve(ctx, state.design.card.palette).label}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
