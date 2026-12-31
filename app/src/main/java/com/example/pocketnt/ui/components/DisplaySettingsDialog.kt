package com.example.pocketnt.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.pocketnt.R
import com.example.pocketnt.data.DisplaySettings
import com.example.pocketnt.data.GpuStatus
import com.example.pocketnt.ui.theme.LocalPocketNtColors
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DisplaySettingsDialog(
    initial: DisplaySettings,
    gpuStatus: GpuStatus,
    gpuDisabledByUser: Boolean,
    onDismiss: () -> Unit,
    onApply: (DisplaySettings) -> Unit
) {
    val colors = LocalPocketNtColors.current
    var scalePercent by remember { mutableIntStateOf(initial.scalePercent) }
    var resScale by remember { mutableIntStateOf(initial.renderResScale) }
    var customW by remember { mutableStateOf(initial.customWidth.toString()) }
    var customH by remember { mutableStateOf(initial.customHeight.toString()) }
    var orientation by remember { mutableIntStateOf(initial.orientationMode) }
    var shapeIdx by remember { mutableIntStateOf(initial.shapeIndex) }
    var themeMode by remember { mutableIntStateOf(initial.themeMode) }
    var smoothZoom by remember { mutableStateOf(initial.smoothZoom) }
    var stretch by remember { mutableStateOf(initial.stretch) }
    var pinchZoom by remember { mutableStateOf(initial.pinchZoom) }
    var stayClear by remember { mutableStateOf(initial.stayClearOfCutouts) }
    var externalAuto by remember { mutableStateOf(initial.externalAuto) }
    var externalFill by remember { mutableStateOf(initial.externalFill) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.cardElevated,
        titleContentColor = colors.ink,
        textContentColor = colors.ink,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        title = { Text(stringResource(R.string.bar_display), fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val dpi = if (scalePercent == 0) 96 else (96f * scalePercent / 100f).roundToInt().coerceIn(96, 480)
                Text(
                    text = if (scalePercent == 0) {
                        stringResource(R.string.display_scale_auto_value, 100, dpi)
                    } else {
                        stringResource(R.string.display_scale_custom_value, scalePercent, dpi)
                    },
                    fontWeight = FontWeight.SemiBold,
                    color = colors.ink
                )
                Slider(
                    value = if (scalePercent == 0) 100f else scalePercent.toFloat(),
                    onValueChange = {
                        val stepped = ((it / 5f).roundToInt() * 5).coerceIn(100, 300)
                        scalePercent = stepped
                    },
                    valueRange = 100f..300f
                )
                Text(stringResource(R.string.display_presets), style = MaterialTheme.typography.bodySmall, color = colors.faint)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DisplaySettings.SCALE_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = scalePercent == preset,
                            onClick = { scalePercent = preset },
                            label = { Text(if (preset == 0) stringResource(R.string.display_auto) else "$preset%") }
                        )
                    }
                }

                HorizontalDivider(color = colors.barRule)
                Text(stringResource(R.string.display_lies), fontWeight = FontWeight.SemiBold, color = colors.ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        R.string.display_landscape,
                        R.string.display_upright,
                        R.string.display_turn
                    ).forEachIndexed { idx, resId ->
                        FilterChip(
                            selected = orientation == idx,
                            onClick = { orientation = idx },
                            label = { Text(stringResource(resId)) }
                        )
                    }
                }

                Text(stringResource(R.string.display_shape), fontWeight = FontWeight.SemiBold, color = colors.ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DisplaySettings.SHAPES.forEachIndexed { idx, pair ->
                        FilterChip(
                            selected = shapeIdx == idx,
                            onClick = { shapeIdx = idx },
                            label = {
                                Text(if (idx == 0) stringResource(R.string.shape_screen) else "${pair.first}:${pair.second}")
                            }
                        )
                    }
                }

                Text(stringResource(R.string.display_theme), fontWeight = FontWeight.SemiBold, color = colors.ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        R.string.theme_android,
                        R.string.theme_light,
                        R.string.theme_dark
                    ).forEachIndexed { idx, resId ->
                        FilterChip(
                            selected = themeMode == idx,
                            onClick = { themeMode = idx },
                            label = { Text(stringResource(resId)) }
                        )
                    }
                }

                HorizontalDivider(color = colors.barRule)
                Text(stringResource(R.string.display_res_custom), fontWeight = FontWeight.SemiBold, color = colors.ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DisplaySettings.RES_PRESETS.forEach { rp ->
                        FilterChip(
                            selected = resScale == rp,
                            onClick = { resScale = rp },
                            label = {
                                Text(
                                    when (rp) {
                                        100 -> stringResource(R.string.display_res_native)
                                        0 -> stringResource(R.string.display_res_custom)
                                        else -> "$rp%"
                                    }
                                )
                            }
                        )
                    }
                }
                if (resScale == 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customW,
                            onValueChange = { customW = it.filter(Char::isDigit) },
                            label = { Text("Width") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = customH,
                            onValueChange = { customH = it.filter(Char::isDigit) },
                            label = { Text("Height") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                HorizontalDivider(color = colors.barRule)
                ToggleLine(stringResource(R.string.display_smooth_zoom), smoothZoom) { smoothZoom = it }
                ToggleLine(stringResource(R.string.display_stretch), stretch) { stretch = it }
                ToggleLine(stringResource(R.string.display_zoom), pinchZoom) { pinchZoom = it }
                ToggleLine(stringResource(R.string.display_clear), stayClear) { stayClear = it }
                ToggleLine(stringResource(R.string.display_external_auto), externalAuto) { externalAuto = it }
                ToggleLine(stringResource(R.string.display_external_fill), externalFill) { externalFill = it }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (gpuDisabledByUser || !gpuStatus.supported) {
                        stringResource(R.string.display_no_gpu)
                    } else {
                        stringResource(R.string.display_gpu, gpuStatus.name)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.faint
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onApply(
                        DisplaySettings(
                            scalePercent = scalePercent,
                            renderResScale = resScale,
                            customWidth = customW.toIntOrNull()?.coerceIn(320, 4096) ?: initial.customWidth,
                            customHeight = customH.toIntOrNull()?.coerceIn(240, 4096) ?: initial.customHeight,
                            smoothZoom = smoothZoom,
                            stretch = stretch,
                            pinchZoom = pinchZoom,
                            stayClearOfCutouts = stayClear,
                            orientationMode = orientation,
                            shapeIndex = shapeIdx,
                            themeMode = themeMode,
                            typingHeightPercent = initial.typingHeightPercent,
                            externalAuto = externalAuto,
                            externalFill = externalFill
                        )
                    )
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.display_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun ToggleLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
