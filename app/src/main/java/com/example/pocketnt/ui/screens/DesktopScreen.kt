package com.example.pocketnt.ui.screens

import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewConfiguration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.SettingsApplications
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.pocketnt.R
import com.example.pocketnt.data.PreferencesRepository
import com.example.pocketnt.ui.ActiveDialog
import com.example.pocketnt.ui.PocketNtUiState
import com.example.pocketnt.ui.components.SoftKeysOverlay
import com.example.pocketnt.ui.components.WinUiCard
import com.example.pocketnt.ui.components.WinUiMicaBackground
import com.example.pocketnt.ui.components.WinUiPrimaryButton
import com.example.pocketnt.ui.components.WinUiSecondaryButton
import com.example.pocketnt.ui.components.WinUiStatusPill
import com.example.pocketnt.ui.theme.LocalPocketNtColors
import com.example.pocketnt.ui.theme.TileAwake
import com.example.pocketnt.ui.theme.TileDisplay
import com.example.pocketnt.ui.theme.TileExternal
import com.example.pocketnt.ui.theme.TileHelp
import com.example.pocketnt.ui.theme.TileKeyboard
import com.example.pocketnt.ui.theme.TileMouse
import com.example.pocketnt.ui.theme.TilePrograms
import com.example.pocketnt.ui.theme.TileStartApps
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun DesktopScreen(
    state: PocketNtUiState,
    prefs: PreferencesRepository,
    onToggleMenu: (Boolean) -> Unit,
    onToggleSession: () -> Unit,
    onSurfaceChanged: (Surface?, width: Int, height: Int, densityDpi: Int, edgePx: Int) -> Unit,
    onPointerAtView: (x: Float, y: Float, buttons: Int) -> Unit,
    onPointerDelta: (dx: Int, dy: Int, buttons: Int) -> Unit,
    onWheel: (delta: Int, horizontal: Boolean) -> Unit,
    onDockClick: (buttonMask: Int) -> Unit,
    onSoftKey: (vk: Int, mask: Int) -> Unit,
    onTextCommit: (String) -> Unit,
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
    val density = LocalDensity.current
    val layoutDir = LocalLayoutDirection.current
    val cutout = WindowInsets.displayCutout
    val edgePx = remember(
        state.displaySettings.stayClearOfCutouts,
        cutout,
        density,
        layoutDir
    ) {
        if (state.displaySettings.stayClearOfCutouts) {
            maxOf(
                cutout.getTop(density),
                cutout.getBottom(density),
                cutout.getLeft(density, layoutDir),
                cutout.getRight(density, layoutDir)
            )
        } else 0
    }

    val latestState by rememberUpdatedState(state)
    val latestEdgePx by rememberUpdatedState(edgePx)

    BackHandler(enabled = state.menuOpen || state.softKeyboardOpen || (state.sessionRunning && state.backOpensKeyboard)) {
        when {
            state.menuOpen -> onToggleMenu(false)
            state.softKeyboardOpen -> onCloseKeyboard()
            state.sessionRunning && state.backOpensKeyboard -> onToggleKeyboard()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (state.sessionRunning) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("desktop_surface_view"),
                    factory = { ctx ->
                        val dpi = ctx.resources.displayMetrics.densityDpi
                        val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
                        val handler = Handler(Looper.getMainLooper())

                        var gestureTwoFinger = false
                        var twoFingerMoved = false
                        var twoFingerX = 0f
                        var twoFingerY = 0f
                        var lastX = 0f
                        var lastY = 0f
                        var downX = 0f
                        var downY = 0f
                        var singleMoved = false
                        var longPressed = false
                        var longPressRunnable: Runnable? = null

                        SurfaceView(ctx).apply {
                            isFocusable = true
                            isFocusableInTouchMode = true
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    onSurfaceChanged(holder.surface, width, height, dpi, latestEdgePx)
                                }

                                override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
                                    onSurfaceChanged(holder.surface, w, h, dpi, latestEdgePx)
                                }

                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    onSurfaceChanged(null, 0, 0, dpi, latestEdgePx)
                                }
                            })

                            setOnGenericMotionListener { _, event ->
                                if (event.isFromSource(InputDevice.SOURCE_MOUSE) ||
                                    event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE
                                ) {
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_HOVER_MOVE -> {
                                            onPointerAtView(event.x, event.y, mapMouseButtons(event.buttonState))
                                            return@setOnGenericMotionListener true
                                        }
                                        MotionEvent.ACTION_SCROLL -> {
                                            val v = (event.getAxisValue(MotionEvent.AXIS_VSCROLL) * 120f).roundToInt()
                                            val h = (event.getAxisValue(MotionEvent.AXIS_HSCROLL) * 120f).roundToInt()
                                            if (v != 0) onWheel(v, false)
                                            if (h != 0) onWheel(h, true)
                                            return@setOnGenericMotionListener true
                                        }
                                    }
                                }
                                false
                            }

                            setOnTouchListener { view, event ->
                                if (event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) {
                                    val buttons = when (event.actionMasked) {
                                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> 0
                                        else -> mapMouseButtons(event.buttonState)
                                    }
                                    onPointerAtView(event.x, event.y, buttons)
                                    return@setOnTouchListener true
                                }

                                val trackpad = latestState.mouseMode || latestState.pointerCaptured
                                when (event.actionMasked) {
                                    MotionEvent.ACTION_DOWN -> {
                                        gestureTwoFinger = false
                                        twoFingerMoved = false
                                        singleMoved = false
                                        longPressed = false
                                        downX = event.x
                                        downY = event.y
                                        lastX = event.x
                                        lastY = event.y
                                        longPressRunnable?.let { handler.removeCallbacks(it) }
                                        val r = Runnable {
                                            if (!singleMoved && !gestureTwoFinger) {
                                                longPressed = true
                                                if (trackpad) {
                                                    onDockClick(2)
                                                } else {
                                                    onPointerAtView(downX, downY, 2)
                                                    handler.postDelayed({ onPointerAtView(downX, downY, 0) }, 40)
                                                }
                                            }
                                        }
                                        longPressRunnable = r
                                        handler.postDelayed(r, 460L)
                                        if (!trackpad) {
                                            onPointerAtView(event.x, event.y, 1)
                                        }
                                    }
                                    MotionEvent.ACTION_POINTER_DOWN -> {
                                        longPressRunnable?.let { handler.removeCallbacks(it) }
                                        longPressRunnable = null
                                        if (!trackpad && !longPressed) {
                                            onPointerAtView(lastX, lastY, 0)
                                        }
                                        if (event.pointerCount >= 2) {
                                            gestureTwoFinger = true
                                            twoFingerMoved = false
                                            twoFingerX = (event.getX(0) + event.getX(1)) * 0.5f
                                            twoFingerY = (event.getY(0) + event.getY(1)) * 0.5f
                                        }
                                    }
                                    MotionEvent.ACTION_MOVE -> {
                                        if (gestureTwoFinger && event.pointerCount >= 2) {
                                            val mx = (event.getX(0) + event.getX(1)) * 0.5f
                                            val my = (event.getY(0) + event.getY(1)) * 0.5f
                                            val dx = mx - twoFingerX
                                            val dy = my - twoFingerY
                                            if (hypot(dx, dy) > touchSlop) twoFingerMoved = true
                                            if (abs(dy) >= 3f) {
                                                onWheel((dy * 1.6f).roundToInt(), false)
                                                twoFingerY = my
                                            }
                                            if (abs(dx) >= 3f) {
                                                onWheel((dx * 1.6f).roundToInt(), true)
                                                twoFingerX = mx
                                            }
                                        } else if (!gestureTwoFinger) {
                                            if (hypot(event.x - downX, event.y - downY) > touchSlop) {
                                                singleMoved = true
                                                longPressRunnable?.let { handler.removeCallbacks(it) }
                                                longPressRunnable = null
                                            }
                                            if (trackpad) {
                                                val dx = (event.x - lastX).roundToInt()
                                                val dy = (event.y - lastY).roundToInt()
                                                if (dx != 0 || dy != 0) {
                                                    onPointerDelta(dx, dy, 0)
                                                    lastX = event.x
                                                    lastY = event.y
                                                }
                                            } else if (!longPressed) {
                                                onPointerAtView(event.x, event.y, 1)
                                                lastX = event.x
                                                lastY = event.y
                                            }
                                        }
                                    }
                                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                        longPressRunnable?.let { handler.removeCallbacks(it) }
                                        longPressRunnable = null
                                        if (gestureTwoFinger) {
                                            if (!twoFingerMoved && event.actionMasked == MotionEvent.ACTION_UP) {
                                                if (trackpad) {
                                                    onDockClick(2)
                                                } else {
                                                    onPointerAtView(twoFingerX, twoFingerY, 2)
                                                    handler.postDelayed({ onPointerAtView(twoFingerX, twoFingerY, 0) }, 40)
                                                }
                                            }
                                        } else if (trackpad) {
                                            if (!singleMoved && !longPressed && event.actionMasked == MotionEvent.ACTION_UP) {
                                                onDockClick(1)
                                            }
                                        } else {
                                            onPointerAtView(event.x, event.y, 0)
                                        }
                                        if (event.actionMasked == MotionEvent.ACTION_UP) view.performClick()
                                    }
                                }
                                true
                            }
                        }
                    },
                    update = { view ->
                        if (view.holder.surface?.isValid == true && view.width > 0 && view.height > 0) {
                            onSurfaceChanged(
                                view.holder.surface,
                                view.width,
                                view.height,
                                view.resources.displayMetrics.densityDpi,
                                edgePx
                            )
                        }
                    }
                )

                // Acrylic Windows 11 boot indicator while DWM shell initializes
                AnimatedVisibility(
                    visible = !state.shellReady,
                    enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.96f),
                    exit = fadeOut(tween(220)) + scaleOut(targetScale = 0.98f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Surface(
                        modifier = Modifier
                            .widthIn(max = 360.dp)
                            .padding(24.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = colors.bar,
                        border = BorderStroke(1.dp, colors.barLine)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                color = colors.accent,
                                strokeWidth = 2.5.dp
                            )
                            Column {
                                Text(
                                    text = "Starting Windows 11 desktop…",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.ink
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Initializing DWM compositor and WinRT shell",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.faint
                                )
                            }
                        }
                    }
                }

                if (state.keyboardButtonShown && !state.softKeyboardOpen && !state.menuOpen) {
                    Surface(
                        shape = CircleShape,
                        color = colors.bar,
                        border = BorderStroke(1.dp, colors.barLine),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(start = 16.dp, bottom = 16.dp)
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { onToggleKeyboard() }
                            .testTag("desktop_floating_keyboard_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Keyboard, contentDescription = stringResource(R.string.bar_keyboard), tint = colors.ink)
                        }
                    }
                }
            }
        } else {
            // WinUI 3 / Fluent 2 Standby Launch Hub on Mica Backdrop
            WinUiMicaBackground(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    WinUiCard(
                        modifier = Modifier.widthIn(max = 560.dp),
                        cornerRadius = 14.dp,
                        padding = PaddingValues(24.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = colors.accent.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.30f)),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_start_panes),
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = colors.ink
                                )
                                Text(
                                    text = stringResource(
                                        R.string.about_build,
                                        stringResource(R.string.about_version, state.versionName),
                                        state.versionCode
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.faint
                                )
                            }
                            WinUiStatusPill(
                                label = if (state.isWindowsInstalled) "Ready" else "Setup",
                                dotColor = if (state.isWindowsInstalled) colors.success else colors.warning,
                                containerColor = if (state.isWindowsInstalled) colors.successContainer else colors.warning.copy(alpha = 0.14f),
                                textColor = if (state.isWindowsInstalled) colors.success else colors.warning
                            )
                        }

                        Spacer(Modifier.height(18.dp))
                        HorizontalDivider(color = colors.barRule)
                        Spacer(Modifier.height(16.dp))

                        // 2×2 Fluent system telemetry cards
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            WinUiMetricTile(
                                title = "Windows 11",
                                value = if (state.isWindowsInstalled) "${state.selectedImage.version} · ${state.selectedImage.name}" else "Not installed",
                                ok = state.isWindowsInstalled,
                                modifier = Modifier.weight(1f)
                            )
                            WinUiMetricTile(
                                title = "NT Kernel",
                                value = if (state.hasNativeKernel && state.hasNativeBridge) "Ready (.so)" else "NDK build needed",
                                ok = state.hasNativeKernel && state.hasNativeBridge,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            WinUiMetricTile(
                                title = "Graphics",
                                value = if (state.gpuDisabledByUser) "WARP (CPU)" else state.gpuStatus.name,
                                ok = true,
                                modifier = Modifier.weight(1f)
                            )
                            WinUiMetricTile(
                                title = "Display Scale",
                                value = if (state.displaySettings.scalePercent == 0) "Auto DPI" else "${state.displaySettings.scalePercent}%",
                                ok = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (!state.hasNativeKernel || !state.hasNativeBridge) {
                            Spacer(Modifier.height(14.dp))
                            WinUiCard(warning = true, cornerRadius = 8.dp, padding = PaddingValues(12.dp)) {
                                Text(
                                    text = "Build the full APK with Android NDK (via GitHub Actions workflow or ./scripts/build_apk.sh) to bundle libpocketnt.so, libpntsetup.so, libpntjni.so, and Windows PE drivers.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.warning
                                )
                            }
                        }

                        Spacer(Modifier.height(20.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            WinUiPrimaryButton(
                                onClick = onToggleSession,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("desktop_power_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Start Windows")
                            }
                            WinUiSecondaryButton(
                                onClick = { onToggleMenu(true) },
                                modifier = Modifier.testTag("desktop_open_menu_button")
                            ) {
                                Icon(Icons.Default.Menu, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Menu")
                            }
                        }

                        if (!state.isWindowsInstalled) {
                            Spacer(Modifier.height(8.dp))
                            TextButton(
                                onClick = onOpenReinstall,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .align(Alignment.End)
                                    .testTag("desktop_open_setup_button")
                            ) {
                                Text("Open Windows setup wizard", color = colors.accent)
                            }
                        }
                    }
                }
            }
        }

        // Translucent WinUI floating grip handle on right edge
        if (!state.menuOpen) {
            Surface(
                shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp),
                color = colors.bar.copy(alpha = if (state.sessionRunning) 0.55f else 0.92f),
                border = BorderStroke(1.dp, colors.barLine),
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

        // WinUI Floating Mouse Dock overlay
        AnimatedVisibility(
            visible = state.mouseDockOpen,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.95f),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.96f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(start = 16.dp, bottom = 68.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.bar,
                border = BorderStroke(1.dp, colors.barLine),
                modifier = Modifier.width(268.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.mouse_dock),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.ink,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onToggleMouseDock) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = colors.faint)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WinUiSecondaryButton(
                            onClick = { onDockClick(1) },
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(R.string.mouse_left)) }
                        WinUiSecondaryButton(
                            onClick = { onDockClick(2) },
                            modifier = Modifier.weight(1f)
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

        // Offline SoftKeys Keyboard Overlay
        if (state.softKeyboardOpen) {
            SoftKeysOverlay(
                prefs = prefs,
                onClose = onCloseKeyboard,
                onKeyPress = onSoftKey,
                onTextCommit = onTextCommit
            )
        }

        // Scrim when control panel open
        AnimatedVisibility(
            visible = state.menuOpen,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.40f))
                    .clickable { onToggleMenu(false) }
            )
        }

        // Slide-out Windows 11 Quick Settings / Control Center Panel (Acrylic style)
        AnimatedVisibility(
            visible = state.menuOpen,
            enter = slideInHorizontally(animationSpec = tween(220), initialOffsetX = { it }),
            exit = slideOutHorizontally(animationSpec = tween(180), targetOffsetX = { it }),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = 368.dp)
                    .fillMaxWidth(0.90f),
                color = colors.bar,
                border = BorderStroke(1.dp, colors.barLine)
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
                        Icon(
                            painter = painterResource(R.drawable.ic_start_panes),
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(20.dp).padding(start = 2.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ink,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { onToggleMenu(false) },
                            modifier = Modifier.testTag("menu_close_button")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = colors.ink)
                        }
                    }

                    // Update banner
                    if (state.latestKnownVersion != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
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
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    // Star card
                    if (state.showStarCard) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.starCard,
                            border = BorderStroke(1.dp, colors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Star, contentDescription = null, tint = colors.star)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        stringResource(R.string.star_title),
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.ink,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = onCloseStarCard) {
                                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = colors.faint)
                                    }
                                }
                                Text(stringResource(R.string.star_why), style = MaterialTheme.typography.bodySmall, color = colors.faint)
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = onGiveStar,
                                    shape = RoundedCornerShape(6.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.star, contentColor = colors.starInk),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text(stringResource(R.string.star_give), fontWeight = FontWeight.SemiBold)
                                }
                                TextButton(
                                    onClick = onMarkStarGiven,
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text(stringResource(R.string.star_given), color = colors.ink)
                                }
                            }
                        }
                    }

                    // Windows 11 Quick Settings Style 2-column Fluent Tiles
                    TileRow(
                        left = TileData(
                            label = stringResource(R.string.bar_programs),
                            icon = Icons.Default.Download,
                            tint = TilePrograms,
                            active = false,
                            tag = "menu_programs_tile"
                        ) { onOpenDialog(ActiveDialog.PROGRAMS) },
                        right = TileData(
                            label = stringResource(R.string.bar_keyboard),
                            icon = Icons.Default.Keyboard,
                            tint = TileKeyboard,
                            active = state.softKeyboardOpen,
                            tag = "menu_keyboard_tile"
                        ) { onToggleKeyboard() }
                    )
                    TileRow(
                        left = TileData(
                            label = stringResource(R.string.bar_mouse),
                            icon = Icons.Default.Mouse,
                            tint = TileMouse,
                            active = state.mouseMode,
                            tag = "menu_mouse_tile"
                        ) { onToggleMouseMode() },
                        right = TileData(
                            label = stringResource(R.string.bar_display),
                            icon = Icons.Default.DisplaySettings,
                            tint = TileDisplay,
                            active = false,
                            tag = "menu_display_tile"
                        ) { onOpenDialog(ActiveDialog.DISPLAY_SETTINGS) }
                    )
                    TileRow(
                        left = TileData(
                            label = stringResource(if (state.externalDisplayActive) R.string.bar_external_phone else R.string.bar_external),
                            icon = Icons.Default.ScreenShare,
                            tint = TileExternal,
                            active = state.externalDisplayActive,
                            tag = "menu_external_tile"
                        ) { onToggleExternal() },
                        right = TileData(
                            label = stringResource(R.string.bar_awake),
                            icon = Icons.Default.BrightnessHigh,
                            tint = TileAwake,
                            active = state.keepScreenOn,
                            tag = "menu_awake_tile"
                        ) { onToggleAwake() }
                    )
                    TileRow(
                        left = TileData(
                            label = stringResource(R.string.apps_title),
                            icon = Icons.Default.Apps,
                            tint = TileStartApps,
                            active = false,
                            tag = "menu_start_tile"
                        ) { onOpenApps() },
                        right = TileData(
                            label = stringResource(R.string.help),
                            icon = Icons.Default.HelpOutline,
                            tint = TileHelp,
                            active = false,
                            tag = "menu_help_tile"
                        ) { onOpenDialog(ActiveDialog.HELP) }
                    )

                    HorizontalDivider(color = colors.barRule, modifier = Modifier.padding(vertical = 4.dp))

                    // Grouped Fluent settings list
                    WinUiCard(cornerRadius = 10.dp, padding = PaddingValues(vertical = 4.dp, horizontal = 6.dp)) {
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
                    }

                    WinUiCard(cornerRadius = 10.dp, padding = PaddingValues(vertical = 4.dp, horizontal = 6.dp)) {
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

                    WinUiCard(cornerRadius = 10.dp, padding = PaddingValues(vertical = 4.dp, horizontal = 6.dp)) {
                        MenuActionRow(
                            icon = if (state.sessionRunning) Icons.Default.PowerSettingsNew else Icons.Default.PlayArrow,
                            label = if (state.sessionRunning) stringResource(R.string.turn_off) else "Start Windows"
                        ) {
                            onToggleMenu(false)
                            onToggleSession()
                        }
                    }
                }
            }
        }
    }
}

