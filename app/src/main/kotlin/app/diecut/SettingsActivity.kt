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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    val scope = rememberCoroutineScope()
    var tellUpdates by remember { mutableStateOf(AppUpdates.enabled(ctx)) }
    var checking by remember { mutableStateOf(false) }
    var checkNote by remember { mutableStateOf<String?>(null) }
    var offer by remember { mutableStateOf<AppUpdate?>(null) }
    offer?.let { UpdateOffer(it, unasked = false, resumes = tick, onDone = { offer = null }) }

    fun open(intent: Intent) = runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    Column(Modifier.fillMaxSize().background(Ui.bg).systemBarsPadding()) {
        TopBar(stringResource(R.string.common_settings), onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Group(stringResource(R.string.settings_reminders)) {
                SwitchRow(stringResource(R.string.settings_remind_switch), remind, Modifier.padding(horizontal = 14.dp)) {
                    remind = it
                    Reminders.set(ctx, it, time)
                }
                if (remind) {
                    Hairline()
                    TapRow(stringResource(R.string.settings_time), Reminders.label(ctx, time)) {
                        TimePickerDialog(ctx, { _, h, m ->
                            time = LocalTime.of(h, m)
                            Reminders.set(ctx, remind, time)
                        }, time.hour, time.minute, DateFormat.is24HourFormat(ctx)).show()
                    }
                    if (!allowed) {
                        Hairline()
                        TapRow(stringResource(R.string.settings_notifications_off), stringResource(R.string.settings_turn_on)) {
                            open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                        }
                    }
                }
            }

            Group(stringResource(R.string.settings_help)) {
                Expand(stringResource(R.string.settings_help_add_q)) {
                    Para(stringResource(R.string.settings_help_add_1))
                    Para(stringResource(R.string.settings_help_add_2))
                }
                Hairline()
                Expand(stringResource(R.string.settings_help_change_q)) {
                    Para(stringResource(R.string.settings_help_change_1))
                    Para(stringResource(R.string.settings_help_change_2))
                }
                Hairline()
                Expand(stringResource(R.string.settings_help_stacks_q)) {
                    Para(stringResource(R.string.settings_help_stacks_1))
                    Para(stringResource(R.string.settings_help_stacks_2))
                    Para(stringResource(R.string.settings_help_stacks_3))
                    Para(stringResource(R.string.settings_help_stacks_4))
                }
                Hairline()
                Expand(stringResource(R.string.settings_help_collages_q)) {
                    Para(stringResource(R.string.settings_help_collages_1))
                    Para(stringResource(R.string.settings_help_collages_2))
                }
                Hairline()
                Expand(stringResource(R.string.settings_help_stopped_q)) {
                    Para(stringResource(R.string.settings_help_stopped_1))
                    Para(stringResource(R.string.settings_help_stopped_2))
                    Para(stringResource(R.string.settings_help_stopped_3))
                    Para(stringResource(R.string.settings_help_stopped_4))
                    Para(stringResource(R.string.settings_help_stopped_5))
                    Para(stringResource(R.string.settings_help_stopped_6))
                    Spacer(Modifier.height(4.dp))
                    OutlineButton(stringResource(R.string.settings_open_app_settings), onClick = {
                        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                    }, modifier = Modifier.fillMaxWidth())
                }
            }

            Group(stringResource(R.string.settings_tell_us)) {
                TapRow(stringResource(R.string.settings_report), stringResource(R.string.settings_opens_github)) { open(Intent(Intent.ACTION_VIEW, Uri.parse(ISSUES))) }
                Hairline()
                TapRow(stringResource(R.string.settings_share), null) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, ctx.getString(R.string.settings_share_text, LATEST))
                    open(Intent.createChooser(send, ctx.getString(R.string.settings_share)))
                }
            }

            Group(stringResource(R.string.settings_updates)) {
                SwitchRow(stringResource(R.string.settings_updates_switch), tellUpdates, Modifier.padding(horizontal = 14.dp)) {
                    tellUpdates = it
                    AppUpdates.setEnabled(ctx, it)
                }
                Hairline()
                TapRow(stringResource(R.string.settings_updates_check), checkNote) {
                    if (checking) return@TapRow
                    checking = true
                    checkNote = ctx.getString(R.string.settings_updates_checking)
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { runCatching { AppUpdates.check(ctx, force = true) } }
                        checking = false
                        val found = result.getOrNull()
                        checkNote = when {
                            result.isFailure -> ctx.getString(R.string.settings_updates_offline)
                            found == null -> ctx.getString(R.string.settings_updates_latest)
                            else -> null
                        }
                        offer = found
                    }
                }
            }

            Group(stringResource(R.string.settings_about)) {
                Expand(stringResource(R.string.settings_privacy)) {
                    Para(stringResource(R.string.settings_privacy_1))
                    Para(stringResource(R.string.settings_privacy_2))
                    Para(stringResource(R.string.settings_privacy_3))
                    Para(stringResource(R.string.settings_privacy_4))
                }
                Hairline()
                Expand(stringResource(R.string.settings_licences)) {
                    Para(stringResource(R.string.settings_licence_geist))
                    val text = remember { runCatching { ctx.resources.openRawResource(R.raw.geist_ofl).bufferedReader().use { it.readText() } }.getOrDefault("") }
                    Text(text, fontSize = 12.sp, lineHeight = 17.sp, color = Ui.faint)
                }
                Hairline()
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_version), Modifier.weight(1f), fontSize = 14.sp, color = Ui.fg)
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
    val expanded = stringResource(R.string.settings_expanded)
    val collapsed = stringResource(R.string.settings_collapsed)
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .clickable(role = Role.Button, onClick = { open = !open })
                .semantics { stateDescription = if (open) expanded else collapsed }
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
