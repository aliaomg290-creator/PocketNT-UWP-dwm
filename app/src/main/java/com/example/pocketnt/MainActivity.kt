package com.example.pocketnt

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketnt.data.UpdatesChecker
import com.example.pocketnt.ui.ActiveDialog
import com.example.pocketnt.ui.AppScreen
import com.example.pocketnt.ui.PocketNtViewModel
import com.example.pocketnt.ui.components.PocketNtDialogHost
import com.example.pocketnt.ui.components.StartSplash
import com.example.pocketnt.ui.screens.AppsScreen
import com.example.pocketnt.ui.screens.DesktopScreen
import com.example.pocketnt.ui.screens.SetupScreen
import com.example.pocketnt.ui.theme.PocketNtTheme

open class MainActivity : ComponentActivity() {
    private val viewModel: PocketNtViewModel by viewModels()

    protected open val startInApps: Boolean = false

    override fun onResume() {
        super.onResume()
        viewModel.syncClipboardToWindows()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (viewModel.handleAndroidKeyEvent(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (startInApps) {
            viewModel.openStartAppsDirectly()
            viewModel.dismissSplash()
        }

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val context = LocalContext.current

            val esdPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri != null) viewModel.handlePickedEsd(uri)
            }

            val esd32Picker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                if (uri != null) viewModel.install32BitSupport(uri)
            }

            LaunchedEffect(state.keepScreenOn) {
                if (state.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            LaunchedEffect(state.displaySettings.orientationMode) {
                requestedOrientation = when (state.displaySettings.orientationMode) {
                    0 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    1 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                }
            }

            LaunchedEffect(state.toastMessage) {
                val msg = state.toastMessage ?: return@LaunchedEffect
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                viewModel.clearToast()
            }

            val openUrl: (String) -> Unit = { url ->
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.error_no_browser, url),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }

            PocketNtTheme(themeMode = state.displaySettings.themeMode) {
                Box(modifier = Modifier.fillMaxSize()) {
                    when (state.screen) {
                        AppScreen.SETUP -> SetupScreen(
                            state = state,
                            onSelectLanguageDialog = { viewModel.showDialog(ActiveDialog.WINDOWS_LANGUAGE_PICKER) },
                            onAppLanguageDialog = { viewModel.showDialog(ActiveDialog.APP_LANGUAGE) },
                            onTermsChanged = viewModel::setTermsAccepted,
                            onNextPage = viewModel::goToSetupPage,
                            onBack = viewModel::setupGoBack,
                            onOpenHelp = { viewModel.showDialog(ActiveDialog.HELP) },
                            onOpenReport = { viewModel.showDialog(ActiveDialog.REPORT) },
                            onStartDownload = viewModel::startEsdDownload,
                            onPickEsdFile = { esdPicker.launch(arrayOf("*/*")) },
                            onImportTar = viewModel::startTarImport,
                            onRetryNetwork = viewModel::retrySetupNetwork,
                            onCancelWork = viewModel::cancelSetupWork,
                            onDeleteKept = viewModel::deleteKeptEsd,
                            onOpenDesktop = viewModel::openDesktopFromSetup,
                            onOpenUrl = openUrl,
                            onToast = viewModel::toast
                        )

                        AppScreen.DESKTOP -> DesktopScreen(
                            state = state,
                            prefs = viewModel.prefs,
                            onToggleMenu = viewModel::toggleMenu,
                            onToggleSession = viewModel::toggleSessionRunning,
                            onSurfaceChanged = viewModel::onDesktopSurfaceChanged,
                            onPointerAtView = viewModel::sendPointerAtView,
                            onPointerDelta = viewModel::sendPointerDelta,
                            onWheel = viewModel::sendWheel,
                            onDockClick = viewModel::sendDockClick,
                            onSoftKey = viewModel::sendSoftKey,
                            onTextCommit = viewModel::sendTextCommit,
                            onToggleKeyboard = viewModel::toggleSoftKeyboard,
                            onCloseKeyboard = viewModel::closeSoftKeyboard,
                            onToggleMouseMode = viewModel::toggleMouseMode,
                            onToggleMouseDock = viewModel::toggleMouseDock,
                            onPointerSizeChanged = viewModel::setPointerSize,
                            onToggleMouseCapture = viewModel::toggleMouseCapture,
                            onToggleAwake = viewModel::toggleKeepScreenOn,
                            onToggleKeyboardButton = viewModel::toggleKeyboardButtonShown,
                            onToggleBackKeyboard = viewModel::toggleBackOpensKeyboard,
                            onToggleStartListed = viewModel::toggleStartIconListed,
                            onPinStartShortcut = viewModel::pinStartShortcut,
                            onOpenApps = viewModel::navigateToApps,
                            onOpenDialog = viewModel::showDialog,
                            onOpenReinstall = viewModel::openReinstallSetup,
                            onToggleExternal = viewModel::toggleExternalDisplay,
                            onCloseStarCard = viewModel::closeStarCard,
                            onGiveStar = {
                                viewModel.closeStarCard()
                                openUrl(UpdatesChecker.SOURCE_URL)
                            },
                            onMarkStarGiven = viewModel::markStarGiven,
                            onToast = viewModel::toast
                        )

                        AppScreen.APPS -> AppsScreen(
                            state = state,
                            onSearchChanged = viewModel::updateAppsSearch,
                            onLaunchApp = viewModel::launchWindowsApp,
                            onOpenDesktop = viewModel::navigateToDesktop,
                            onPowerOff = viewModel::toggleSessionRunning
                        )
                    }

                    PocketNtDialogHost(
                        state = state,
                        onDismiss = viewModel::dismissDialog,
                        onSelectWindowsImage = viewModel::selectWindowsImage,
                        onSaveDisplay = viewModel::saveDisplaySettings,
                        onDownloadProgram = viewModel::downloadWindowsProgram,
                        onCancelProgram = viewModel::cancelProgramDownload,
                        onSaveFeatures = viewModel::saveFeatureStates,
                        onResetFeatures = viewModel::resetFeatureStatesToDefault,
                        onOpenDialog = viewModel::showDialog,
                        onToggleGpu = viewModel::toggleGpuDisabled,
                        onSaveAndShareReport = viewModel::saveAndShareReport,
                        onBuildIssueUrl = viewModel::buildIssueUrl,
                        onPerformCleanup = viewModel::performCleanup,
                        onToggleAutoUpdates = viewModel::toggleAutoUpdates,
                        onSkipUpdate = viewModel::skipUpdate,
                        onRequestUsb = viewModel::requestUsbPermission,
                        onPick32BitImage = { esd32Picker.launch(arrayOf("*/*")) },
                        onOpenUrl = openUrl,
                        onToast = viewModel::toast
                    )

                    AnimatedVisibility(
                        visible = state.showSplash,
                        exit = fadeOut()
                    ) {
                        StartSplash(onDismiss = viewModel::dismissSplash)
                    }
                }
            }
        }
    }
}
