package com.example.pocketnt.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pocketnt.R
import com.example.pocketnt.data.ProgramsCatalog
import com.example.pocketnt.data.RuntimeEnvironment
import com.example.pocketnt.data.UpdatesChecker
import com.example.pocketnt.data.UsbOpticalDrive
import com.example.pocketnt.data.WindowsFeatures
import com.example.pocketnt.data.WindowsImage
import com.example.pocketnt.data.WindowsProgram
import com.example.pocketnt.ui.ActiveDialog
import com.example.pocketnt.ui.PocketNtUiState
import com.example.pocketnt.ui.theme.LocalPocketNtColors

@Composable
fun PocketNtDialogHost(
    state: PocketNtUiState,
    onDismiss: () -> Unit,
    onSelectWindowsImage: (WindowsImage) -> Unit,
    onSaveDisplay: (com.example.pocketnt.data.DisplaySettings) -> Unit,
    onDownloadProgram: (String) -> Unit,
    onCancelProgram: () -> Unit,
    onSaveFeatures: (Map<String, Boolean>) -> Unit,
    onResetFeatures: () -> Unit,
    onOpenDialog: (ActiveDialog) -> Unit,
    onToggleGpu: () -> Unit,
    onSaveAndShareReport: ((Uri?, String) -> Unit) -> Unit,
    onBuildIssueUrl: (String, Boolean) -> String,
    onPerformCleanup: () -> Unit,
    onToggleAutoUpdates: () -> Unit,
    onSkipUpdate: (String) -> Unit,
    onRequestUsb: (UsbOpticalDrive) -> Unit,
    onPick32BitImage: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val colors = LocalPocketNtColors.current

    when (state.activeDialog) {
        ActiveDialog.NONE -> Unit

        ActiveDialog.WINDOWS_LANGUAGE_PICKER -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.get_change)) },
                text = {
                    LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                        items(WindowsImage.ALL, key = { it.language }) { img ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable { onSelectWindowsImage(img) }
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = img.language == state.selectedImage.language,
                                    onClick = { onSelectWindowsImage(img) }
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(img.name, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                }
            )
        }

        ActiveDialog.DISPLAY_SETTINGS -> {
            DisplaySettingsDialog(
                initial = state.displaySettings,
                gpuStatus = state.gpuStatus,
                gpuDisabledByUser = state.gpuDisabledByUser,
                onDismiss = onDismiss,
                onApply = onSaveDisplay
            )
        }

        ActiveDialog.PROGRAMS -> {
            val root = remember { RuntimeEnvironment.rootDir(context) }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.bar_programs)) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.programDownloadingId != null) {
                            LinearProgressIndicator(
                                progress = { state.programDownloadProgress },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                state.programDownloadStatus ?: stringResource(R.string.program_loading),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.faint
                            )
                            TextButton(onClick = onCancelProgram) { Text(stringResource(R.string.cancel)) }
                        } else if (!state.programDownloadStatus.isNullOrBlank()) {
                            Text(state.programDownloadStatus, style = MaterialTheme.typography.bodySmall, color = colors.accent)
                        }

                        Text(stringResource(R.string.programs_basics), fontWeight = FontWeight.Bold, color = colors.ink)
                        ProgramsCatalog.BASICS.forEach { prog ->
                            ProgramRow(prog, prog.isInstalled(root), state.programDownloadingId != null) {
                                onDownloadProgram(prog.id)
                            }
                        }
                        HorizontalDivider(color = colors.barRule, modifier = Modifier.padding(vertical = 4.dp))
                        Text(stringResource(R.string.programs_everyday), fontWeight = FontWeight.Bold, color = colors.ink)
                        ProgramsCatalog.EVERYDAY.forEach { prog ->
                            ProgramRow(prog, prog.isInstalled(root), state.programDownloadingId != null) {
                                onDownloadProgram(prog.id)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                }
            )
        }

        ActiveDialog.FEATURES -> {
            var draft by remember(state.featureStates) { mutableStateOf(state.featureStates) }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.bar_features)) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        WindowsFeatures.ALL.forEach { feature ->
                            val checked = draft[feature.id] ?: feature.defaultEnabled
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable { draft = draft + (feature.id to !checked) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { draft = draft + (feature.id to it) }
                                )
                                Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                                    Text(stringResource(feature.nameRes), fontWeight = FontWeight.Medium)
                                    Text(stringResource(feature.aboutRes), style = MaterialTheme.typography.bodySmall, color = colors.faint)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { onSaveFeatures(draft) }) { Text(stringResource(R.string.features_keep)) }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = onResetFeatures) { Text(stringResource(R.string.features_usual)) }
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                    }
                }
            )
        }

        ActiveDialog.HELP -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.help)) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        DialogMenuItem(stringResource(R.string.help_report)) { onOpenDialog(ActiveDialog.REPORT) }
                        if (state.gpuStatus.supported) {
                            DialogMenuItem(
                                stringResource(if (state.gpuDisabledByUser) R.string.gpu_on else R.string.gpu_off)
                            ) {
                                onToggleGpu()
                                onDismiss()
                            }
                        }
                        DialogMenuItem(stringResource(R.string.kept_title)) { onOpenDialog(ActiveDialog.KEPT) }
                        DialogMenuItem(stringResource(R.string.help_updates, state.versionName)) {
                            onOpenDialog(ActiveDialog.UPDATE)
                        }
                        DialogMenuItem(stringResource(R.string.help_discord)) { onOpenUrl(UpdatesChecker.DISCORD_URL) }
                        DialogMenuItem(stringResource(R.string.help_telegram)) { onOpenUrl(UpdatesChecker.TELEGRAM_URL) }
                        DialogMenuItem(stringResource(R.string.about)) { onOpenDialog(ActiveDialog.ABOUT) }
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                }
            )
        }

        ActiveDialog.REPORT -> {
            var issueTitle by remember { mutableStateOf("") }
            var isProgram by remember { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.report_title)) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = issueTitle,
                            onValueChange = { if (it.length <= 100) issueTitle = it },
                            label = { Text(stringResource(R.string.report_what)) },
                            placeholder = { Text(stringResource(R.string.report_example)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = isProgram, onCheckedChange = { isProgram = it })
                            Text(stringResource(R.string.report_program))
                        }
                        if (state.reportSavedNote != null) {
                            Text(state.reportSavedNote, style = MaterialTheme.typography.bodySmall, color = colors.accent)
                        }
                        Text(
                            text = state.reportText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = colors.logInk
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        cm?.setPrimaryClip(ClipData.newPlainText("PocketNT", "```\n${state.reportText}\n```"))
                        onSaveAndShareReport { _, _ ->
                            onOpenUrl(onBuildIssueUrl(issueTitle, isProgram))
                        }
                    }) { Text(stringResource(R.string.report_github)) }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = {
                            onSaveAndShareReport { uri, name ->
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "PocketNT")
                                    if (uri == null) putExtra(Intent.EXTRA_TEXT, state.reportText)
                                    else {
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        clipData = ClipData.newRawUri(name, uri)
                                    }
                                }
                                context.startActivity(Intent.createChooser(share, null))
                            }
                        }) { Text(stringResource(R.string.report_share)) }
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                    }
                }
            )
        }

        ActiveDialog.LOG -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.log_title)) },
                text = {
                    Text(
                        text = state.logText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = colors.logInk,
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    )
                },
                confirmButton = {
                    TextButton(onClick = { onOpenDialog(ActiveDialog.REPORT) }) {
                        Text(stringResource(R.string.help_report))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                }
            )
        }

        ActiveDialog.CLEANUP -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.bar_clean)) },
                text = {
                    when {
                        state.cleanupScanning -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator()
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.clean_looking))
                        }
                        state.cleanupDoing -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator()
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.clean_doing))
                        }
                        state.cleanupFoundBytes < (1 shl 20) -> Text(stringResource(R.string.clean_nothing))
                        else -> Text(
                            stringResource(
                                R.string.clean_about,
                                Formatter.formatShortFileSize(context, state.cleanupFoundBytes)
                            )
                        )
                    }
                },
                confirmButton = {
                    if (!state.cleanupScanning && !state.cleanupDoing && state.cleanupFoundBytes >= (1 shl 20)) {
                        TextButton(onClick = onPerformCleanup) { Text(stringResource(R.string.bar_clean)) }
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                }
            )
        }

        ActiveDialog.UPDATE -> {
            val res = state.updateResult
            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Text(
                        when {
                            state.updateChecking -> stringResource(R.string.update_looking)
                            res?.isNewer == true && res.latestVersion != null -> stringResource(R.string.update_title, res.latestVersion)
                            res?.latestVersion == null -> stringResource(R.string.update_unknown)
                            else -> stringResource(R.string.update_none)
                        }
                    )
                },
                text = {
                    if (state.updateChecking) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator()
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.update_looking))
                        }
                    } else if (res?.isNewer == true && res.latestVersion != null) {
                        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            Text(stringResource(R.string.update_about, res.currentVersion))
                            Spacer(Modifier.height(10.dp))
                            Text(res.releaseNotes ?: stringResource(R.string.update_no_news), style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        Text(
                            stringResource(R.string.update_yours, state.versionName) + "\n" +
                                stringResource(if (state.autoCheckUpdates) R.string.update_is_on else R.string.update_is_off)
                        )
                    }
                },
                confirmButton = {
                    if (res?.isNewer == true && res.latestVersion != null) {
                        TextButton(onClick = {
                            onOpenUrl(UpdatesChecker.downloadApkUrl(res.latestVersion))
                        }) { Text(stringResource(R.string.update_now)) }
                    } else {
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                    }
                },
                dismissButton = {
                    if (res?.isNewer == true && res.latestVersion != null) {
                        Row {
                            TextButton(onClick = { onSkipUpdate(res.latestVersion) }) { Text(stringResource(R.string.update_skip)) }
                            TextButton(onClick = onDismiss) { Text(stringResource(R.string.later)) }
                        }
                    } else {
                        TextButton(onClick = onToggleAutoUpdates) {
                            Text(stringResource(if (state.autoCheckUpdates) R.string.update_turn_off else R.string.update_turn_on))
                        }
                    }
                }
            )
        }

        ActiveDialog.KEPT -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.kept_title)) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        if (Build.VERSION.SDK_INT >= 34) {
                            DialogMenuItem(
                                "${stringResource(R.string.kept_phone)}\n${stringResource(R.string.kept_phone_about)}"
                            ) {
                                runCatching { context.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }
                            }
                            DialogMenuItem(
                                "${stringResource(R.string.kept_developer)}\n${stringResource(R.string.kept_developer_about)}"
                            ) {
                                runCatching {
                                    val i = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                    val args = Bundle().apply {
                                        putString(":settings:fragment_args_key", "disable_phantom_process_monitor")
                                    }
                                    i.putExtra(":settings:show_fragment_args", args)
                                    i.putExtra(":settings:fragment_args_key", "disable_phantom_process_monitor")
                                    context.startActivity(i)
                                }
                            }
                        }
                        DialogMenuItem(
                            "${stringResource(R.string.kept_battery)}\n${stringResource(R.string.kept_battery_about)}"
                        ) {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    )
                                )
                            }
                        }
                        DialogMenuItem(stringResource(R.string.kept_more)) {
                            onOpenUrl(UpdatesChecker.KEPT_DOCS_URL)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                }
            )
        }

        ActiveDialog.PROGRAMS_32 -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.bar_32)) },
                text = {
                    Text(
                        if (!state.isWindowsInstalled) {
                            stringResource(R.string.add32_again)
                        } else {
                            stringResource(R.string.add32_download, "3.5 GB", "1.3 GB")
                        }
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        onDismiss()
                        if (state.isWindowsInstalled) {
                            if (state.hasNativeSetup && state.hasNativeBridge) {
                                onPick32BitImage()
                            } else {
                                onToast("Build APK with NDK via GitHub Actions or ./scripts/build_apk.sh to unpack 32-bit SysWOW64.")
                            }
                        }
                    }) { Text(stringResource(R.string.next)) }
                }
            )
        }

        ActiveDialog.USB_OPTICAL -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.bar_usb_optical)) },
                text = {
                    if (state.usbDrives.isEmpty()) {
                        Text(stringResource(R.string.usb_none))
                    } else {
                        Column {
                            state.usbDrives.forEach { drive ->
                                DialogMenuItem(drive.summary()) {
                                    onRequestUsb(drive)
                                    onDismiss()
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                }
            )
        }

        ActiveDialog.APP_LANGUAGE -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.language_app)) },
                text = {
                    Text(
                        if (Build.VERSION.SDK_INT >= 33) {
                            "Choose the app language in Android's App Info settings."
                        } else {
                            "On this Android version, PocketNT follows the phone language."
                        }
                    )
                },
                confirmButton = {
                    if (Build.VERSION.SDK_INT >= 33) {
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APP_LOCALE_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    )
                                )
                            }
                            onDismiss()
                        }) { Text(stringResource(R.string.next)) }
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                }
            )
        }

        ActiveDialog.ABOUT -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Column {
                        Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold)
                        Text(
                            stringResource(
                                R.string.about_build,
                                stringResource(R.string.about_version, state.versionName),
                                state.versionCode
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.faint
                        )
                    }
                },
                text = {
                    Column {
                        DialogMenuItem(stringResource(R.string.about_updates)) { onOpenDialog(ActiveDialog.UPDATE) }
                        DialogMenuItem(stringResource(R.string.about_site)) { onOpenUrl(UpdatesChecker.SITE_URL) }
                        DialogMenuItem(stringResource(R.string.about_source)) { onOpenUrl(UpdatesChecker.SOURCE_URL) }
                        DialogMenuItem(stringResource(R.string.about_license)) {
                            onOpenUrl("${UpdatesChecker.SOURCE_URL}/blob/main/LICENSE")
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                }
            )
        }

        ActiveDialog.EXTERNAL_DISPLAY -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.bar_external)) },
                text = {
                    Text(
                        if (state.externalDisplayNames.isEmpty()) stringResource(R.string.external_none)
                        else state.externalDisplayNames.joinToString("\n")
                    )
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                }
            )
        }
    }
}

@Composable
private fun ProgramRow(
    program: WindowsProgram,
    installed: Boolean,
    busy: Boolean,
    onInstall: () -> Unit
) {
    val colors = LocalPocketNtColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(program.name, fontWeight = FontWeight.SemiBold, color = colors.ink)
            Text(
                "${stringResource(program.categoryLabelRes)} · " +
                    if (installed) stringResource(R.string.program_there)
                    else stringResource(R.string.program_size, program.mb),
                style = MaterialTheme.typography.bodySmall,
                color = colors.faint
            )
        }
        OutlinedButton(
            onClick = onInstall,
            enabled = !busy,
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text(stringResource(if (installed) R.string.program_again else R.string.program_get))
        }
    }
}

@Composable
private fun DialogMenuItem(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp)
    )
}
