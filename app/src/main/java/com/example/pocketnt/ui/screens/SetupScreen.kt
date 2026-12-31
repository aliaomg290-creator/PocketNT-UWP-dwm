package com.example.pocketnt.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pocketnt.R
import com.example.pocketnt.data.UpdatesChecker
import com.example.pocketnt.data.WindowsImage
import com.example.pocketnt.ui.PocketNtUiState
import com.example.pocketnt.ui.SetupPage
import com.example.pocketnt.ui.components.WinUiCard
import com.example.pocketnt.ui.components.WinUiMicaBackground
import com.example.pocketnt.ui.components.WinUiPrimaryButton
import com.example.pocketnt.ui.components.WinUiSecondaryButton
import com.example.pocketnt.ui.components.WinUiStatusPill
import com.example.pocketnt.ui.components.WinUiStepIndicator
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
    onImportTar: () -> Unit,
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

    val currentStepIndex = when (state.setupPage) {
        SetupPage.LANGUAGE -> 0
        SetupPage.AGREE -> 1
        SetupPage.GET -> 2
        SetupPage.WORK -> 3
        SetupPage.READY -> 4
    }

    WinUiMicaBackground(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top OOBE Header with Win11 badge, step pills, and app language toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.28f)),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_start_panes),
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.ink
                        )
                        WinUiStepIndicator(
                            totalSteps = 5,
                            currentStep = currentStepIndex,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                }

                TextButton(
                    onClick = onAppLanguageDialog,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("setup_app_language_button")
                ) {
                    Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.ink)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.language_name), color = colors.ink)
                }
            }

            Spacer(Modifier.height(12.dp))

            // Main scrollable WinUI OOBE surface card with smooth step transition
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = state.setupPage,
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        val slideIn = slideInHorizontally(animationSpec = tween(240)) { w ->
                            if (forward) w / 6 else -w / 6
                        } + fadeIn(animationSpec = tween(220))
                        val slideOut = slideOutHorizontally(animationSpec = tween(180)) { w ->
                            if (forward) -w / 8 else w / 8
                        } + fadeOut(animationSpec = tween(160))
                        slideIn togetherWith slideOut
                    },
                    label = "setup_oobe_transition"
                ) { page ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        WinUiCard(
                            cornerRadius = 12.dp,
                            padding = PaddingValues(24.dp),
                            elevated = false
                        ) {
                            when (page) {
                                SetupPage.LANGUAGE -> {
                                    Text(
                                        text = stringResource(
                                            if (state.setupCanGoBackToDesktop) R.string.again_title
                                            else R.string.language_title
                                        ),
                                        style = MaterialTheme.typography.displaySmall,
                                        color = colors.ink
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = stringResource(
                                            if (state.setupCanGoBackToDesktop) R.string.again_about
                                            else R.string.language_about
                                        ),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.faint
                                    )

                                    if (state.unfitReason != null) {
                                        Spacer(Modifier.height(14.dp))
                                        WinUiCard(warning = true, cornerRadius = 8.dp) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Default.Warning, contentDescription = null, tint = colors.warning)
                                                Text(state.unfitReason, color = colors.warning, style = MaterialTheme.typography.bodyMedium)
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(18.dp))
                                    WinUiSecondaryButton(
                                        onClick = onSelectLanguageDialog,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("windows_language_picker_button")
                                    ) {
                                        Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.accent)
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = "${state.selectedImage.name}  ·  ${state.selectedImage.version}",
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.get_change))
                                    }

                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = stringResource(R.string.language_note),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.faint
                                    )

                                    Spacer(Modifier.height(22.dp))
                                    HorizontalDivider(color = colors.barRule)
                                    Spacer(Modifier.height(16.dp))

                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        WinUiPrimaryButton(
                                            onClick = { onNextPage(SetupPage.AGREE) },
                                            modifier = Modifier.testTag("setup_language_continue_button")
                                        ) {
                                            Text(stringResource(R.string.next))
                                        }
                                        if (state.setupCanGoBackToDesktop) {
                                            WinUiSecondaryButton(onClick = { onBack() }) {
                                                Text(stringResource(R.string.again_back))
                                            }
                                        } else {
                                            WinUiSecondaryButton(
                                                onClick = onOpenDesktop,
                                                modifier = Modifier.testTag("setup_preview_desktop_button")
                                            ) {
                                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Open shell")
                                            }
                                            TextButton(
                                                onClick = onOpenHelp,
                                                shape = RoundedCornerShape(6.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text(stringResource(R.string.help))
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
                                    Spacer(Modifier.height(14.dp))
                                    val needed = WindowsImage.ROOT_BYTES +
                                        if (state.localImageUri != null) 0L
                                        else (state.selectedImage.size - state.partialDownloadBytes).coerceAtLeast(0L)
                                    val lacksSpace = needed > state.freeStorageBytes

                                    WinUiCard(
                                        warning = lacksSpace,
                                        cornerRadius = 8.dp,
                                        elevated = !lacksSpace
                                    ) {
                                        Text(
                                            text = stringResource(R.string.agree_windows),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = colors.ink
                                        )
                                        Spacer(Modifier.height(8.dp))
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

                                    Spacer(Modifier.height(12.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(colors.subtleFill)
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = state.termsAccepted,
                                            onCheckedChange = {
                                                onTermsChanged(it)
                                                if (it) showTermsWarning = false
                                            },
                                            colors = CheckboxDefaults.colors(
                                                checkedColor = colors.accent,
                                                checkmarkColor = colors.onAccent
                                            ),
                                            modifier = Modifier.testTag("setup_terms_checkbox")
                                        )
                                        Text(
                                            text = stringResource(R.string.agree_box),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.ink,
                                            modifier = Modifier.padding(start = 6.dp)
                                        )
                                    }

                                    if (showTermsWarning) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = stringResource(R.string.agree_first),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.warning
                                        )
                                    }

                                    Spacer(Modifier.height(20.dp))
                                    HorizontalDivider(color = colors.barRule)
                                    Spacer(Modifier.height(16.dp))

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        WinUiPrimaryButton(
                                            onClick = {
                                                if (!state.termsAccepted) showTermsWarning = true
                                                else onNextPage(SetupPage.GET)
                                            },
                                            modifier = Modifier.testTag("setup_agree_continue_button")
                                        ) {
                                            Text(stringResource(R.string.next))
                                        }
                                        WinUiSecondaryButton(onClick = { onOpenUrl(UpdatesChecker.TERMS_URL) }) {
                                            Text(stringResource(R.string.agree_read))
                                        }
                                        TextButton(
                                            onClick = { onBack() },
                                            shape = RoundedCornerShape(6.dp),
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
                                    Spacer(Modifier.height(6.dp))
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
                                        Spacer(Modifier.height(12.dp))
                                        WinUiCard(warning = true, cornerRadius = 8.dp) {
                                            Text(
                                                text = state.setupProblem,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.warning
                                            )
                                            Spacer(Modifier.height(8.dp))
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                if (state.setupProblemIsSpace) {
                                                    WinUiSecondaryButton(
                                                        onClick = {
                                                            context.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
                                                        }
                                                    ) {
                                                        Text(stringResource(R.string.error_space_button))
                                                    }
                                                }
                                                TextButton(
                                                    onClick = onOpenReport,
                                                    shape = RoundedCornerShape(6.dp),
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Text(stringResource(R.string.help_report))
                                                }
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(16.dp))
                                    // Primary download / local image card
                                    WinUiCard(elevated = true, cornerRadius = 8.dp) {
                                        val local = state.localImageUri
                                        when {
                                            local != null -> {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(
                                                        stringResource(R.string.get_here),
                                                        style = MaterialTheme.typography.titleMedium,
                                                        color = colors.ink,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    WinUiStatusPill(
                                                        label = "ESD ready",
                                                        dotColor = colors.success,
                                                        containerColor = colors.successContainer,
                                                        textColor = colors.success
                                                    )
                                                }
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    stringResource(R.string.get_here_about, WindowsImage.FOLDER, WindowsImage.formatGb(state.selectedImage.size)),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colors.faint
                                                )
                                                Spacer(Modifier.height(12.dp))
                                                WinUiPrimaryButton(
                                                    onClick = { onStartDownload(true) },
                                                    modifier = Modifier.testTag("setup_install_local_button")
                                                ) {
                                                    Text(stringResource(R.string.get_here_button))
                                                }
                                            }
                                            state.partialDownloadBytes > 0L -> {
                                                Text(stringResource(R.string.get_download), style = MaterialTheme.typography.titleMedium, color = colors.ink)
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    stringResource(
                                                        R.string.get_part_about,
                                                        WindowsImage.formatGb(state.partialDownloadBytes),
                                                        WindowsImage.formatGb(state.selectedImage.size)
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colors.faint
                                                )
                                                Spacer(Modifier.height(12.dp))
                                                WinUiPrimaryButton(
                                                    onClick = { onStartDownload(false) },
                                                    modifier = Modifier.testTag("setup_resume_button")
                                                ) {
                                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(stringResource(R.string.get_part_button))
                                                }
                                            }
                                            else -> {
                                                Text(stringResource(R.string.get_download), style = MaterialTheme.typography.titleMedium, color = colors.ink)
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    stringResource(R.string.get_download_about, WindowsImage.formatGb(state.selectedImage.size)),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colors.faint
                                                )
                                                Spacer(Modifier.height(12.dp))
                                                WinUiPrimaryButton(
                                                    onClick = { onStartDownload(false) },
                                                    modifier = Modifier.testTag("setup_download_button")
                                                ) {
                                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(stringResource(R.string.get_download_button))
                                                }
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(10.dp))
                                    // Bring own ESD card
                                    WinUiCard(elevated = true, cornerRadius = 8.dp) {
                                        Text(stringResource(R.string.get_own), style = MaterialTheme.typography.titleMedium, color = colors.ink)
                                        Spacer(Modifier.height(4.dp))
                                        Text(stringResource(R.string.get_own_about), style = MaterialTheme.typography.bodySmall, color = colors.faint)
                                        Spacer(Modifier.height(12.dp))
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            WinUiPrimaryButton(
                                                onClick = onPickEsdFile,
                                                modifier = Modifier.testTag("setup_choose_esd_button")
                                            ) {
                                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text(stringResource(R.string.get_own_button))
                                            }
                                            WinUiSecondaryButton(
                                                onClick = {
                                                    val cm = context.getSystemService(ClipboardManager::class.java)
                                                    cm?.setPrimaryClip(ClipData.newRawUri("Windows", Uri.parse(state.selectedImage.url)))
                                                    onToast(context.getString(R.string.link_copied))
                                                }
                                            ) {
                                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text(stringResource(R.string.get_own_link))
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(16.dp))
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(
                                            onClick = { onNextPage(SetupPage.LANGUAGE) },
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text(stringResource(R.string.get_change))
                                        }
                                        if (state.hasImportTar) {
                                            WinUiSecondaryButton(
                                                onClick = onImportTar,
                                                modifier = Modifier.testTag("setup_import_tar_button")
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
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = stringResource(R.string.work_about),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.faint
                                    )

                                    Spacer(Modifier.height(16.dp))
                                    WinUiCard(elevated = true, cornerRadius = 8.dp) {
                                        val stepLabels = listOf(
                                            stringResource(R.string.work_download),
                                            stringResource(R.string.work_check),
                                            stringResource(R.string.work_install)
                                        )
                                        stepLabels.forEachIndexed { idx, label ->
                                            val done = idx < state.setupStepIndex
                                            val current = idx == state.setupStepIndex
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = label,
                                                    color = if (done || current) colors.ink else colors.faint,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal
                                                )
                                                val trail = when {
                                                    done -> "100%"
                                                    current -> state.setupAmountText + if (idx == 0) state.setupSpeedText else ""
                                                    else -> ""
                                                }
                                                Text(trail, color = colors.faint, fontSize = 12.sp)
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            LinearProgressIndicator(
                                                progress = {
                                                    when {
                                                        done -> 1f
                                                        current -> state.setupProgress
                                                        else -> 0f
                                                    }
                                                },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(6.dp)
                                                    .clip(RoundedCornerShape(3.dp)),
                                                color = if (done) colors.success else colors.accent,
                                                trackColor = colors.subtleFill,
                                                strokeCap = StrokeCap.Round
                                            )
                                            if (idx < stepLabels.lastIndex) Spacer(Modifier.height(16.dp))
                                        }

                                        if (!state.setupNetworkWarning.isNullOrBlank()) {
                                            Spacer(Modifier.height(12.dp))
                                            Text(state.setupNetworkWarning, color = colors.warning, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }

                                    Spacer(Modifier.height(18.dp))
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        WinUiSecondaryButton(
                                            onClick = onCancelWork,
                                            modifier = Modifier.testTag("setup_pause_button")
                                        ) {
                                            Text(stringResource(R.string.work_pause))
                                        }
                                        if (!state.setupNetworkWarning.isNullOrBlank()) {
                                            WinUiPrimaryButton(onClick = onRetryNetwork) {
                                                Text(stringResource(R.string.net_retry))
                                            }
                                        }
                                    }
                                }

                                SetupPage.READY -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = colors.successContainer,
                                            modifier = Modifier.size(44.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Default.CheckCircle,
                                                    contentDescription = null,
                                                    tint = colors.success,
                                                    modifier = Modifier.size(26.dp)
                                                )
                                            }
                                        }
                                        Column {
                                            Text(
                                                text = stringResource(R.string.ready_title),
                                                style = MaterialTheme.typography.displaySmall,
                                                color = colors.ink
                                            )
                                            Text(
                                                text = stringResource(R.string.ready_about),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.faint
                                            )
                                        }
                                    }

                                    Spacer(Modifier.height(16.dp))
                                    WinUiCard(elevated = true, cornerRadius = 8.dp) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            ReadyHintRow("1", stringResource(R.string.ready_tap))
                                            ReadyHintRow("2", stringResource(R.string.ready_scroll))
                                            ReadyHintRow("3", stringResource(R.string.ready_bar))
                                        }
                                    }

                                    if (state.setupKeptUri != null) {
                                        Spacer(Modifier.height(10.dp))
                                        WinUiCard(elevated = true, cornerRadius = 8.dp) {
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
                                            WinUiSecondaryButton(onClick = onDeleteKept) {
                                                Text(stringResource(R.string.ready_delete))
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(20.dp))
                                    WinUiPrimaryButton(
                                        onClick = onOpenDesktop,
                                        modifier = Modifier.testTag("setup_open_desktop_button")
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(R.string.ready_open))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadyHintRow(index: String, text: String) {
    val colors = LocalPocketNtColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = colors.accent.copy(alpha = 0.14f),
            modifier = Modifier.size(24.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = index,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.accent
                )
            }
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.ink)
    }
}
