package com.example.pocketnt.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pocketnt.R
import com.example.pocketnt.data.WindowsAppEntry
import com.example.pocketnt.ui.PocketNtUiState
import com.example.pocketnt.ui.components.WinUiCard
import com.example.pocketnt.ui.components.WinUiMicaBackground
import com.example.pocketnt.ui.components.WinUiPrimaryButton
import com.example.pocketnt.ui.theme.LocalPocketNtColors
import java.text.Normalizer
import java.util.Locale

@Composable
fun AppsScreen(
    state: PocketNtUiState,
    onSearchChanged: (String) -> Unit,
    onLaunchApp: (WindowsAppEntry) -> Unit,
    onOpenDesktop: () -> Unit,
    onPowerOff: () -> Unit
) {
    val colors = LocalPocketNtColors.current
    BackHandler { onOpenDesktop() }

    val query = state.appsSearchQuery.trim().lowercase(Locale.ROOT)
    val filtered = remember(state.installedApps, query) {
        if (query.isEmpty()) state.installedApps
        else state.installedApps.filter { app ->
            val file = app.target.substringAfterLast('\\')
            ("${app.name} $file").lowercase(Locale.ROOT).contains(query)
        }
    }
    val pinned = remember(state.installedApps) {
        state.installedApps.filter { it.pinnedOrder > 0 }.sortedBy { it.pinnedOrder }
    }
    val grouped = remember(state.installedApps) {
        state.installedApps.groupBy { firstLetter(it.name) }.toSortedMap()
    }

    WinUiMicaBackground(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                shape = RoundedCornerShape(14.dp),
                color = colors.card,
                border = BorderStroke(1.dp, colors.cardBorder)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Windows 11 Start Menu search bar
                    if (state.installedApps.isNotEmpty()) {
                        OutlinedTextField(
                            value = state.appsSearchQuery,
                            onValueChange = onSearchChanged,
                            placeholder = {
                                Text(
                                    stringResource(R.string.apps_search),
                                    color = colors.faint,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Search,
                                    contentDescription = null,
                                    tint = colors.accent
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(22.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = colors.cardElevated,
                                unfocusedContainerColor = colors.cardElevated.copy(alpha = 0.78f),
                                focusedBorderColor = colors.accent,
                                unfocusedBorderColor = colors.cardBorder,
                                focusedTextColor = colors.ink,
                                unfocusedTextColor = colors.ink
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp)
                                .testTag("apps_search_input")
                        )
                    }

                    if (state.installedApps.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            WinUiCard(
                                elevated = true,
                                cornerRadius = 12.dp,
                                padding = PaddingValues(28.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = colors.accent.copy(alpha = 0.14f),
                                        modifier = Modifier.size(64.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_start_panes),
                                                contentDescription = null,
                                                tint = colors.accent,
                                                modifier = Modifier.size(34.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(16.dp))
                                    Text(
                                        text = stringResource(R.string.apps_none),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.ink,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(Modifier.height(20.dp))
                                    WinUiPrimaryButton(
                                        onClick = onOpenDesktop,
                                        modifier = Modifier.testTag("apps_open_desktop_button")
                                    ) {
                                        Text(stringResource(R.string.ready_open))
                                    }
                                }
                            }
                        }
                    } else {
                        BoxWithConstraints(modifier = Modifier.weight(1f)) {
                            val columns = (maxWidth.value / 88f).toInt().coerceIn(3, 6)
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (query.isNotEmpty()) {
                                    items(filtered, key = { it.path }) { entry ->
                                        AppListRow(entry, onClick = { onLaunchApp(entry) })
                                    }
                                } else {
                                    if (pinned.isNotEmpty()) {
                                        item {
                                            SectionHeader(stringResource(R.string.apps_pinned), large = true)
                                        }
                                        items(pinned.chunked(columns)) { rowApps ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                rowApps.forEach { app ->
                                                    AppGridCell(
                                                        app = app,
                                                        modifier = Modifier.weight(1f),
                                                        onClick = { onLaunchApp(app) }
                                                    )
                                                }
                                                repeat(columns - rowApps.size) {
                                                    Spacer(Modifier.weight(1f))
                                                }
                                            }
                                        }
                                        item {
                                            HorizontalDivider(
                                                color = colors.barRule,
                                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp)
                                            )
                                        }
                                    }
                                    item {
                                        SectionHeader(stringResource(R.string.apps_all), large = true)
                                    }
                                    grouped.forEach { (letter, entries) ->
                                        item(key = "hdr_$letter") {
                                            SectionHeader(letter, large = false)
                                        }
                                        items(entries, key = { "app_${it.path}" }) { entry ->
                                            AppListRow(entry, onClick = { onLaunchApp(entry) })
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Translucent Start Menu bottom bar
                    HorizontalDivider(color = colors.barRule)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.subtleFill)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = colors.cardElevated.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, colors.cardBorder),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onOpenDesktop)
                                .testTag("apps_footer_desktop_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.DesktopWindows,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.apps_desktop),
                                    color = colors.ink,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        if (state.sessionRunning) {
                            IconButton(
                                onClick = onPowerOff,
                                modifier = Modifier.testTag("apps_power_off_button")
                            ) {
                                Icon(
                                    Icons.Default.PowerSettingsNew,
                                    contentDescription = stringResource(R.string.turn_off),
                                    tint = colors.ink
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, large: Boolean) {
    val colors = LocalPocketNtColors.current
    if (large) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.ink,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
        )
    } else {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = colors.accent.copy(alpha = 0.12f),
            modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = colors.accent,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun AppGridCell(
    app: WindowsAppEntry,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = LocalPocketNtColors.current
    Column(
        modifier = modifier
            .heightIn(min = 86.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color.Transparent,
            modifier = Modifier.size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                AppBitmapIcon(app, 36)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = app.name,
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AppListRow(
    app: WindowsAppEntry,
    onClick: () -> Unit
) {
    val colors = LocalPocketNtColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppBitmapIcon(app, 28)
        Spacer(Modifier.width(14.dp))
        Text(
            text = app.name,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun AppBitmapIcon(app: WindowsAppEntry, sizeDp: Int) {
    if (app.icon != null) {
        Image(
            bitmap = app.icon.asImageBitmap(),
            contentDescription = app.name,
            modifier = Modifier.size(sizeDp.dp)
        )
    } else {
        Image(
            painter = painterResource(R.mipmap.ic_launcher),
            contentDescription = app.name,
            modifier = Modifier.size(sizeDp.dp)
        )
    }
}

private fun firstLetter(name: String): String {
    val s = Normalizer.normalize(name.trim(), Normalizer.Form.NFD).uppercase(Locale.ROOT)
    return if (s.isNotEmpty() && s[0] in 'A'..'Z') s.substring(0, 1) else "#"
}
