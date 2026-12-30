package com.example.pocketnt.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.back)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
        ) {
            if (state.installedApps.isNotEmpty()) {
                OutlinedTextField(
                    value = state.appsSearchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = { Text(stringResource(R.string.apps_search)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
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
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            painter = painterResource(R.drawable.ic_start_panes),
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.apps_none),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.ink,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = onOpenDesktop,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.onAccent
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("apps_open_desktop_button")
                        ) {
                            Text(stringResource(R.string.ready_open))
                        }
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.weight(1f)) {
                    val columns = (maxWidth.value / 84f).toInt().coerceIn(3, 7)
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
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
                                    Row(modifier = Modifier.fillMaxWidth()) {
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

            HorizontalDivider(color = colors.barRule)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = androidx.compose.ui.graphics.Color.Transparent,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onOpenDesktop)
                        .testTag("apps_footer_desktop_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.DesktopWindows,
                            contentDescription = null,
                            tint = colors.ink,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.apps_desktop),
                            color = colors.ink,
                            style = MaterialTheme.typography.bodyMedium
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

@Composable
private fun SectionHeader(title: String, large: Boolean) {
    val colors = LocalPocketNtColors.current
    Text(
        text = title,
        style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = colors.ink,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = if (large) 12.dp else 6.dp)
    )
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
            .heightIn(min = 84.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppBitmapIcon(app, 36)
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
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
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
