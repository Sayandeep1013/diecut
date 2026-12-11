package app.diecut

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.sin
import kotlin.random.Random
import androidx.compose.ui.semantics.Role as SemanticRole

/** The dates book: everyone's birthdays and special days, which countdowns count down to. */
class DatesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        edgeToEdgeDark()
        setContent {
            DiecutTheme {
                Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
                    TopBar("Birthdays and special days", onBack = { finish() })
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
                        Text(
                            "Birthdays, anniversaries and special days, with a message for each. Countdowns on your widgets follow them.",
                            fontSize = 14.sp, lineHeight = 21.sp, color = Ui.dim,
                        )
                        Spacer(Modifier.height(16.dp))
                        DatesManager(selected = null, onToggle = null)
                    }
                }
            }
        }
    }
}

private val shortDate = DateTimeFormatter.ofPattern("EEE d MMM")

/**
 * The list of dates with adding, importing and editing. With [selected],
 * each has a tick for whether a widget follows it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DatesManager(selected: List<String>?, onToggle: ((String) -> Unit)?, onChanged: () -> Unit = {}) {
    val ctx = LocalContext.current
    var days by remember { mutableStateOf(DayBook.all(ctx)) }
    var editing by remember { mutableStateOf<Day?>(null) }
    var importing by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf<ContactPick.Picked?>(null) }
    // One contact from the system's picker (no permission): its dates if they can be read, else its name to date by hand.
    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        val picked = uri?.let { ContactPick.read(ctx, it) } ?: return@rememberLauncherForActivityResult
        val have = DayBook.all(ctx)
        val fresh = picked.days.filter { d -> have.none { it.source == d.source } }
        val now = LocalDate.now()
        when {
            // Month and day 0: not chosen yet (the dialog asks for them).
            picked.days.isEmpty() -> editing = Day(DayBook.newId(), picked.name, 0, 0)
            // Already in the book: open it as it is.
            fresh.isEmpty() -> editing = have.first { it.source == picked.days[0].source }
            fresh.size == 1 -> editing = fresh[0]
            else -> choosing = ContactPick.Picked(picked.name, fresh)
        }
    }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var askNotify by remember { mutableStateOf(false) }
    fun changed() {
        days = DayBook.all(ctx)
        onChanged()
        DayAlarms.schedule(ctx)
        // The reminder needs notifications: offered once, when there is first something to remind of, and said why first.
        val asked = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)
        if (days.isNotEmpty() && Reminders.on(ctx) && !asked.getBoolean("askedNotify", false) &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            asked.edit().putBoolean("askedNotify", true).apply()
            askNotify = true
        }
    }
    if (askNotify) {
        AlertDialog(
            onDismissRequest = { askNotify = false },
            title = { Text("A reminder on the day?") },
            text = {
                Text(
                    "On each birthday and special day, Diecut can send one notification at ${Reminders.label(ctx)}, with the message you saved. " +
                        "You can change the time or turn it off in Settings.",
                    color = Ui.dim,
                )
            },
            confirmButton = {
                TextLink("Yes, remind me", onClick = {
                    askNotify = false
                    notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                })
            },
            dismissButton = { TextLink("Not now", onClick = { askNotify = false }, color = Ui.dim) },
            containerColor = Ui.muted,
        )
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PrimaryButton("Add a date", onClick = { editing = Day(DayBook.newId(), "", 0, 0) })
        OutlineButton("Pick a contact", onClick = { pickContact.launch(null) })
        OutlineButton("Import from contacts", onClick = { importing = true })
    }
    Spacer(Modifier.height(16.dp))
    if (days.isEmpty()) {
        Text("No dates yet. Import birthdays from your contacts, or add one.", fontSize = 14.sp, color = Ui.faint)
    } else {
        val today = LocalDate.now()
        val shape = RoundedCornerShape(14.dp)
        Column(Modifier.fillMaxWidth().clip(shape).background(Ui.card).border(1.dp, Ui.line, shape)) {
            val sorted = days.sortedBy { Upcoming.next(it, today) }
            sorted.forEachIndexed { i, d ->
                val next = Upcoming.next(d, today)
                val away = java.time.temporal.ChronoUnit.DAYS.between(today, next).toInt()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = SemanticRole.Button, onClickLabel = "Edit") { editing = d }
                        .padding(start = if (selected != null) 4.dp else 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selected != null && onToggle != null) {
                        Checkbox(checked = d.id in selected, onCheckedChange = { onToggle(d.id) })
                    }
                    Column(Modifier.weight(1f)) {
                        Text(d.name, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = Ui.fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${d.kind.label} · ${next.format(shortDate)} · ${Upcoming.countdown(away).lowercase()}",
                            fontSize = 12.5.sp, color = Ui.faint,
                        )
                        if (d.message.isNotBlank()) {
                            Text("“${d.message}”", fontSize = 12.5.sp, color = Ui.dim, fontStyle = FontStyle.Italic, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Chevron()
                }
                if (i < sorted.lastIndex) Hairline()
            }
        }
    }

    editing?.let { d ->
        DayDialog(d, isNew = days.none { it.id == d.id }, onDismiss = { editing = null }, onSave = {
            DayBook.put(ctx, it)
            editing = null
            changed()
        }, onDelete = {
            DayBook.remove(ctx, d.id)
            editing = null
            changed()
        })
    }
    if (importing) {
        ImportDialog(
            onDismiss = { importing = false },
            onPickOne = {
                importing = false
                pickContact.launch(null)
            },
        ) { picked ->
            DayBook.save(ctx, DayBook.all(ctx) + picked)
            importing = false
            changed()
        }
    }
    choosing?.let { picked ->
        ChooseDialog("Dates for ${picked.name}", picked.days, onDismiss = { choosing = null }) { chosen ->
            DayBook.save(ctx, DayBook.all(ctx) + chosen)
            choosing = null
            changed()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayDialog(day: Day, isNew: Boolean, onDismiss: () -> Unit, onSave: (Day) -> Unit, onDelete: () -> Unit) {
    var name by remember { mutableStateOf(day.name) }
    var kind by remember { mutableStateOf(day.kind) }
    // A new date starts with none chosen (0), so today is never saved by mistake.
    var month by remember { mutableStateOf(day.month) }
    var dayOf by remember { mutableStateOf(day.day) }
    val dated = month in 1..12 && dayOf in 1..31
    var message by remember { mutableStateOf(day.message) }
    var picking by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Add a date" else "Change this date") },
        confirmButton = {
            TextLink("Save", onClick = {
                when {
                    name.isBlank() -> {}
                    !dated -> picking = true
                    else -> onSave(day.copy(name = name.trim(), kind = kind, month = month, day = dayOf, message = message.trim()))
                }
            }, color = if (name.isNotBlank() && dated) Ui.fg else Ui.faint)
        },
        dismissButton = {
            Row {
                if (!isNew) TextLink("Delete", onClick = onDelete, color = Ui.danger)
                TextLink("Cancel", onClick = onDismiss, color = Ui.dim)
            }
        },
        containerColor = Ui.muted,
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    name, { name = it },
                    label = { Text(if (kind == Day.Kind.SPECIAL) "What is it" else "Name") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp),
                )
                Segmented(Day.Kind.entries, kind, { it.label }, Modifier.fillMaxWidth(), fill = true) { kind = it }
                OutlineButton(
                    if (dated) LocalDate.of(2024, month, dayOf).format(DateTimeFormatter.ofPattern("d MMMM")) else "Choose the date",
                    onClick = { picking = true }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    message, { message = it },
                    label = { Text("Message for the day (optional)") },
                    placeholder = { Text("Something to say or remember", color = Ui.faint) },
                    minLines = 2, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp),
                )
            }
        },
    )
    if (picking) {
        // The year is not kept: the date comes round every year.
        val year = if (month == 2 && dayOf == 29) 2028 else LocalDate.now().year
        // Not chosen yet: the picker opens on this month with nothing selected.
        val state = rememberDatePickerState(
            initialSelectedDateMillis = if (dated) LocalDate.of(year, month, dayOf).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() else null,
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextLink("OK", onClick = {
                    state.selectedDateMillis?.let {
                        val d = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                        month = d.monthValue
                        dayOf = d.dayOfMonth
                    }
                    picking = false
                })
            },
            dismissButton = { TextLink("Cancel", onClick = { picking = false }, color = Ui.dim) },
        ) { DatePicker(state, showModeToggle = false) }
    }
}

/**
 * Importing from contacts. Before Android's own permission prompt, it says
 * plainly what is read and why (Play's prominent disclosure), with a way to
 * pick one contact instead and a way to say no.
 */
