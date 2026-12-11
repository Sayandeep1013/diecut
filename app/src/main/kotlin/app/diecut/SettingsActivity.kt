package app.diecut

import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalTime

/** Settings, help and about: the reminder, answers to the common questions, feedback, privacy and licences. */
class SettingsActivity : ComponentActivity() {
    /** Goes up on every return, so "notifications are off" is checked again. */
    private var tick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        edgeToEdgeDark()
        setContent { DiecutTheme { SettingsScreen(tick, onBack = { finish() }) } }
    }

    override fun onResume() {
        super.onResume()
        tick++
    }
}

private const val ISSUES = "https://github.com/Sayandeep1013/diecut/issues"
private const val LATEST = "https://github.com/Sayandeep1013/diecut/releases/latest"

@Composable
private fun SettingsScreen(tick: Int, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var remind by remember { mutableStateOf(Reminders.on(ctx)) }
    var time by remember { mutableStateOf(Reminders.time(ctx)) }
    val allowed = remember(tick) { ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled() }
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }

    fun open(intent: Intent) = runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
        TopBar("Settings", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Group("Reminders") {
                SwitchRow("A reminder on birthdays and special days", remind, Modifier.padding(horizontal = 14.dp)) {
                    remind = it
                    Reminders.set(ctx, it, time)
                }
                if (remind) {
                    Hairline()
                    TapRow("Time", Reminders.label(ctx, time)) {
                        TimePickerDialog(ctx, { _, h, m ->
                            time = LocalTime.of(h, m)
                            Reminders.set(ctx, remind, time)
                        }, time.hour, time.minute, DateFormat.is24HourFormat(ctx)).show()
                    }
                    if (!allowed) {
                        Hairline()
                        TapRow("Notifications are off for Diecut", "Turn on") {
                            open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                        }
                    }
                }
            }

            Group("Help") {
                Expand("How do I add a widget?") {
                    Para("The easy way: on Home, pick a design and tap Add to home screen.")
                    Para("Or from your home screen: touch and hold an empty spot, tap Widgets, find Diecut and drag the one you want onto the screen. Diecut opens so you can set it up.")
                }
                Hairline()
                Expand("How do I change or remove one?") {
                    Para("To change one, tap it under “On your home screen” on Diecut's Home. Or touch and hold it on your home screen and choose Edit (on some phones it's called Settings or Widget settings).")
                    Para("To remove one, touch and hold it on your home screen, then tap Remove.")
                }
                Hairline()
                Expand("Photo stacks and slideshows") {
                    Para("Give a photo widget two or more photos, then choose under Change photo how they take turns:")
                    Para("Swipe: the photos sit in a stack. Swipe up or down on the widget to go through them.")
                    Para("5 sec, 30 sec, 1 min: a slideshow. It only turns while the widget is on screen, so it costs no battery.")
                    Para("Tap, Hourly, Daily: one photo at a time. Tap for the next, or a new one every hour or every day.")
                }
                Hairline()
                Expand("Collages") {
                    Para("A collage is one widget with up to six photos laid on it at a slant. Touch a photo to lift it to the top, drag it to move it, and use two fingers to turn and resize it. Pick a photo in the row below to change its look or remove it. Shuffle scatters them afresh.")
                    Para("Widgets can't lie on top of each other on a home screen, so a collage is how photos overlap. Already have photo widgets? “From your widgets” brings their photos in; then remove the old ones.")
                }
                Hairline()
                Expand("A widget stopped changing") {
                    Para("Some phones stop apps in the background to save battery. A widget then stops moving on: no new photo each day, a countdown stuck at yesterday. Opening Diecut draws every widget again; to stop it happening, let Diecut run in the background:")
                    Para("Nothing, Pixel, Motorola: Settings, Apps, Diecut, App battery usage, Unrestricted.")
                    Para("Samsung: Settings, Apps, Diecut, Battery, Unrestricted. Also check Diecut isn't in Sleeping apps (Battery, Background usage limits).")
                    Para("Xiaomi, Redmi, POCO: Settings, Apps, Manage apps, Diecut, Battery saver, No restrictions. Turn on Autostart too.")
                    Para("OnePlus, OPPO, realme: Settings, Apps, Diecut, Battery usage, Allow background activity.")
                    Para("vivo: Settings, Battery, Background power consumption management, Diecut, Allow.")
                    Spacer(Modifier.height(4.dp))
                    OutlineButton("Open Diecut's app settings", onClick = {
                        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                    }, modifier = Modifier.fillMaxWidth())
                }
            }

            Group("Tell us") {
                TapRow("Report a problem or suggest an idea", "Opens GitHub") { open(Intent(Intent.ACTION_VIEW, Uri.parse(ISSUES))) }
                Hairline()
                TapRow("Share Diecut", null) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "Diecut: home screen widgets cut from paper, for your photos and the days that matter. $LATEST")
                    open(Intent.createChooser(send, "Share Diecut"))
                }
            }

            Group("About") {
                Expand("Privacy") {
                    Para("Diecut has no account and no server. The photos you choose are copied into Diecut's own storage on this phone and never uploaded.")
                    Para("Birthdays are read from your contacts only when you ask (one contact you pick, or an import you agree to), and only names and dates are kept.")
                    Para("Nothing is sent anywhere. Uninstalling Diecut deletes all of it.")
                }
                Hairline()
                Expand("Licences") {
                    Para("The app's typeface is Geist, used under the SIL Open Font License 1.1:")
                    val text = remember { runCatching { ctx.resources.openRawResource(R.raw.geist_ofl).bufferedReader().use { it.readText() } }.getOrDefault("") }
                    Text(text, fontSize = 12.sp, lineHeight = 17.sp, color = Ui.faint)
                }
                Hairline()
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Version", Modifier.weight(1f), fontSize = 14.sp, color = Ui.fg)
                    Text(version, fontSize = 14.sp, color = Ui.faint)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** A titled card of rows. */
@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp), fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Ui.dim)
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Ui.card).border(1.dp, Ui.line, shape), content = content)
}

/** A row that does something when tapped; [value] on the right. */
@Composable
private fun TapRow(label: String, value: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp), fontSize = 14.sp, color = Ui.fg)
        if (value != null) Text(value, fontSize = 14.sp, color = Ui.dim)
    }
}

/** A question that opens to its answer. */
@Composable
private fun Expand(label: String, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(label) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .clickable(role = Role.Button, onClick = { open = !open })
                .semantics { stateDescription = if (open) "Open" else "Closed" }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.weight(1f).padding(end = 12.dp), fontSize = 14.sp, color = Ui.fg)
            Box(contentAlignment = Alignment.Center) {
                Text(if (open) "−" else "+", fontSize = 18.sp, color = Ui.dim)
            }
        }
        if (open) {
            Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

@Composable
private fun Para(text: String) {
    Text(text, fontSize = 14.sp, lineHeight = 21.sp, color = Ui.dim)
}
