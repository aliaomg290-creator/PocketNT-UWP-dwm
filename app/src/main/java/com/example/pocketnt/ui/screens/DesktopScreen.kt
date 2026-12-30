package com.example.pocketnt.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.SettingsApplications
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pocketnt.R
import com.example.pocketnt.data.PreferencesRepository
import com.example.pocketnt.ui.ActiveDialog
import com.example.pocketnt.ui.PocketNtUiState
import com.example.pocketnt.ui.components.SoftKeysOverlay
import com.example.pocketnt.ui.theme.LocalPocketNtColors
import com.example.pocketnt.ui.theme.StartNavy
import com.example.pocketnt.ui.theme.StartNavyDeep
import com.example.pocketnt.ui.theme.StartNavyTop
import com.example.pocketnt.ui.theme.TileAwake
import com.example.pocketnt.ui.theme.TileDisplay
import com.example.pocketnt.ui.theme.TileExternal
import com.example.pocketnt.ui.theme.TileHelp
import com.example.pocketnt.ui.theme.TileKeyboard
import com.example.pocketnt.ui.theme.TileMouse
import com.example.pocketnt.ui.theme.TilePrograms
import com.example.pocketnt.ui.theme.TileStartApps

@Composable
fun DesktopScreen(
    state: PocketNtUiState,
    prefs: PreferencesRepository,
    onToggleMenu: (Boolean) -> Unit,
    onToggleSession: () -> Unit,
    onToggleKeyboard: () -> Unit,
    onCloseKeyboard: () -> Unit,
    onToggleMouseMode: () -> Unit,
    onToggleMouseDock: () -> Unit,
    onPointerSizeChanged: (Int) -> Unit,
    onToggleMouseCapture: () -> Unit,
    onToggleAwake: () -> Unit,
    onToggleKeyboardButton: () -> Unit,
    onToggleBackKeyboard: () -> Unit,
    onToggleStartListed: () -> Unit,
    onPinStartShortcut: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenDialog: (ActiveDialog) -> Unit,
    onOpenReinstall: () -> Unit,
    onToggleExternal: () -> Unit,
    onCloseStarCard: () -> Unit,
    onGiveStar: () -> Unit,
    onMarkStarGiven: () -> Unit,
    onToast: (String) -> Unit
) {
    val colors = LocalPocketNtColors.current

    BackHandler(enabled = state.menuOpen || state.softKeyboardOpen) {
        when {
            state.menuOpen -> onToggleMenu(false)
            state.softKeyboardOpen -> onCloseKeyboard()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(listOf(StartNavyTop, StartNavy, StartNavyDeep))
            )
    ) {
        // Desktop host workspace
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = colors.back.copy(alpha = 0.94f),
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_start_panes),
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(36.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineSmall,
                                color = colors.ink
                            )
                            Text(
                                text = stringResource(R.string.about_build, stringResource(R.string.about_version, state.versionName), state.versionCode),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.faint
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (state.sessionRunning) TilePrograms.copy(alpha = 0.16f)
                            else colors.card
                        ) {
                            Text(
                                text = if (state.sessionRunning) "Running" else "Standby",
                                color = if (state.sessionRunning) TilePrograms else colors.faint,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = colors.barRule)

                    StatusMetricRow("Windows 11", if (state.isWindowsInstalled) "${state.selectedImage.version} · ${state.selectedImage.name}" else "Not installed yet")
                    StatusMetricRow("Native NT kernel", if (state.hasNativeKernel) "libpocketnt.so ready" else "Not bundled in Compose build")
                    StatusMetricRow("Graphics", if (state.gpuDisabledByUser) "Disabled by user (WARP)" else state.gpuStatus.name)
                    StatusMetricRow(
                        "Display",
                        if (state.displaySettings.scalePercent == 0) "Auto scale"
                        else "${state.displaySettings.scalePercent}% scale"
                    )

                    if (!state.hasNativeKernel) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.warning.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "The C++ user-mode NT kernel (libpocketnt.so) requires the Android NDK to build and is not bundled here. Setup, Start Menu, Display Settings, Programs catalog, Windows Features, Cleanup, Updates, and Diagnostics are fully functional.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.warning,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onToggleSession,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.onAccent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("desktop_power_button")
                        ) {
                            Icon(
                                if (state.sessionRunning) Icons.Default.PowerSettingsNew else Icons.Default.PlayArrow,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.sessionRunning) stringResource(R.string.turn_off) else "Start Windows")
                        }
                        OutlinedButton(
                            onClick = { onToggleMenu(true) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("desktop_open_menu_button")
                        ) {
                            Icon(Icons.Default.Menu, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Menu")
                        }
                    }

                    if (!state.isWindowsInstalled) {
                        TextButton(
                            onClick = onOpenReinstall,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .align(Alignment.End)
                                .testTag("desktop_open_setup_button")
                        ) {
                            Text("Open Windows setup wizard")
                        }
                    }
                }
            }
        }

        // Bottom simulated taskbar strip
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .background(Color(0xD9101828))
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(
                onClick = onOpenApps,
                modifier = Modifier.testTag("taskbar_start_button")
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_start_panes),
                    contentDescription = stringResource(R.string.apps_title),
                    tint = Color(0xFF4CC2FF),
                    modifier = Modifier.size(24.dp)
                )
            }
            if (state.keyboardButtonShown) {
                IconButton(onClick = onToggleKeyboard) {
                    Icon(Icons.Default.Keyboard, contentDescription = stringResource(R.string.bar_keyboard), tint = Color.White)
                }
            }
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = { onToggleMenu(!state.menuOpen) },
                modifier = Modifier.testTag("taskbar_menu_button")
            ) {
                Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.bar_handle), tint = Color.White)
            }
        }

        // Floating grip handle on the right edge
        if (!state.menuOpen) {
            Surface(
                shape = RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp),
                color = colors.bar.copy(alpha = 0.92f),
                tonalElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(width = 48.dp, height = 64.dp)
                    .clickable { onToggleMenu(true) }
                    .testTag("desktop_grip_handle")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.bar_handle), tint = colors.ink)
                }
            }
        }

        // Floating Mouse Dock overlay
        AnimatedVisibility(
            visible = state.mouseDockOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(start = 16.dp, bottom = 68.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.bar.copy(alpha = 0.95f),
                tonalElevation = 6.dp,
                modifier = Modifier
                    .border(1.dp, colors.barLine, RoundedCornerShape(16.dp))
                    .width(260.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.mouse_dock), fontWeight = FontWeight.SemiBold, color = colors.ink, modifier = Modifier.weight(1f))
                        IconButton(onClick = onToggleMouseDock) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = colors.faint)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onToast("Left click sent") },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.mouse_left)) }
                        OutlinedButton(
                            onClick = { onToast("Right click sent") },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.mouse_right)) }
                    }
                    Text(
                        stringResource(R.string.pointer_size, state.pointerSizePercent),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.faint
                    )
                    Slider(
                        value = state.pointerSizePercent.toFloat(),
                        onValueChange = { onPointerSizeChanged(it.toInt()) },
                        valueRange = 75f..200f
                    )
                }
            }
        }

        // Offline Oh My Term WebView Keyboard Overlay
        if (state.softKeyboardOpen) {
            SoftKeysOverlay(
                prefs = prefs,
                onClose = onCloseKeyboard,
                onKeyPress = { vk, _ -> onToast("Key VK=0x${vk.toString(16)}") },
                onTextCommit = { txt -> onToast("Input: $txt") }
            )
        }

        // Scrim when menu open
        AnimatedVisibility(
            visible = state.menuOpen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable { onToggleMenu(false) }
            )
        }

        // Slide-out Control Bar
        AnimatedVisibility(
            visible = state.menuOpen,
            enter = slideInHorizontally(initialOffsetX = { it }),
            exit = slideOutHorizontally(targetOffsetX = { it }),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = 360.dp)
                    .fillMaxWidth(0.88f),
                color = colors.bar,
                tonalElevation = 10.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.ink,
                            modifier = Modifier.weight(1f).padding(start = 6.dp)
                        )
                        IconButton(
                            onClick = { onToggleMenu(false) },
                            modifier = Modifier.testTag("menu_close_button")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = colors.ink)
                        }
                    }

                    // Update banner card
                    if (state.latestKnownVersion != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.accent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenDialog(ActiveDialog.UPDATE) }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = colors.onAccent)
                                Text(
                                    text = stringResource(R.string.update_title, state.latestKnownVersion),
                                    color = colors.onAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Star card
                    if (state.showStarCard) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.starCard,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Star, contentDescription = null, tint = colors.star)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.star_title), fontWeight = FontWeight.Bold, color = colors.ink, modifier = Modifier.weight(1f))
                                    IconButton(onClick = onCloseStarCard) {
                                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = colors.faint)
                                    }
                                }
                                Text(stringResource(R.string.star_why), style = MaterialTheme.typography.bodySmall, color = colors.faint)
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = onGiveStar,
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.star, contentColor = colors.starInk),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text(stringResource(R.string.star_give), fontWeight = FontWeight.Bold)
                                }
                                TextButton(
                                    onClick = onMarkStarGiven,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text(stringResource(R.string.star_given), color = colors.ink)
                                }
                            }
                        }
                    }

                    // Colored Quick Action Tiles (2 per row)
                    TileRow(
                        left = TileData(stringResource(R.string.bar_programs), Icons.Default.Download, TilePrograms, "menu_programs_tile") {
                            onOpenDialog(ActiveDialog.PROGRAMS)
                        },
                        right = TileData(stringResource(R.string.bar_keyboard), Icons.Default.Keyboard, TileKeyboard, "menu_keyboard_tile") {
                            onToggleKeyboard()
                        }
                    )
                    TileRow(
                        left = TileData(stringResource(R.string.bar_mouse), Icons.Default.Mouse, TileMouse, "menu_mouse_tile") {
                            onToggleMouseMode()
                        },
                        right = TileData(stringResource(R.string.bar_display), Icons.Default.DisplaySettings, TileDisplay, "menu_display_tile") {
                            onOpenDialog(ActiveDialog.DISPLAY_SETTINGS)
                        }
                    )
                    TileRow(
                        left = TileData(
                            stringResource(if (state.externalDisplayActive) R.string.bar_external_phone else R.string.bar_external),
                            Icons.Default.ScreenShare,
                            TileExternal,
                            "menu_external_tile"
                        ) { onToggleExternal() },
                        right = TileData(stringResource(R.string.bar_awake), Icons.Default.BrightnessHigh, TileAwake, "menu_awake_tile") {
                            onToggleAwake()
                        }
                    )
                    TileRow(
                        left = TileData(stringResource(R.string.apps_title), Icons.Default.Apps, TileStartApps, "menu_start_tile") {
                            onOpenApps()
                        },
                        right = TileData(stringResource(R.string.help), Icons.Default.HelpOutline, TileHelp, "menu_help_tile") {
                            onOpenDialog(ActiveDialog.HELP)
                        }
                    )

                    HorizontalDivider(color = colors.barRule, modifier = Modifier.padding(vertical = 4.dp))

                    // Secondary actions & switches
                    MenuSwitchRow(
                        label = stringResource(R.string.keyboard_button),
                        checked = state.keyboardButtonShown,
                        onToggle = { onToggleKeyboardButton() }
                    )
                    MenuSwitchRow(
                        label = stringResource(R.string.keyboard_back),
                        checked = state.backOpensKeyboard,
                        onToggle = { onToggleBackKeyboard() }
                    )
                    MenuActionRow(Icons.Default.Mouse, stringResource(R.string.mouse_dock)) {
                        onToggleMenu(false)
                        onToggleMouseDock()
                    }
                    MenuActionRow(Icons.Default.Tune, stringResource(R.string.bar_capture)) {
                        onToggleMouseCapture()
                    }
                    MenuActionRow(Icons.Default.Home, stringResource(R.string.bar_start_home)) {
                        onPinStartShortcut()
                    }
                    MenuSwitchRow(
                        label = stringResource(R.string.bar_start_listed),
                        checked = state.startIconListed,
                        onToggle = { onToggleStartListed() }
                    )
                    MenuActionRow(Icons.Default.SettingsApplications, stringResource(R.string.bar_features)) {
                        onOpenDialog(ActiveDialog.FEATURES)
                    }
                    if (state.is32BitMissing || !state.isWindowsInstalled) {
                        MenuActionRow(Icons.Default.Memory, stringResource(R.string.bar_32)) {
                            onOpenDialog(ActiveDialog.PROGRAMS_32)
                        }
                    }
                    if (state.usbDrives.isNotEmpty()) {
                        MenuActionRow(Icons.Default.Usb, stringResource(R.string.bar_usb_optical)) {
                            onOpenDialog(ActiveDialog.USB_OPTICAL)
                        }
                    }
                    MenuActionRow(Icons.Default.Language, stringResource(R.string.language_app)) {
                        onOpenDialog(ActiveDialog.APP_LANGUAGE)
                    }
                    MenuActionRow(Icons.Default.CleaningServices, stringResource(R.string.bar_clean)) {
                        onOpenDialog(ActiveDialog.CLEANUP)
                    }
                    MenuActionRow(Icons.Default.BugReport, stringResource(R.string.bar_log)) {
                        onOpenDialog(ActiveDialog.LOG)
                    }
                    MenuActionRow(Icons.Default.Refresh, stringResource(R.string.bar_again)) {
                        onOpenReinstall()
                    }
                    MenuActionRow(Icons.Default.SystemUpdate, stringResource(R.string.about_updates)) {
                        onOpenDialog(ActiveDialog.UPDATE)
                    }
                    MenuActionRow(
                        icon = Icons.Default.Info,
                        label = "${stringResource(R.string.about)} · ${stringResource(R.string.about_version, state.versionName)}"
                    ) {
                        onOpenDialog(ActiveDialog.ABOUT)
                    }
                    if (state.showStarLine) {
                        MenuActionRow(Icons.Default.Star, stringResource(R.string.star_give)) {
                            onGiveStar()
                        }
                    }
                }
            }
        }
    }
}

private data class TileData(
    val label: String,
    val icon: ImageVector,
    val color: Color,
    val tag: String,
    val onClick: () -> Unit
)

@Composable
private fun TileRow(left: TileData, right: TileData) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuickTile(left, Modifier.weight(1f))
        QuickTile(right, Modifier.weight(1f))
    }
}

@Composable
private fun QuickTile(data: TileData, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = data.onClick)
            .testTag(data.tag),
        shape = RoundedCornerShape(12.dp),
        color = data.color
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(data.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                text = data.label,
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MenuActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val colors = LocalPocketNtColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = colors.ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = colors.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun MenuSwitchRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    val colors = LocalPocketNtColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = colors.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}

@Composable
private fun StatusMetricRow(label: String, value: String) {
    val colors = LocalPocketNtColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.faint)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = colors.ink,
            textAlign = TextAlign.End
        )
    }
}