@Composable
private fun ImportDialog(onDismiss: () -> Unit, onPickOne: () -> Unit, onImport: (List<Day>) -> Unit) {
    val ctx = LocalContext.current
    var allowed by remember { mutableStateOf(ContactDates.allowed(ctx)) }
    // Turned down for good: Android won't ask again, so only Settings can change it.
    var blocked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
        blocked = !granted && (ctx as? Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.READ_CONTACTS) == false
    }
    if (!allowed) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(if (blocked) "Contacts are turned off" else "Import from contacts") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (blocked) {
                        Text("Diecut isn't allowed to read your contacts. You can allow it in Settings, under Permissions, or pick one contact at a time.", color = Ui.dim)
                    } else {
                        Text("Diecut can find the birthdays and anniversaries saved in your contacts. Google Contacts keeps them there.", color = Ui.dim)
                        Text("To do that, Android will ask to let Diecut read your contacts. Diecut uses only each contact's name and those dates. It reads them on this phone when you import, and sends nothing anywhere.", color = Ui.dim)
                        Text("Or pick one contact at a time, without giving access to all of them.", color = Ui.faint, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                if (blocked) TextLink("Settings", onClick = {
                    onDismiss()
                    ctx.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                })
                else TextLink("Continue", onClick = { ask.launch(Manifest.permission.READ_CONTACTS) })
            },
            dismissButton = {
                Row {
                    TextLink("Pick one", onClick = onPickOne, color = Ui.dim)
                    TextLink("Not now", onClick = onDismiss, color = Ui.dim)
                }
            },
            containerColor = Ui.muted,
        )
        return
    }
    val have = remember { DayBook.all(ctx).mapNotNull { it.source }.toSet() }
    val found = remember { ContactDates.read(ctx).filter { it.source !in have } }
    if (found.isEmpty()) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Import from contacts") },
            text = { Text("No new birthdays or anniversaries in your contacts.", color = Ui.dim) },
            confirmButton = { TextLink("OK", onClick = onDismiss) },
            containerColor = Ui.muted,
        )
        return
    }
    ChooseDialog("Import from contacts", found, onDismiss, onImport)
}