private fun mapMouseButtons(buttonState: Int): Int {
    var mask = 0
    if ((buttonState and MotionEvent.BUTTON_PRIMARY) != 0) mask = mask or 1
    if ((buttonState and MotionEvent.BUTTON_SECONDARY) != 0) mask = mask or 2
    if ((buttonState and MotionEvent.BUTTON_TERTIARY) != 0) mask = mask or 4
    return mask
}

private data class TileData(
    val label: String,
    val icon: ImageVector,
    val tint: Color,
    val active: Boolean,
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
    val colors = LocalPocketNtColors.current
    val bgColor = if (data.active) colors.accent else colors.barTile
    val contentColor = if (data.active) colors.onAccent else colors.ink
    val iconColor = if (data.active) colors.onAccent else data.tint
    val borderColor = if (data.active) colors.accent else colors.cardBorder

    Surface(
        modifier = modifier
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = data.onClick)
            .testTag(data.tag),
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(data.icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(21.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                text = data.label,
                color = contentColor,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (data.active) FontWeight.SemiBold else FontWeight.Medium,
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
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = colors.faint, modifier = Modifier.size(19.dp))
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
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = colors.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}

@Composable
private fun WinUiMetricTile(
    title: String,
    value: String,
    ok: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = LocalPocketNtColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = colors.cardElevated.copy(alpha = if (colors.isDark) 0.7f else 0.9f),
        border = BorderStroke(1.dp, colors.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (ok) colors.success else colors.warning)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.faint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
