package app.diecut

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class Step { OFFER, DOWNLOADING, ALLOW, FAILED, NOT_OURS }

/**
 * Offers [update]. Install downloads it (with a progress bar and Cancel), checks it is Diecut's own,
 * and opens Android's installer, which asks for one last tap: apps from outside a store can't skip it.
 * The first time, Android must be told Diecut may install its updates; its page opens, and coming back
 * ([resumes] goes up on every return) carries on by itself.
 *
 * [unasked]: offered as the app opens, so "Skip this version" is there and Later (or tapping beside
 * the dialog) waits three days before offering it again.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UpdateOffer(update: AppUpdate, unasked: Boolean, resumes: Int, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(Step.OFFER) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var apk by remember { mutableStateOf<File?>(null) }

    fun openPage() = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    fun installNow(file: File) {
        if (AppUpdates.canInstall(ctx)) {
            if (!AppUpdates.install(ctx, file)) openPage()
            onDone()
        } else {
            step = Step.ALLOW
        }
    }

    fun start() {
        if (update.apk == null) {
            openPage()
            onDone()
            return
        }
        step = Step.DOWNLOADING
        progress = null
        job = scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val f = AppUpdates.download(ctx, update) { progress = it }
                    if (AppUpdates.isOwnUpdate(ctx, f)) f else null
                }
                if (file == null) {
                    step = Step.NOT_OURS
                } else {
                    apk = file
                    installNow(file)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                step = Step.FAILED
            }
        }
    }

    // Back from Android's "Install unknown apps" page: carry on if Diecut may install now.
    LaunchedEffect(resumes) {
        val file = apk
        if (step == Step.ALLOW && file != null && AppUpdates.canInstall(ctx)) installNow(file)
    }

    val later = {
        if (unasked) AppUpdates.putOff(ctx, update)
        onDone()
    }
    when (step) {
        Step.OFFER -> AlertDialog(
            onDismissRequest = later,
            title = { Text(if (unasked) stringResource(R.string.update_new_title) else stringResource(R.string.update_version_title, update.version)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val size = update.sizeMb
                    val ready = if (unasked) stringResource(R.string.update_ready, update.version) + " " else ""
                    val how = if (update.apk == null) stringResource(R.string.update_how_page)
                    else if (size != null) stringResource(R.string.update_how_mb, size)
                    else stringResource(R.string.update_how)
                    Text(ready + how, color = Ui.dim)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextLink(stringResource(R.string.update_whats_new), onClick = { openPage() }, color = Ui.dim)
                        if (unasked) {
                            TextLink(stringResource(R.string.update_skip), onClick = {
                                AppUpdates.skip(ctx, update)
                                onDone()
                            }, color = Ui.dim)
                        }
                    }
                }
            },
            confirmButton = { TextLink(stringResource(R.string.update_install), onClick = { start() }) },
            dismissButton = { TextLink(stringResource(R.string.update_later), onClick = later, color = Ui.dim) },
            containerColor = Ui.muted,
        )

        Step.DOWNLOADING -> AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.update_downloading, update.version)) },
            text = {
                val p = progress
                if (p == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = Ui.fg, trackColor = Ui.line)
                } else {
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth(), color = Ui.fg, trackColor = Ui.line)
                }
            },
            confirmButton = {},
            dismissButton = {
                TextLink(stringResource(R.string.common_cancel), onClick = {
                    job?.cancel()
                    onDone()
                }, color = Ui.dim)
            },
            containerColor = Ui.muted,
        )

        Step.ALLOW -> AlertDialog(
            onDismissRequest = onDone,
            title = { Text(stringResource(R.string.update_allow_title)) },
            text = { Text(stringResource(R.string.update_allow_body), color = Ui.dim) },
            confirmButton = { TextLink(stringResource(R.string.update_allow_open), onClick = { AppUpdates.askToInstall(ctx) }) },
            dismissButton = { TextLink(stringResource(R.string.common_not_now), onClick = onDone, color = Ui.dim) },
            containerColor = Ui.muted,
        )

        Step.FAILED, Step.NOT_OURS -> AlertDialog(
            onDismissRequest = onDone,
            title = { Text(stringResource(R.string.update_failed_title)) },
            text = {
                Text(
                    stringResource(if (step == Step.NOT_OURS) R.string.update_not_ours else R.string.update_failed_body),
                    color = Ui.dim,
                )
            },
            confirmButton = { TextLink(stringResource(R.string.update_try_again), onClick = { start() }) },
            dismissButton = {
                TextLink(stringResource(R.string.update_open_page), onClick = {
                    openPage()
                    onDone()
                }, color = Ui.dim)
            },
            containerColor = Ui.muted,
        )
    }
}
