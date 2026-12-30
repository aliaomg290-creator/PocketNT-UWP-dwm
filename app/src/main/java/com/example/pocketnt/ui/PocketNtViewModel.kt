package com.example.pocketnt.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.net.Uri
import android.view.Display
import android.view.KeyEvent
import android.view.Surface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketnt.AppsShortcutActivity
import com.example.pocketnt.R
import com.example.pocketnt.data.DisplaySettings
import com.example.pocketnt.data.DownloadFlow
import com.example.pocketnt.data.GpuStatus
import com.example.pocketnt.data.PreferencesRepository
import com.example.pocketnt.data.ProgramsCatalog
import com.example.pocketnt.data.ReportBuilder
import com.example.pocketnt.data.RuntimeEnvironment
import com.example.pocketnt.data.SetupRunner
import com.example.pocketnt.data.UpdateResult
import com.example.pocketnt.data.UpdatesChecker
import com.example.pocketnt.data.UsbOpticalDrive
import com.example.pocketnt.data.UsbOpticalHelper
import com.example.pocketnt.data.WindowsAppEntry
import com.example.pocketnt.data.WindowsAppsReader
import com.example.pocketnt.data.WindowsFeatures
import com.example.pocketnt.data.WindowsImage
import com.example.pocketnt.runtime.WindowsKeyMapper
import com.example.pocketnt.runtime.WindowsSession
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class AppScreen {
    SETUP, DESKTOP, APPS
}

enum class SetupPage {
    LANGUAGE, AGREE, GET, WORK, READY
}

enum class ActiveDialog {
    NONE,
    WINDOWS_LANGUAGE_PICKER,
    DISPLAY_SETTINGS,
    PROGRAMS,
    FEATURES,
    HELP,
    REPORT,
    LOG,
    CLEANUP,
    ABOUT,
    UPDATE,
    KEPT,
    PROGRAMS_32,
    EXTERNAL_DISPLAY,
    USB_OPTICAL,
    APP_LANGUAGE
}

data class PocketNtUiState(
    val showSplash: Boolean = true,
    val screen: AppScreen = AppScreen.SETUP,
    val setupPage: SetupPage = SetupPage.LANGUAGE,
    val setupCanGoBackToDesktop: Boolean = false,
    val selectedImage: WindowsImage = WindowsImage.ALL[0],
    val termsAccepted: Boolean = false,
    val localImageUri: Uri? = null,
    val partialDownloadBytes: Long = 0L,
    val freeStorageBytes: Long = 0L,
    val hasImportTar: Boolean = false,
    val setupWorking: Boolean = false,
    val setupStepIndex: Int = 0, // 0=download, 1=check, 2=install
    val setupProgress: Float = 0f,
    val setupAmountText: String = "",
    val setupSpeedText: String = "",
    val setupNetworkWarning: String? = null,
    val setupProblem: String? = null,
    val setupProblemIsSpace: Boolean = false,
    val setupKeptUri: Uri? = null,

    val isWindowsInstalled: Boolean = false,
    val is32BitMissing: Boolean = false,
    val hasNativeKernel: Boolean = false,
    val hasNativeSetup: Boolean = false,
    val hasNativeBridge: Boolean = false,
    val unfitReason: String? = null,
    val sessionRunning: Boolean = false,
    val sessionBooting: Boolean = false,
    val shellReady: Boolean = false,
    val pointerCaptured: Boolean = false,
    val windowCount: Int = 0,
    val menuOpen: Boolean = false,
    val softKeyboardOpen: Boolean = false,
    val mouseMode: Boolean = false,
    val mouseDockOpen: Boolean = false,
    val mouseCapture: Boolean = false,
    val screenKeysVisible: Boolean = false,
    val keepScreenOn: Boolean = false,
    val keyboardButtonShown: Boolean = false,
    val backOpensKeyboard: Boolean = false,
    val pointerSizePercent: Int = 100,
    val startIconListed: Boolean = false,
    val gpuStatus: GpuStatus = GpuStatus(),
    val gpuDisabledByUser: Boolean = false,
    val displaySettings: DisplaySettings = DisplaySettings(),
    val featureStates: Map<String, Boolean> = emptyMap(),
    val externalDisplayNames: List<String> = emptyList(),
    val externalDisplayActive: Boolean = false,
    val usbDrives: List<UsbOpticalDrive> = emptyList(),
    val installedApps: List<WindowsAppEntry> = emptyList(),
    val appsSearchQuery: String = "",
    val activeDialog: ActiveDialog = ActiveDialog.NONE,

    // Dialog-specific states
    val programDownloadingId: String? = null,
    val programDownloadProgress: Float = 0f,
    val programDownloadStatus: String? = null,
    val cleanupScanning: Boolean = false,
    val cleanupDoing: Boolean = false,
    val cleanupFoundBytes: Long = 0L,
    val reportText: String = "",
    val reportSavedNote: String? = null,
    val logText: String = "",
    val updateChecking: Boolean = false,
    val updateResult: UpdateResult? = null,
    val latestKnownVersion: String? = null,
    val autoCheckUpdates: Boolean = true,
    val showStarCard: Boolean = false,
    val showStarLine: Boolean = false,
    val toastMessage: String? = null,
    val versionName: String = "0.3.3",
    val versionCode: Long = 53L
)

class PocketNtViewModel(application: Application) : AndroidViewModel(application) {
    val prefs = PreferencesRepository(application)
    private val _uiState = MutableStateFlow(initialState(application))
    val uiState: StateFlow<PocketNtUiState> = _uiState.asStateFlow()

