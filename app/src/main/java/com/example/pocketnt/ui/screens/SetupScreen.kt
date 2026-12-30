package com.example.pocketnt.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pocketnt.R
import com.example.pocketnt.data.UpdatesChecker
import com.example.pocketnt.data.WindowsImage
import com.example.pocketnt.ui.ActiveDialog
import com.example.pocketnt.ui.PocketNtUiState
import com.example.pocketnt.ui.SetupPage
import com.example.pocketnt.ui.theme.LocalPocketNtColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupScreen(
    state: PocketNtUiState,
    onSelectLanguageDialog: () -> Unit,
    onAppLanguageDialog: () -> Unit,
    onTermsChanged: (Boolean) -> Unit,
    onNextPage: (SetupPage) -> Unit,
    onBack: () -> Boolean,
    onOpenHelp: () -> Unit,
    onOpenReport: () -> Unit,
    onStartDownload: (paid: Boolean) -> Unit,
    onPickEsdFile: () -> Unit,
    onRetryNetwork: () -> Unit,
    onCancelWork: () -> Unit,
    onDeleteKept: () -> Unit,
    onOpenDesktop: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onToast: (String) -> Unit
) {
    val colors = LocalPocketNtColors.current
    val context = LocalContext.current
    var showTermsWarning by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        onBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.back)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (state.setupPage) {
                SetupPage.LANGUAGE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onAppLanguageDialog,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("setup_app_language_button")
                        ) {
                            Icon(Icons.Default.Language, contentDescription = null)
                            Spacer(Modifier.widthIn(6.dp))
                            Text(stringResource(R.string.language_name))
                        }
                    }

                    Text(
                        text = stringResource(
                            if (state.setupCanGoBackToDesktop) R.string.again_title
                            else R.string.language_title
                        ),
                        style = MaterialTheme.typography.displaySmall,
                        color = colors.ink
                    )
                    Text(
                        text = stringResource(
                            if (state.setupCanGoBackToDesktop) R.string.again_about
                            else R.string.language_about
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.faint
                    )

                    if (state.unfitReason != null) {
                        InfoCard(warning = true) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = colors.warning)
                                Text(state.unfitReason, color = colors.warning, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onSelectLanguageDialog,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("windows_language_picker_button")
                    ) {
                        Text(state.selectedImage.name, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.get_change))
                    }

                    Text(
                        text = stringResource(R.string.language_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.faint
                    )

                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onNextPage(SetupPage.AGREE) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.onAccent
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("setup_language_continue_button")
                        ) {
                            Text(stringResource(R.string.next))
                        }
                        if (state.setupCanGoBackToDesktop) {
                            OutlinedButton(
                                onClick = { onBack() },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.again_back))
                            }
                        } else {
                            TextButton(
                                onClick = onOpenHelp,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.help))
                            }
                            TextButton(
                                onClick = onOpenDesktop,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("setup_preview_desktop_button")
                            ) {
                                Text("Open shell")
                            }
                        }
                    }
                }

                SetupPage.AGREE -> {
                    Text(
                        text = stringResource(R.string.agree_title),
                        style = MaterialTheme.typography.displaySmall,
                        color = colors.ink
                    )
                    val needed = WindowsImage.ROOT_BYTES +
                        if (state.localImageUri != null) 0L
                        else (state.selectedImage.size - state.partialDownloadBytes).coerceAtLeast(0L)
                    val lacksSpace = needed > state.freeStorageBytes

                    InfoCard {
                        Text(
                            text = stringResource(R.string.agree_windows),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.ink
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(
                                R.string.agree_space,
                                WindowsImage.formatGb(needed),
                                WindowsImage.formatGb(state.freeStorageBytes)
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (lacksSpace) colors.warning else colors.faint
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = state.termsAccepted,
                            onCheckedChange = {
                                onTermsChanged(it)
                                if (it) showTermsWarning = false
                            },
                            modifier = Modifier.testTag("setup_terms_checkbox")
                        )
                        Text(
                            text = stringResource(R.string.agree_box),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.ink,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }

                    if (showTermsWarning) {
                        Text(
                            text = stringResource(R.string.agree_first),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.warning
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (!state.termsAccepted) showTermsWarning = true
                                else onNextPage(SetupPage.GET)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.onAccent
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("setup_agree_continue_button")
                        ) {
                            Text(stringResource(R.string.next))
                        }
                        OutlinedButton(
                            onClick = { onOpenUrl(UpdatesChecker.TERMS_URL) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(stringResource(R.string.agree_read))
                        }
                        TextButton(
                            onClick = { onBack() },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(stringResource(R.string.back))
                        }
                    }
                }

                SetupPage.GET -> {
                    Text(
                        text = stringResource(R.string.get_title),
                        style = MaterialTheme.typography.displaySmall,
                        color = colors.ink
                    )
                    Text(
                        text = stringResource(
                            R.string.get_about,
                            state.selectedImage.version,
                            state.selectedImage.name
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.faint
                    )

                    if (state.setupProblem != null) {
                        InfoCard(warning = true) {
                            Text(
                                text = state.setupProblem,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.warning
                            )
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (state.setupProblemIsSpace) {
                                    OutlinedButton(
                                        onClick = {
                                            context.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(stringResource(R.string.error_space_button))
                                    }
                                }
                                TextButton(
                                    onClick = onOpenReport,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(stringResource(R.string.help_report))
                                }
                            }
                        }
                    }

                    // Primary download / local image card
                    InfoCard {
                        val local = state.localImageUri
                        when {
                            local != null -> {
                                Text(stringResource(R.string.get_here), style = MaterialTheme.typography.titleMedium, color = colors.ink)
                                Text(
                                    stringResource(R.string.get_here_about, WindowsImage.FOLDER, WindowsImage.formatGb(state.selectedImage.size)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.faint
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = { onStartDownload(true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("setup_install_local_button")
                                ) {
                                    Text(stringResource(R.string.get_here_button))
                                }
                            }
                            state.partialDownloadBytes > 0L -> {
                                Text(stringResource(R.string.get_download), style = MaterialTheme.typography.titleMedium, color = colors.ink)
                                Text(
                                    stringResource(
                                        R.string.get_part_about,
                                        WindowsImage.formatGb(state.partialDownloadBytes),
                                        WindowsImage.formatGb(state.selectedImage.size)
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.faint
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = { onStartDownload(false) },
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("setup_resume_button")
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null)
                                    Spacer(Modifier.widthIn(6.dp))
                                    Text(stringResource(R.string.get_part_button))
                                }
                            }
                            else -> {
                                Text(stringResource(R.string.get_download), style = MaterialTheme.typography.titleMedium, color = colors.ink)
                                Text(
                                    stringResource(R.string.get_download_about, WindowsImage.formatGb(state.selectedImage.size)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.faint
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = { onStartDownload(false) },
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("setup_download_button")
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null)
                                    Spacer(Modifier.widthIn(6.dp))
                                    Text(stringResource(R.string.get_download_button))
                                }
                            }
                        }
                    }

                    // Bring own ESD card
                    InfoCard {
                        Text(stringResource(R.string.get_own), style = MaterialTheme.typography.titleMedium, color = colors.ink)
                        Text(stringResource(R.string.get_own_about), style = MaterialTheme.typography.bodySmall, color = colors.faint)
                        Spacer(Modifier.height(10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(ClipboardManager::class.java)
                                    cm?.setPrimaryClip(ClipData.newRawUri("Windows", Uri.parse(state.selectedImage.url)))
                                    onToast(context.getString(R.string.link_copied))
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null)
                                Spacer(Modifier.widthIn(6.dp))
                                Text(stringResource(R.string.get_own_link))
                            }
                            Button(
                                onClick = onPickEsdFile,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("setup_choose_esd_button")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null)
                                Spacer(Modifier.widthIn(6.dp))
                                Text(stringResource(R.string.get_own_button))
                            }
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(
                            onClick = { onNextPage(SetupPage.LANGUAGE) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(stringResource(R.string.get_change))
                        }
                        if (state.hasImportTar) {
                            OutlinedButton(
                                onClick = { onToast("rootfs.tar detected; requires native libpntsetup.so to unpack.") },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.get_tar))
                            }
                        }
                    }
                }

                SetupPage.WORK -> {
                    Text(
                        text = stringResource(R.string.work_title),
                        style = MaterialTheme.typography.displaySmall,
                        color = colors.ink
                    )
                    Text(
                        text = stringResource(R.string.work_about),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.faint
                    )

                    InfoCard {
                        val stepLabels = listOf(
                            stringResource(R.string.work_download),
                            stringResource(R.string.work_check),
                            stringResource(R.string.work_install)
                        )
                        stepLabels.forEachIndexed { idx, label ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(label, color = colors.ink, fontWeight = if (idx == state.setupStepIndex) FontWeight.SemiBold else FontWeight.Normal)
                                val trail = when {
                                    idx < state.setupStepIndex -> "100%"
                                    idx == state.setupStepIndex -> state.setupAmountText + if (idx == 0) state.setupSpeedText else ""
                                    else -> ""
                                }
                                Text(trail, color = colors.faint, fontSize = 13.sp)
                            }
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = {
                                    when {
                                        idx < state.setupStepIndex -> 1f
                                        idx == state.setupStepIndex -> state.setupProgress
                                        else -> 0f
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                color = colors.accent
                            )
                            if (idx < stepLabels.lastIndex) Spacer(Modifier.height(14.dp))
                        }

                        if (!state.setupNetworkWarning.isNullOrBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(state.setupNetworkWarning, color = colors.warning, style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = onCancelWork,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("setup_pause_button")
                        ) {
                            Text(stringResource(R.string.work_pause))
                        }
                        if (!state.setupNetworkWarning.isNullOrBlank()) {
                            Button(
                                onClick = onRetryNetwork,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.net_retry))
                            }
                        }
                    }
                }

                SetupPage.READY -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = colors.accent)
                        Text(
                            text = stringResource(R.string.ready_title),
                            style = MaterialTheme.typography.displaySmall,
                            color = colors.ink
                        )
                    }
                    Text(
                        text = stringResource(R.string.ready_about),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.faint
                    )
                    InfoCard {
                        Text("• ${stringResource(R.string.ready_tap)}", color = colors.ink)
                        Spacer(Modifier.height(6.dp))
                        Text("• ${stringResource(R.string.ready_scroll)}", color = colors.ink)
                        Spacer(Modifier.height(6.dp))
                        Text("• ${stringResource(R.string.ready_bar)}", color = colors.ink)
                    }
                    if (state.setupKeptUri != null) {
                        InfoCard {
                            Text(
                                text = stringResource(
                                    R.string.ready_kept,
                                    WindowsImage.FOLDER,
                                    WindowsImage.formatGb(state.selectedImage.size)
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.faint
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onDeleteKept,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.ready_delete))
                            }
                        }
                    }
                    Button(
                        onClick = onOpenDesktop,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("setup_open_desktop_button")
                    ) {
                        Text(stringResource(R.string.ready_open))
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoCard(
    warning: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = LocalPocketNtColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (warning) colors.warning.copy(alpha = 0.12f) else colors.card
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}