/** A list of [found] dates, all ticked, to add the ones still ticked. */
@Composable
private fun ChooseDialog(title: String, found: List<Day>, onDismiss: () -> Unit, onAdd: (List<Day>) -> Unit) {
    var picked by remember(found) { mutableStateOf(found.map { it.id }.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        confirmButton = {
            TextLink("Add ${picked.size}", onClick = { if (picked.isNotEmpty()) onAdd(found.filter { it.id in picked }) }, color = if (picked.isEmpty()) Ui.faint else Ui.fg)
        },
        dismissButton = { TextLink("Cancel", onClick = onDismiss, color = Ui.dim) },
        containerColor = Ui.muted,
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(found, key = { it.id }) { d ->
                    val on = d.id in picked
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            .toggleable(value = on, role = SemanticRole.Checkbox) { picked = if (on) picked - d.id else picked + d.id },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = on, onCheckedChange = null)
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(d.name, color = Ui.fg, fontSize = 14.sp)
                            Text(
                                "${d.kind.label} · ${LocalDate.of(2024, d.month, d.day).format(DateTimeFormatter.ofPattern("d MMM"))}",
                                color = Ui.faint, fontSize = 12.5.sp,
                            )
                        }
                    }
                }
            }
        },
    )
}

/** Someone's day, full screen: confetti, what to say, and a way to say it. */
class CelebrateActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        edgeToEdgeDark()
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val days = if (id == AppWidgetManager.INVALID_APPWIDGET_ID) DayBook.all(this) else DayBook.forWidget(this, Store.widget(this, id))
        val today = Upcoming.groups(days, LocalDate.now(), 1).firstOrNull()?.takeIf { it.daysAway == 0 }?.people ?: emptyList()
        setContent { DiecutTheme { Celebrate(today) { finish() } } }
    }
}