    private var setupJob: Job? = null
    private var downloadFlow: DownloadFlow? = null
    private var programJob: Job? = null

    private var surfaceRef: Surface? = null
    private var surfaceW: Int = 1280
    private var surfaceH: Int = 720
    private var lastDensityDpi: Int = application.resources.displayMetrics.densityDpi
    private var lastEdgePx: Int = 0

    private val sessionCallbacks = object : WindowsSession.Callbacks {
        override fun onShellReady() {
            val apps = WindowsAppsReader.read(getApplication())
            _uiState.update {
                it.copy(
                    shellReady = true,
                    sessionBooting = false,
                    installedApps = apps
                )
            }
        }

        override fun onSessionEnded(restart: Boolean) {
            _uiState.update {
                it.copy(
                    sessionRunning = false,
                    sessionBooting = false,
                    shellReady = false,
                    pointerCaptured = false,
                    windowCount = 0
                )
            }
            if (restart) {
                viewModelScope.launch {
                    delay(150)
                    startSession()
                }
            }
        }

        override fun onOpenMenu() {
            _uiState.update { it.copy(menuOpen = true) }
        }

        override fun onCursorUpdated(x: Int, y: Int, buttons: Int, captured: Boolean, shape: Int) {
            _uiState.update { it.copy(pointerCaptured = captured) }
        }

        override fun onWindowCountChanged(count: Int) {
            _uiState.update { it.copy(windowCount = count) }
        }

        override fun onKeepScreenOnRequested(keepOn: Boolean) {
            _uiState.update { it.copy(keepScreenOn = prefs.keepScreenOn || keepOn) }
        }

        override fun onAppsListMaybeUpdated() {
            val apps = WindowsAppsReader.read(getApplication())
            _uiState.update { it.copy(installedApps = apps) }
        }

        override fun onError(message: String) {
            _uiState.update {
                it.copy(
                    sessionRunning = false,
                    sessionBooting = false,
                    shellReady = false,
                    toastMessage = message
                )
            }
        }
    }

    private val session = WindowsSession(application, sessionCallbacks)

    init {
        refreshEnvironment()
        viewModelScope.launch {
            val gpu = RuntimeEnvironment.probeGpu(getApplication())
            _uiState.update { it.copy(gpuStatus = gpu) }
        }
        viewModelScope.launch {
            delay(2800)
            _uiState.update { it.copy(showSplash = false) }
        }
        val state = _uiState.value
        if (state.screen == AppScreen.DESKTOP && state.isWindowsInstalled &&
            state.hasNativeKernel && state.hasNativeBridge
        ) {
            startSession()
        }
    }

    override fun onCleared() {
        session.stop()
        super.onCleared()
    }

    private fun initialState(app: Application): PocketNtUiState {
        val savedLang = prefs.windowsLanguage
        val image = if (savedLang != null) WindowsImage.of(savedLang)
        else WindowsImage.of(app.resources.configuration.locales[0])
        val installed = RuntimeEnvironment.isInstalled(app)
        val localUri = image.findLocal(app)
        val partial = if (localUri == null) image.partialBytes(app) else 0L
        val display = prefs.loadDisplaySettings()
        val latest = prefs.latestKnownVersion
        val current = UpdatesChecker.currentVersion(app)
        val newerKnown = latest?.takeIf { UpdatesChecker.isNewerVersion(it, current) }
        val starGiven = prefs.starGiven
        val starClosed = prefs.starCardClosed
        val desktopsSeen = prefs.desktopsSeenCount
        return PocketNtUiState(
            screen = if (installed) AppScreen.DESKTOP else AppScreen.SETUP,
            setupPage = if (!installed && prefs.termsAccepted && partial > 0) SetupPage.GET else SetupPage.LANGUAGE,
            selectedImage = image,
            termsAccepted = prefs.termsAccepted,
            localImageUri = localUri,
            partialDownloadBytes = partial,
            freeStorageBytes = RuntimeEnvironment.availableStorageBytes(app),
            hasImportTar = RuntimeEnvironment.importTar(app).isFile,
            isWindowsInstalled = installed,
            is32BitMissing = RuntimeEnvironment.is32BitMissing(app),
            hasNativeKernel = RuntimeEnvironment.hasNativeKernel(app),
            hasNativeSetup = RuntimeEnvironment.hasNativeSetup(app),
            hasNativeBridge = RuntimeEnvironment.hasNativeBridge(),
            unfitReason = RuntimeEnvironment.unfitReason(app),
            mouseMode = prefs.mouseMode,
            mouseCapture = prefs.mouseCapture,
            mouseDockOpen = prefs.mouseDockVisible,
            screenKeysVisible = prefs.screenKeysVisible,
            keepScreenOn = prefs.keepScreenOn,
            keyboardButtonShown = prefs.keyboardButtonShown,
            backOpensKeyboard = prefs.backOpensKeyboard,
            pointerSizePercent = prefs.pointerSizePercent,
            startIconListed = prefs.startIconListed,
            gpuDisabledByUser = prefs.gpuDisabledByUser,
            displaySettings = display,
            featureStates = prefs.loadFeatureStates(),
            latestKnownVersion = newerKnown,
            autoCheckUpdates = prefs.autoCheckUpdates,
            showStarCard = !starGiven && !starClosed && desktopsSeen >= 3 && newerKnown == null,
            showStarLine = !starGiven && starClosed,
            versionName = current,
            versionCode = UpdatesChecker.currentVersionCode(app)
        )
    }

    fun dismissSplash() {
        _uiState.update { it.copy(showSplash = false) }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun toast(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    fun openStartAppsDirectly() {
        refreshEnvironment()
        _uiState.update { it.copy(screen = if (it.isWindowsInstalled) AppScreen.APPS else AppScreen.SETUP) }
    }

    fun refreshEnvironment() {
        val app = getApplication<Application>()
        val dm = app.getSystemService(DisplayManager::class.java)
        val externals = dm?.displays
            ?.filter { it.displayId != Display.DEFAULT_DISPLAY }
            ?.map { it.name ?: "Display ${it.displayId}" }
            .orEmpty()
        val img = _uiState.value.selectedImage
        val localUri = img.findLocal(app)
        val partial = if (localUri == null) img.partialBytes(app) else 0L
        val apps = WindowsAppsReader.read(app)
        val usb = UsbOpticalHelper.findDrives(app)
        _uiState.update {
            it.copy(
                localImageUri = localUri,
                partialDownloadBytes = partial,
                freeStorageBytes = RuntimeEnvironment.availableStorageBytes(app),
                hasImportTar = RuntimeEnvironment.importTar(app).isFile,
                isWindowsInstalled = RuntimeEnvironment.isInstalled(app),
                is32BitMissing = RuntimeEnvironment.is32BitMissing(app),
                hasNativeKernel = RuntimeEnvironment.hasNativeKernel(app),
                hasNativeSetup = RuntimeEnvironment.hasNativeSetup(app),
                hasNativeBridge = RuntimeEnvironment.hasNativeBridge(),
                unfitReason = RuntimeEnvironment.unfitReason(app),
                externalDisplayNames = externals,
                usbDrives = usb,
                installedApps = apps
            )
        }
    }

    // ---- Setup Wizard ----

    fun selectWindowsImage(image: WindowsImage) {
        val app = getApplication<Application>()
        prefs.windowsLanguage = image.language
        val local = image.findLocal(app)
        val partial = if (local == null) image.partialBytes(app) else 0L
        _uiState.update {
            it.copy(
                selectedImage = image,
                localImageUri = local,
                partialDownloadBytes = partial,
                activeDialog = ActiveDialog.NONE
            )
        }
    }

    fun setTermsAccepted(accepted: Boolean) {
        prefs.termsAccepted = accepted
        _uiState.update { it.copy(termsAccepted = accepted) }
    }

    fun goToSetupPage(page: SetupPage) {
        _uiState.update { it.copy(setupPage = page, setupProblem = null, setupProblemIsSpace = false) }
    }

    fun setupGoBack(): Boolean {
        val s = _uiState.value
        if (s.setupWorking || s.setupPage == SetupPage.READY) return false
        return when (s.setupPage) {
            SetupPage.LANGUAGE -> {
                if (s.setupCanGoBackToDesktop) {
                    _uiState.update { it.copy(screen = AppScreen.DESKTOP, setupCanGoBackToDesktop = false) }
                    true
                } else false
            }
            SetupPage.AGREE -> {
                goToSetupPage(SetupPage.LANGUAGE)
                true
            }
            SetupPage.GET -> {
                goToSetupPage(SetupPage.AGREE)
                true
            }
            else -> false
        }
    }

    fun openReinstallSetup() {
        refreshEnvironment()
        _uiState.update {
            it.copy(
                menuOpen = false,
                screen = AppScreen.SETUP,
                setupPage = SetupPage.LANGUAGE,
                setupCanGoBackToDesktop = true,
                setupProblem = null
            )
        }
    }

    fun openDesktopFromSetup() {
        prefs.desktopsSeenCount = (prefs.desktopsSeenCount + 1).coerceAtMost(3)
        refreshStarVisibility()
        refreshEnvironment()
        _uiState.update { it.copy(screen = AppScreen.DESKTOP, setupCanGoBackToDesktop = false) }
        val s = _uiState.value
        if (s.isWindowsInstalled && s.hasNativeKernel && s.hasNativeBridge && !session.isRunning) {
            startSession()
        }
    }

    fun handlePickedEsd(uri: Uri) {
        val app = getApplication<Application>()
        val size = WindowsImage.sizeOf(app, uri)
        if (size < 0) {
            _uiState.update { it.copy(setupProblem = app.getString(R.string.error_open), setupProblemIsSpace = false) }
            return
        }
        val matched = WindowsImage.ofSize(size)
        if (matched != null) {
            _uiState.update { it.copy(selectedImage = matched) }
            beginSetupWork(existingFile = uri, paidAllowed = false, verifyOfficialHash = true)
        } else {
            beginSetupWork(existingFile = uri, paidAllowed = false, verifyOfficialHash = false)
        }
    }

    fun install32BitSupport(uri: Uri) {
        val app = getApplication<Application>()
        if (!RuntimeEnvironment.hasNativeSetup(app) || !RuntimeEnvironment.hasNativeBridge()) {
            toast("Build APK with NDK via GitHub Actions or ./scripts/build_apk.sh to unpack 32-bit SysWOW64.")
            return
        }
        toast("Unpacking 32-bit SysWOW64 libraries…")
        viewModelScope.launch {
            try {
                val editions = SetupRunner.listEditions(app, uri)
                val edition = SetupRunner.pickArm64Edition(editions)
                SetupRunner.add32FromImage(
                    ctx = app,
                    uri = uri,
                    editionIndex = edition.index,
                    isCancelled = { false },
                    onProgress = { _, _ -> }
                )
                refreshEnvironment()
                toast("32-bit Windows (SysWOW64) support installed.")
            } catch (e: Exception) {
                toast("32-bit unpack failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun startEsdDownload(paidAllowed: Boolean) {
        beginSetupWork(existingFile = null, paidAllowed = paidAllowed, verifyOfficialHash = true)
    }

    fun startTarImport() {
        val app = getApplication<Application>()
        val tarFile = RuntimeEnvironment.importTar(app)
        if (!tarFile.isFile) {
            toast("rootfs.tar not found in external files.")
            return
        }
        val free = RuntimeEnvironment.availableStorageBytes(app)
        val need = maxOf(tarFile.length(), WindowsImage.ROOT_BYTES / 2)
        if (need > free) {
            _uiState.update {
                it.copy(
                    setupProblem = app.getString(
                        R.string.error_space,
                        WindowsImage.formatGb(need),
                        WindowsImage.formatGb(free)
                    ),
                    setupProblemIsSpace = true
                )
            }
            return
        }
        setupJob?.cancel()
        downloadFlow = null
        _uiState.update {
            it.copy(
                setupPage = SetupPage.WORK,
                setupWorking = true,
                setupStepIndex = 2,
                setupProgress = 0f,
                setupAmountText = "",
                setupSpeedText = "",
                setupNetworkWarning = null,
                setupProblem = null,
                setupProblemIsSpace = false
            )
        }
        setupJob = viewModelScope.launch {
            try {
                SetupRunner.importTar(
                    ctx = app,
                    tarFile = tarFile,
                    isCancelled = { !isActive },
                    onProgress = { done, total ->
                        val frac = if (total > 0) done.toFloat() / total else 0f
                        _uiState.update {
                            it.copy(
                                setupStepIndex = 2,
                                setupProgress = frac,
                                setupAmountText = app.getString(
                                    R.string.work_amount,
                                    WindowsImage.formatGb(done),
                                    WindowsImage.formatGb(total)
                                )
                            )
                        }
                    }
                )
                prefs.windowsVersion = _uiState.value.selectedImage.version
                _uiState.update {
                    it.copy(
                        setupWorking = false,
                        setupKeptUri = null,
                        setupPage = SetupPage.READY
                    )
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                // handled by cancelSetupWork
            } catch (_: InterruptedException) {
                // cancelled
            } catch (e: Exception) {
                failSetup(app.getString(R.string.error_setup, e.message ?: e.javaClass.simpleName))
            } finally {
                refreshEnvironment()
            }
        }
    }

    fun cancelSetupWork() {
        setupJob?.cancel()
        setupJob = null
        downloadFlow = null
        _uiState.update {
            it.copy(
                setupWorking = false,
                setupPage = SetupPage.GET,
                setupNetworkWarning = null
            )
        }
        refreshEnvironment()
    }

    fun retrySetupNetwork() {
        val flow = downloadFlow ?: return
        if (DownloadFlow.isMetered(getApplication())) flow.paid = true
        flow.now = true
    }

    private fun beginSetupWork(existingFile: Uri?, paidAllowed: Boolean, verifyOfficialHash: Boolean) {
        val app = getApplication<Application>()
        val image = _uiState.value.selectedImage
        val need = WindowsImage.ROOT_BYTES +
            if (existingFile != null) 0L else (image.size - image.partialBytes(app)).coerceAtLeast(0L)
        val free = RuntimeEnvironment.availableStorageBytes(app)
        if (need > free) {
            _uiState.update {
                it.copy(
                    setupProblem = app.getString(
                        R.string.error_space,
                        WindowsImage.formatGb(need),
                        WindowsImage.formatGb(free)
                    ),
                    setupProblemIsSpace = true
                )
            }
            return
        }
        prefs.windowsLanguage = image.language
        val flow = DownloadFlow().apply { paid = paidAllowed }
        downloadFlow = flow
        _uiState.update {
            it.copy(
                setupPage = SetupPage.WORK,
                setupWorking = true,
                setupStepIndex = if (existingFile == null) 0 else if (verifyOfficialHash) 1 else 2,
                setupProgress = 0f,
                setupAmountText = "",
                setupSpeedText = "",
                setupNetworkWarning = null,
                setupProblem = null,
                setupProblemIsSpace = false
            )
        }
        val watcherJob = viewModelScope.launch {
            while (isActive && _uiState.value.setupWorking) {
                flow.look()
                val warnRes = flow.problemResId(app)
                _uiState.update {
                    it.copy(
                        setupSpeedText = flow.speedText(),
                        setupNetworkWarning = warnRes?.let { res -> app.getString(res) }
                    )
                }
                delay(1000)
            }
        }
        setupJob = viewModelScope.launch {
            try {
                val esdUri = existingFile ?: image.download(
                    ctx = app,
                    flow = flow,
                    isCancelled = { !isActive },
                    onProgress = { done, total, _ ->
                        flow.update(done)
                        val frac = if (total > 0) done.toFloat() / total else 0f
                        _uiState.update {
                            it.copy(
                                setupStepIndex = 0,
                                setupProgress = frac,
                                setupAmountText = app.getString(
                                    R.string.work_amount,
                                    WindowsImage.formatGb(done),
                                    WindowsImage.formatGb(total)
                                )
                            )
                        }
                    }
                )
                if (verifyOfficialHash) {
                    _uiState.update { it.copy(setupStepIndex = 1, setupProgress = 0f, setupAmountText = "") }
                    image.verifySha256(
                        ctx = app,
                        file = esdUri,
                        isCancelled = { !isActive },
                        onProgress = { done, total ->
                            _uiState.update {
                                it.copy(
                                    setupProgress = if (total > 0) done.toFloat() / total else 0f,
                                    setupAmountText = app.getString(
                                        R.string.work_amount,
                                        WindowsImage.formatGb(done),
                                        WindowsImage.formatGb(total)
                                    )
                                )
                            }
                        }
                    )
                }
                if (existingFile == null) WindowsImage.publish(app, esdUri)

                if (!RuntimeEnvironment.hasNativeSetup(app) || !RuntimeEnvironment.hasNativeBridge()) {
                    throw IllegalStateException(
                        "Native unpacker (libpntsetup.so / libpntjni.so) is not bundled in this APK. " +
                            "Build with NDK via GitHub Actions or ./scripts/build_apk.sh."
                    )
                }

                _uiState.update { it.copy(setupStepIndex = 2, setupProgress = 0f, setupAmountText = "") }
                val editions = SetupRunner.listEditions(app, esdUri)
                val edition = SetupRunner.pickArm64Edition(editions)
                SetupRunner.installImage(
                    ctx = app,
                    uri = esdUri,
                    editionIndex = edition.index,
                    includeEdge = false,
                    isCancelled = { !isActive },
                    onProgress = { done, total ->
                        val frac = if (total > 0) done.toFloat() / total else 0f
                        _uiState.update {
                            it.copy(
                                setupStepIndex = 2,
                                setupProgress = frac,
                                setupAmountText = if (total > 0) {
                                    app.getString(
                                        R.string.work_amount,
                                        WindowsImage.formatGb(done),
                                        WindowsImage.formatGb(total)
                                    )
                                } else ""
                            )
                        }
                    }
                )

                prefs.windowsVersion = image.version
                prefs.setupStory = "Installed ${edition.name} (${edition.language}, build ${edition.build})"
                _uiState.update {
                    it.copy(
                        setupWorking = false,
                        setupKeptUri = if (existingFile == null) esdUri else null,
                        setupPage = SetupPage.READY
                    )
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                // handled by cancelSetupWork
            } catch (_: InterruptedException) {
                // cancelled
            } catch (e: WindowsImage.GoneException) {
                failSetup(app.getString(R.string.error_gone))
            } catch (e: WindowsImage.NoConnectionException) {
                failSetup(app.getString(R.string.error_connection))
            } catch (e: WindowsImage.DamagedException) {
                failSetup(app.getString(R.string.error_damaged))
            } catch (e: Exception) {
                failSetup(app.getString(R.string.error_setup, e.message ?: e.javaClass.simpleName))
            } finally {
                watcherJob.cancel()
                downloadFlow = null
                refreshEnvironment()
            }
        }
    }

    private fun failSetup(message: String) {
        _uiState.update {
            it.copy(
                setupWorking = false,
                setupPage = SetupPage.GET,
                setupProblem = message,
                setupNetworkWarning = null
            )
        }
    }

    fun deleteKeptEsd() {
        val uri = _uiState.value.setupKeptUri ?: return
        WindowsImage.deleteUri(getApplication(), uri)
        _uiState.update { it.copy(setupKeptUri = null) }
        toast(getApplication<Application>().getString(R.string.ready_deleted))
    }

    // ---- Desktop Shell & Menu ----

    fun toggleMenu(open: Boolean = !_uiState.value.menuOpen) {
        if (open) refreshEnvironment()
        _uiState.update { it.copy(menuOpen = open) }
    }

    private fun isSystemNight(): Boolean {
        val mode = getApplication<Application>().resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    fun startSession(): Boolean {
        val app = getApplication<Application>()
        if (session.isRunning) {
            _uiState.update { it.copy(sessionRunning = true) }
            return true
        }
        if (!RuntimeEnvironment.isInstalled(app)) {
            toast(app.getString(R.string.apps_none))
            openReinstallSetup()
            return false
        }
        if (!RuntimeEnvironment.hasNativeKernel(app) || !RuntimeEnvironment.hasNativeBridge()) {
            toast("Native Windows runtime (libpocketnt.so / libpntjni.so) is not bundled in this APK. Build via GitHub Actions or ./scripts/build_apk.sh.")
            return false
        }
        val state = _uiState.value
        val started = session.start(
            settings = state.displaySettings,
            featureStates = state.featureStates,
            gpuDisabled = state.gpuDisabledByUser,
            edgePx = lastEdgePx,
            isSystemNight = isSystemNight(),
            initialSurfaceW = surfaceW,
            initialSurfaceH = surfaceH,
            densityDpi = lastDensityDpi
        )
        if (started) {
            _uiState.update {
                it.copy(
                    sessionRunning = true,
                    sessionBooting = true,
                    shellReady = false
                )
            }
            surfaceRef?.let { surf ->
                session.attachSurface(
                    surface = surf,
                    w = surfaceW,
                    h = surfaceH,
                    settings = state.displaySettings,
                    densityDpi = lastDensityDpi,
                    edgePx = lastEdgePx,
                    isNight = isSystemNight()
                )
            }
        }
        return started
    }

    fun toggleSessionRunning() {
        if (_uiState.value.sessionRunning) {
            if (_uiState.value.shellReady) {
                session.requestShutdown(restart = false)
                toast(getApplication<Application>().getString(R.string.turn_off))
            } else {
                session.stop()
                _uiState.update {
                    it.copy(
                        sessionRunning = false,
                        sessionBooting = false,
                        shellReady = false
                    )
                }
            }
        } else {
            startSession()
        }
    }

    fun onDesktopSurfaceChanged(surface: Surface?, width: Int, height: Int, densityDpi: Int, edgePx: Int) {
        surfaceRef = surface
        if (width > 0 && height > 0) {
            surfaceW = width
            surfaceH = height
        }
        if (densityDpi > 0) lastDensityDpi = densityDpi
        lastEdgePx = edgePx.coerceAtLeast(0)
        session.attachSurface(
            surface = surface,
            w = surfaceW,
            h = surfaceH,
            settings = _uiState.value.displaySettings,
            densityDpi = lastDensityDpi,
            edgePx = lastEdgePx,
            isNight = isSystemNight()
        )
    }

    fun sendPointerAtView(x: Float, y: Float, buttons: Int) {
        if (session.isRunning) session.sendMouseAtView(x, y, buttons)
    }

    fun sendPointerDelta(dx: Int, dy: Int, buttons: Int) {
        if (session.isRunning) session.sendMouseDelta(dx, dy, buttons)
    }

    fun sendWheel(delta: Int, horizontal: Boolean = false) {
        if (session.isRunning && delta != 0) session.sendWheel(delta, horizontal)
    }

    fun sendDockClick(buttonMask: Int) {
        if (!session.isRunning) return
        val x = session.cursorX
        val y = session.cursorY
        session.sendMouseAbsolute(x, y, buttonMask)
        viewModelScope.launch {
            delay(40)
            session.sendMouseAbsolute(x, y, 0)
        }
    }

    fun sendSoftKey(vk: Int, mask: Int) {
        if (!session.isRunning) return
        if ((mask and 1) != 0) session.sendKey(0xA0, true)   // VK_LSHIFT
        if ((mask and 2) != 0) session.sendKey(0xA2, true)   // VK_LCONTROL
        if ((mask and 4) != 0) session.sendKey(0xA4, true)   // VK_LMENU
        if ((mask and 8) != 0) session.sendKey(0x5B, true)   // VK_LWIN
        session.sendKey(vk, true)
        session.sendKey(vk, false)
        if ((mask and 8) != 0) session.sendKey(0x5B, false)
        if ((mask and 4) != 0) session.sendKey(0xA4, false)
        if ((mask and 2) != 0) session.sendKey(0xA2, false)
        if ((mask and 1) != 0) session.sendKey(0xA0, false)
    }

    fun sendTextCommit(text: String) {
        if (session.isRunning && text.isNotEmpty()) session.sendText(text)
    }

    fun handleAndroidKeyEvent(event: KeyEvent): Boolean {
        if (_uiState.value.screen != AppScreen.DESKTOP || !session.isRunning) return false
        val down = event.action == KeyEvent.ACTION_DOWN
        val up = event.action == KeyEvent.ACTION_UP
        if (!down && !up) return false
        val vk = WindowsKeyMapper.toVirtualKey(event.keyCode)
        if (vk <= 0) {
            if (down && event.unicodeChar > 0) {
                session.sendText(String(Character.toChars(event.unicodeChar)))
                return true
            }
            return false
        }
        val ch = if (down && event.unicodeChar > 0) event.unicodeChar else 0
        session.sendKey(vk, down, ch)
        return true
    }

    fun syncClipboardToWindows() {
        if (session.isRunning) session.syncClipboardFromAndroid()
    }

    fun launchWindowsApp(entry: WindowsAppEntry) {
        _uiState.update { it.copy(screen = AppScreen.DESKTOP, menuOpen = false) }
        val targetArg = entry.path
        if (session.isRunning) {
            session.launchProgram("pntshell.exe", "start", targetArg)
            return
        }
        if (startSession()) {
            viewModelScope.launch {
                repeat(60) {
                    if (_uiState.value.shellReady) {
                        session.launchProgram("pntshell.exe", "start", targetArg)
                        return@launch
                    }
                    delay(100)
                }
                if (session.isRunning) {
                    session.launchProgram("pntshell.exe", "start", targetArg)
                }
            }
        }
    }

    fun launchWindowsProgram(program: String, vararg args: String) {
        _uiState.update { it.copy(screen = AppScreen.DESKTOP, menuOpen = false) }
        if (session.isRunning) {
            session.launchProgram(program, *args)
        } else if (startSession()) {
            viewModelScope.launch {
                repeat(60) {
                    if (_uiState.value.shellReady) {
                        session.launchProgram(program, *args)
                        return@launch
                    }
                    delay(100)
                }
                if (session.isRunning) session.launchProgram(program, *args)
            }
        }
    }

    fun toggleSoftKeyboard() {
        _uiState.update { it.copy(softKeyboardOpen = !it.softKeyboardOpen, menuOpen = false) }
    }

    fun closeSoftKeyboard() {
        _uiState.update { it.copy(softKeyboardOpen = false) }
    }

    fun toggleMouseMode() {
        val next = !_uiState.value.mouseMode
        prefs.mouseMode = next
        _uiState.update { it.copy(mouseMode = next, mouseDockOpen = next) }
    }

    fun toggleMouseDock() {
        val next = !_uiState.value.mouseDockOpen
        prefs.mouseDockVisible = next
        _uiState.update { it.copy(mouseDockOpen = next) }
    }

    fun setPointerSize(percent: Int) {
        val clamped = percent.coerceIn(75, 200)
        prefs.pointerSizePercent = clamped
        _uiState.update { it.copy(pointerSizePercent = clamped) }
    }

    fun toggleMouseCapture() {
        val next = !_uiState.value.mouseCapture
        prefs.mouseCapture = next
        _uiState.update { it.copy(mouseCapture = next) }
        val app = getApplication<Application>()
        toast(app.getString(if (next) R.string.capture_on else R.string.capture_off))
    }

    fun toggleKeepScreenOn() {
        val next = !_uiState.value.keepScreenOn
        prefs.keepScreenOn = next
        _uiState.update { it.copy(keepScreenOn = next) }
        val app = getApplication<Application>()
        toast(app.getString(if (next) R.string.awake_on else R.string.awake_off))
    }

    fun toggleKeyboardButtonShown() {
        val next = !_uiState.value.keyboardButtonShown
        prefs.keyboardButtonShown = next
        _uiState.update { it.copy(keyboardButtonShown = next) }
    }

    fun toggleBackOpensKeyboard() {
        val next = !_uiState.value.backOpensKeyboard
        prefs.backOpensKeyboard = next
        _uiState.update { it.copy(backOpensKeyboard = next) }
        if (next) toast(getApplication<Application>().getString(R.string.keyboard_back_on))
    }

    fun toggleScreenKeys() {
        val next = !_uiState.value.screenKeysVisible
        prefs.screenKeysVisible = next
        _uiState.update { it.copy(screenKeysVisible = next, menuOpen = false) }
    }

    fun toggleStartIconListed() {
        val app = getApplication<Application>()
        val next = !_uiState.value.startIconListed
        prefs.startIconListed = next
        val cn = ComponentName(app, "${app.packageName}.StartIcon")
        app.packageManager.setComponentEnabledSetting(
            cn,
            if (next) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
        _uiState.update { it.copy(startIconListed = next) }
    }

    fun toggleGpuDisabled() {
        val next = !_uiState.value.gpuDisabledByUser
        prefs.gpuDisabledByUser = next
        _uiState.update { it.copy(gpuDisabledByUser = next) }
        toast(getApplication<Application>().getString(R.string.gpu_next_start))
    }

    fun toggleExternalDisplay() {
        val s = _uiState.value
        if (s.externalDisplayNames.isEmpty()) {
            toast(getApplication<Application>().getString(R.string.external_none))
            return
        }
        _uiState.update { it.copy(externalDisplayActive = !it.externalDisplayActive, menuOpen = false) }
    }

    fun navigateToApps() {
        refreshEnvironment()
        _uiState.update { it.copy(screen = AppScreen.APPS, menuOpen = false) }
    }

    fun navigateToDesktop() {
        _uiState.update { it.copy(screen = AppScreen.DESKTOP) }
    }

    fun updateAppsSearch(query: String) {
        _uiState.update { it.copy(appsSearchQuery = query) }
    }

    // ---- Dialogs ----

    fun showDialog(dialog: ActiveDialog) {
        val app = getApplication<Application>()
        _uiState.update { it.copy(activeDialog = dialog, menuOpen = false) }
        when (dialog) {
            ActiveDialog.REPORT -> {
                val report = ReportBuilder.buildText(app, prefs, _uiState.value.gpuStatus)
                _uiState.update { it.copy(reportText = report, reportSavedNote = null) }
            }
            ActiveDialog.LOG -> {
                val log = ReportBuilder.readTrimmedLog(RuntimeEnvironment.logFile(app))
                    .ifBlank { "No kernel log has been written yet." }
                _uiState.update { it.copy(logText = log) }
            }
            ActiveDialog.CLEANUP -> startCleanupScan()
            ActiveDialog.UPDATE -> checkUpdatesNow()
            else -> Unit
        }
    }

    fun dismissDialog() {
        _uiState.update { it.copy(activeDialog = ActiveDialog.NONE) }
    }

    fun saveDisplaySettings(settings: DisplaySettings) {
        prefs.saveDisplaySettings(settings)
        _uiState.update { it.copy(displaySettings = settings, activeDialog = ActiveDialog.NONE) }
        session.updateDisplaySettings(settings, lastDensityDpi, lastEdgePx, isSystemNight())
    }

    fun saveFeatureStates(states: Map<String, Boolean>) {
        prefs.saveFeatureStates(states)
        _uiState.update { it.copy(featureStates = states, activeDialog = ActiveDialog.NONE) }
        toast(getApplication<Application>().getString(R.string.features_restart))
    }

    fun resetFeatureStatesToDefault() {
        val defaults = WindowsFeatures.ALL.associate { it.id to it.defaultEnabled }
        saveFeatureStates(defaults)
    }

    fun downloadWindowsProgram(programId: String) {
        val app = getApplication<Application>()
        val program = (ProgramsCatalog.BASICS + ProgramsCatalog.EVERYDAY)
            .firstOrNull { it.id == programId } ?: return
        val root = RuntimeEnvironment.rootDir(app)
        val freeBytes = RuntimeEnvironment.availableStorageBytes(app)
        val needBytes = (program.mb + program.needsMb) * 1_000_000L
        if (freeBytes < needBytes) {
            _uiState.update {
                it.copy(
                    programDownloadStatus = app.getString(R.string.program_space, program.mb + program.needsMb)
                )
            }
            return
        }
        programJob?.cancel()
        _uiState.update {
            it.copy(
                programDownloadingId = program.id,
                programDownloadProgress = 0f,
                programDownloadStatus = app.getString(R.string.program_loading)
            )
        }
        programJob = viewModelScope.launch {
            try {
                ProgramsCatalog.downloadProgram(
                    ctx = app,
                    root = root,
                    program = program,
                    isCancelled = { !isActive },
                    onProgress = { done, total ->
                        val frac = if (total > 0) done.toFloat() / total else 0f
                        _uiState.update { it.copy(programDownloadProgress = frac) }
                    }
                )
                toast("${program.name} downloaded to ProgramData/PocketNT.")
                _uiState.update {
                    it.copy(
                        programDownloadingId = null,
                        programDownloadProgress = 1f,
                        programDownloadStatus = "Downloaded ${program.file} (${program.host()})."
                    )
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                _uiState.update { it.copy(programDownloadingId = null, programDownloadStatus = null) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        programDownloadingId = null,
                        programDownloadStatus = "${app.getString(R.string.program_failed, program.name)}: ${e.message}"
                    )
                }
            }
        }
    }

    fun cancelProgramDownload() {
        programJob?.cancel()
        programJob = null
        _uiState.update { it.copy(programDownloadingId = null, programDownloadStatus = null) }
    }

    private fun startCleanupScan() {
        _uiState.update { it.copy(cleanupScanning = true, cleanupDoing = false, cleanupFoundBytes = 0L) }
        viewModelScope.launch {
            val bytes = RuntimeEnvironment.scanCleanupBytes(getApplication())
            _uiState.update { it.copy(cleanupScanning = false, cleanupFoundBytes = bytes) }
        }
    }

    fun performCleanup() {
        val app = getApplication<Application>()
        _uiState.update { it.copy(cleanupDoing = true) }
        viewModelScope.launch {
            val freed = RuntimeEnvironment.executeCleanup(app)
            val label = android.text.format.Formatter.formatShortFileSize(app, freed)
            toast(app.getString(R.string.clean_done, label))
            _uiState.update { it.copy(cleanupDoing = false, activeDialog = ActiveDialog.NONE) }
        }
    }

    fun saveAndShareReport(onReady: (Uri?, String) -> Unit) {
        val app = getApplication<Application>()
        val summary = _uiState.value.reportText
        viewModelScope.launch {
            val (uri, fileName) = ReportBuilder.saveFullReport(app, summary)
            val note = if (uri == null) {
                app.getString(R.string.report_copied)
            } else {
                app.getString(R.string.report_attach, "${WindowsImage.FOLDER}/$fileName")
            }
            _uiState.update { it.copy(reportSavedNote = note) }
            onReady(uri, fileName)
        }
    }

    fun checkUpdatesNow() {
        val app = getApplication<Application>()
        _uiState.update { it.copy(updateChecking = true, updateResult = null) }
        viewModelScope.launch {
            val res = UpdatesChecker.check(app)
            if (res.latestVersion != null) {
                prefs.latestKnownVersion = res.latestVersion
                prefs.lastUpdateCheckMillis = System.currentTimeMillis()
            }
            _uiState.update {
                it.copy(
                    updateChecking = false,
                    updateResult = res,
                    latestKnownVersion = res.latestVersion?.takeIf { res.isNewer }
                )
            }
            refreshStarVisibility()
        }
    }

    fun toggleAutoUpdates() {
        val next = !_uiState.value.autoCheckUpdates
        prefs.autoCheckUpdates = next
        _uiState.update { it.copy(autoCheckUpdates = next) }
        toast(getApplication<Application>().getString(if (next) R.string.update_is_on else R.string.update_is_off))
    }

    fun skipUpdate(version: String) {
        prefs.skippedUpdateVersion = version
        _uiState.update { it.copy(activeDialog = ActiveDialog.NONE) }
    }

    fun closeStarCard() {
        prefs.starCardClosed = true
        refreshStarVisibility()
    }

    fun markStarGiven() {
        prefs.starGiven = true
        prefs.starCardClosed = true
        refreshStarVisibility()
        toast(getApplication<Application>().getString(R.string.star_thanks))
    }

    private fun refreshStarVisibility() {
        val given = prefs.starGiven
        val closed = prefs.starCardClosed
        val seen = prefs.desktopsSeenCount
        val hasUpdate = _uiState.value.latestKnownVersion != null
        _uiState.update {
            it.copy(
                showStarCard = !given && !closed && seen >= 3 && !hasUpdate,
                showStarLine = !given && closed
            )
        }
    }

    fun buildIssueUrl(title: String, isProgram: Boolean): String =
        ReportBuilder.issueFormUrl(getApplication(), prefs, _uiState.value.gpuStatus, title, isProgram)

    fun pinStartShortcut() {
        val app = getApplication<Application>()
        val sm = app.getSystemService(android.content.pm.ShortcutManager::class.java)
        if (sm == null || !sm.isRequestPinShortcutSupported) {
            toast(app.getString(R.string.no_shortcuts))
            return
        }
        val intent = Intent(app, AppsShortcutActivity::class.java).setAction(Intent.ACTION_MAIN)
        val info = android.content.pm.ShortcutInfo.Builder(app, "pocketnt_start")
            .setShortLabel(app.getString(R.string.apps_title))
            .setIcon(android.graphics.drawable.Icon.createWithResource(app, R.drawable.ic_start))
            .setIntent(intent)
            .build()
        sm.requestPinShortcut(info, null)
    }

    fun requestUsbPermission(drive: UsbOpticalDrive) {
        val app = getApplication<Application>()
        if (UsbOpticalHelper.hasPermission(app, drive)) {
            toast(app.getString(R.string.usb_connected, drive.summary()))
        } else {
            UsbOpticalHelper.requestPermission(app, drive)
        }
    }
}