private class Confetto(val x: Float, val phase: Float, val speed: Int, val sway: Float, val spin: Int, val w: Float, val color: Color)

private val partyColours = listOf(0xFFE8483A, 0xFFF2B33D, 0xFF3DA35D, 0xFF3B7DD8, 0xFFB65FCF, 0xFFF27BA3, 0xFFFFFFFF).map { Color(it) }

@Composable
private fun Celebrate(people: List<Day>, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val pieces = remember {
        val r = Random(5)
        List(90) { Confetto(r.nextFloat(), r.nextFloat(), 1 + r.nextInt(2), 8f + r.nextFloat() * 22f, if (r.nextBoolean()) 1 else -1, 7f + r.nextFloat() * 8f, partyColours[r.nextInt(partyColours.size)]) }
    }
    val t by rememberInfiniteTransition(label = "confetti").animateFloat(0f, 1f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "t")
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2B1E3F), Color(0xFF7A3B5E), Color(0xFFE9A07A))))) {
        Canvas(Modifier.fillMaxSize()) {
            for (p in pieces) {
                // Whole numbers of falls a loop, so the loop has no seam.
                val y = ((p.phase + t * p.speed) % 1f) * (size.height + 60f) - 30f
                val x = p.x * size.width + p.sway * sin((t * 4 + p.phase) * 2 * Math.PI).toFloat()
                rotate(degrees = 360f * t * 3 * p.spin, pivot = Offset(x, y)) {
                    drawRect(p.color, topLeft = Offset(x - p.w / 2, y - p.w / 4), size = Size(p.w, p.w / 2))
                }
            }
        }
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("🎉", fontSize = 72.sp)
            Spacer(Modifier.height(12.dp))
            if (people.isEmpty()) {
                Text("No one's day today.", color = Color.White, style = MaterialTheme.typography.headlineSmall)
            } else {
                Text("Today is", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.titleMedium)
                Text(Upcoming.occasion(people), color = Color.White, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(20.dp))
                for (d in people) {
                    if (d.message.isNotBlank()) {
                        val shape = RoundedCornerShape(14.dp)
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(shape).background(Ui.card.copy(alpha = 0.85f))
                                .border(1.dp, Color.White.copy(alpha = 0.12f), shape).padding(16.dp),
                        ) {
                            Text("Remember, for ${d.name}", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ui.dim)
                            Spacer(Modifier.height(4.dp))
                            Text(d.message, fontSize = 16.sp, fontStyle = FontStyle.Italic, color = Ui.fg)
                        }
                    }
                    PrimaryButton("Wish ${d.name}", onClick = { wish(ctx, d) }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            TextLink("Done", onClick = onDone, color = Color.White)
        }
    }
}

/** A greeting, ready to send in any app. */
private fun wish(ctx: Context, d: Day) {
    val text = when (d.kind) {
        Day.Kind.BIRTHDAY -> "Happy birthday, ${d.name}! 🎂"
        Day.Kind.ANNIVERSARY -> "Happy anniversary, ${d.name}! 💐"
        Day.Kind.SPECIAL -> "Thinking of you today: ${d.name} 🎉"
    }
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    ctx.startActivity(Intent.createChooser(send, "Wish ${d.name}").apply { if (ctx !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
}
