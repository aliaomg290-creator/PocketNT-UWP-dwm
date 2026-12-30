// CoreWindow, CoreDispatcher, and SwapChainPanel connected to PocketNT's DirectComposition and DWM compositor.
#include "winrt_base.hpp"

#include <cwchar>

namespace pntwinrt {

namespace {

// {79B9D5F2-879E-4B89-B1AD-7129F68E262E}
constexpr GUID kIID_ICoreWindow = {0x79B9D5F2, 0x879E, 0x4B89, {0xB1, 0xAD, 0x71, 0x29, 0xF6, 0x8E, 0x26, 0x2E}};
// {4D239005-3C2A-41B1-9022-536BB9CF93B1}
constexpr GUID kIID_ICoreWindowStatic = {0x4D239005, 0x3C2A, 0x41B1, {0x90, 0x22, 0x53, 0x6B, 0xB9, 0xCF, 0x93, 0xB1}};
// {60DB2FA8-B705-4FDE-A7D6-EBBBBB1891D3}
constexpr GUID kIID_ICoreDispatcher = {0x60DB2FA8, 0xB705, 0x4FDE, {0xA7, 0xD6, 0xEB, 0xBB, 0xBB, 0x18, 0x91, 0xD3}};
// {F92F19D2-3ADE-45A6-A20C-F6F1EA90554B} (ISwapChainPanelNative / ISwapChainBackgroundPanelNative)
constexpr GUID kIID_ISwapChainPanelNative = {0xF92F19D2, 0x3ADE, 0x45A6, {0xA2, 0x0C, 0xF6, 0xF1, 0xEA, 0x90, 0x55, 0x4B}};
// {63AAD0B8-7C24-40FF-85A8-640D944CC325} (Windows 10/11 SwapChainPanel ISwapChainPanelNative)
constexpr GUID kIID_ISwapChainPanelNativeWin10 = {0x63AAD0B8, 0x7C24, 0x40FF, {0x85, 0xA8, 0x64, 0x0D, 0x94, 0x4C, 0xC3, 0x25}};
// {D5A2F60C-37B2-44A2-937B-8D8EB9726821} (ISwapChainPanelNative2)
constexpr GUID kIID_ISwapChainPanelNative2 = {0xD5A2F60C, 0x37B2, 0x44A2, {0x93, 0x7B, 0x8D, 0x8E, 0xB9, 0x72, 0x68, 0x21}};
// {405B9D48-2F65-43D0-A10B-3B19D44A22E0}
constexpr GUID kIID_ISwapChainPanel = {0x405B9D48, 0x2F65, 0x43D0, {0xA1, 0x0B, 0x3B, 0x19, 0xD4, 0x4A, 0x22, 0xE0}};

// Minimal DirectComposition COM ABI matching Windows dcomp.dll.
// {C37EA93A-E7AA-450D-B16F-9746CB0407F3}
constexpr GUID kIID_IDCompositionDevice = {0xC37EA93A, 0xE7AA, 0x450D, {0xB1, 0x6F, 0x97, 0x46, 0xCB, 0x04, 0x07, 0xF3}};
// {04C78231-583D-4187-809E-38F31A8C3377} (IDXGISwapChain fallback IID check)

struct IDCompositionVisual : IUnknown {
    virtual HRESULT STDMETHODCALLTYPE SetOffsetXAnim(IUnknown*) = 0;
    virtual HRESULT STDMETHODCALLTYPE SetOffsetX(float offsetX) = 0;
    virtual HRESULT STDMETHODCALLTYPE SetOffsetYAnim(IUnknown*) = 0;
    virtual HRESULT STDMETHODCALLTYPE SetOffsetY(float offsetY) = 0;
    virtual HRESULT STDMETHODCALLTYPE SetTransform(const void* matrix) = 0;
    virtual HRESULT STDMETHODCALLTYPE SetTransformObj(IUnknown* transform) = 0;
    virtual HRESULT STDMETHODCALLTYPE SetTransformParent(IUnknown* visual) = 0;
    virtual HRESULT STDMETHODCALLTYPE SetEffect(IUnknown* effect) = 0;
    virtual HRESULT STDMETHODCALLTYPE SetBitmapInterpolationMode(uint32_t mode) = 0;
    virtual HRESULT STDMETHODCALLTYPE SetBorderMode(uint32_t mode) = 0;
    virtual HRESULT STDMETHODCALLTYPE SetClipRect(const void* rect) = 0;
    virtual HRESULT STDMETHODCALLTYPE SetClipObj(IUnknown* clip) = 0;
    virtual HRESULT STDMETHODCALLTYPE SetContent(IUnknown* content) = 0;
    virtual HRESULT STDMETHODCALLTYPE AddVisual(IDCompositionVisual* visual, BOOL insertAbove, IDCompositionVisual* referenceVisual) = 0;
    virtual HRESULT STDMETHODCALLTYPE RemoveVisual(IDCompositionVisual* visual) = 0;
    virtual HRESULT STDMETHODCALLTYPE RemoveAllVisuals() = 0;
    virtual HRESULT STDMETHODCALLTYPE SetCompositeMode(uint32_t mode) = 0;
};

struct IDCompositionTarget : IUnknown {
    virtual HRESULT STDMETHODCALLTYPE SetRoot(IDCompositionVisual* visual) = 0;
};

struct IDCompositionDevice : IUnknown {
    virtual HRESULT STDMETHODCALLTYPE Commit() = 0;
    virtual HRESULT STDMETHODCALLTYPE WaitForCommitCompletion() = 0;
    virtual HRESULT STDMETHODCALLTYPE GetFrameStatistics(void* statistics) = 0;
    virtual HRESULT STDMETHODCALLTYPE CreateTargetForHwnd(HWND hwnd, BOOL topmost, IDCompositionTarget** target) = 0;
    virtual HRESULT STDMETHODCALLTYPE CreateVisual(IDCompositionVisual** visual) = 0;
};

struct WinRtRect {
    float X, Y, Width, Height;
};
struct WinRtPoint {
    float X, Y;
};

struct IDispatchedHandler : IUnknown {
    virtual HRESULT STDMETHODCALLTYPE Invoke() = 0;
};

struct DwmMargins {
    int cxLeftWidth;
    int cxRightWidth;
    int cyTopHeight;
    int cyBottomHeight;
};

constexpr UINT WM_PNT_DISPATCH = WM_APP + 0x42;

SrwLock g_win_lock;
HWND g_core_hwnd = nullptr;
DWORD g_core_tid = 0;
IDCompositionDevice* g_dcomp_dev = nullptr;
IDCompositionTarget* g_dcomp_target = nullptr;
IDCompositionVisual* g_dcomp_root = nullptr;
std::atomic<bool> g_exit_requested{false};

void apply_dwm_chrome(HWND hwnd) {
    if (!hwnd) return;
    HMODULE dwm = GetModuleHandleW(L"dwmapi.dll");
    if (!dwm) dwm = LoadLibraryW(L"dwmapi.dll");
    if (!dwm) return;

    auto set_attr = reinterpret_cast<HRESULT(WINAPI*)(HWND, DWORD, LPCVOID, DWORD)>(
        reinterpret_cast<void*>(GetProcAddress(dwm, "DwmSetWindowAttribute")));
    auto extend_frame = reinterpret_cast<HRESULT(WINAPI*)(HWND, const DwmMargins*)>(
        reinterpret_cast<void*>(GetProcAddress(dwm, "DwmExtendFrameIntoClientArea")));

    if (extend_frame) {
        DwmMargins m{-1, -1, -1, -1};
        extend_frame(hwnd, &m);
    }
    if (set_attr) {
        DWORD round_pref = 2;   // DWMWCP_ROUND
        DWORD mica_type = 2;    // DWMSBT_MAINWINDOW (Mica)
        DWORD dark_mode = 1;
        set_attr(hwnd, 33 /*DWMWA_WINDOW_CORNER_PREFERENCE*/, &round_pref, sizeof(round_pref));
        set_attr(hwnd, 38 /*DWMWA_SYSTEMBACKDROP_TYPE*/, &mica_type, sizeof(mica_type));
        set_attr(hwnd, 20 /*DWMWA_USE_IMMERSIVE_DARK_MODE*/, &dark_mode, sizeof(dark_mode));
    }
}

void register_core_window_with_plm(HWND hwnd) {
    UwpSetCoreWindowReq req{};
    req.size = sizeof(req);
    req.flags = 0;
    req.hwnd = reinterpret_cast<uint64_t>(hwnd);
    uwp_ioctl(IOCTL_UWP_SET_CORE_WINDOW, &req, sizeof(req), nullptr, 0);
}

LRESULT CALLBACK core_wnd_proc(HWND hwnd, UINT msg, WPARAM wp, LPARAM lp) {
    switch (msg) {
        case WM_PNT_DISPATCH: {
            auto* cb = reinterpret_cast<IDispatchedHandler*>(lp);
            if (cb) {
                cb->Invoke();
                cb->Release();
            }
            return 0;
        }
        case WM_SIZE:
            if (g_dcomp_dev) g_dcomp_dev->Commit();
            return 0;
        case WM_CLOSE:
            g_exit_requested.store(true);
            DestroyWindow(hwnd);
            return 0;
        case WM_DESTROY:
            PostQuitMessage(0);
            return 0;
        default:
            return DefWindowProcW(hwnd, msg, wp, lp);
    }
}

// ---------------------------------------------------------------------------
// CoreDispatcher
// ---------------------------------------------------------------------------

struct ICoreDispatcher : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE get_HasThreadAccess(boolean* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE ProcessEvents(uint32_t options) = 0;
    virtual HRESULT STDMETHODCALLTYPE RunAsync(int32_t priority, IDispatchedHandler* handler, IUnknown** asyncAction) = 0;
    virtual HRESULT STDMETHODCALLTYPE RunIdleAsync(IUnknown* handler, IUnknown** asyncAction) = 0;
};

struct CoreDispatcherObj final : WinRtObject<ICoreDispatcher> {
    HWND hwnd;
    DWORD tid;

    CoreDispatcherObj(HWND h, DWORD t) : hwnd(h), tid(t) {}

    bool matches_iid(REFIID iid) const override { return IsEqualIID(iid, kIID_ICoreDispatcher); }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* n) override {
        return make_hstring_from_z(L"Windows.UI.Core.CoreDispatcher", n);
    }

    HRESULT STDMETHODCALLTYPE get_HasThreadAccess(boolean* value) override {
        if (!value) return E_POINTER;
        *value = (GetCurrentThreadId() == tid) ? 1 : 0;
        return S_OK;
    }

    HRESULT STDMETHODCALLTYPE ProcessEvents(uint32_t options) override {
        // 0: ProcessAllIfPresent, 1: ProcessOneAndAllPending, 2: ProcessOneIfPresent, 3: ProcessUntilQuit
        MSG msg{};
        if (options == 3) {
            while (!g_exit_requested.load() && GetMessageW(&msg, nullptr, 0, 0) > 0) {
                TranslateMessage(&msg);
                DispatchMessageW(&msg);
            }
            return S_OK;
        }
        while (PeekMessageW(&msg, nullptr, 0, 0, PM_REMOVE)) {
            if (msg.message == WM_QUIT) {
                g_exit_requested.store(true);
                break;
            }
            TranslateMessage(&msg);
            DispatchMessageW(&msg);
            if (options == 2) break;
        }
        return S_OK;
    }

    HRESULT STDMETHODCALLTYPE RunAsync(int32_t, IDispatchedHandler* handler, IUnknown** asyncAction) override {
        if (asyncAction) *asyncAction = nullptr;
        if (!handler) return E_INVALIDARG;
        if (!hwnd || !IsWindow(hwnd)) return E_FAIL;
        handler->AddRef();
        if (!PostMessageW(hwnd, WM_PNT_DISPATCH, 0, reinterpret_cast<LPARAM>(handler))) {
            handler->Release();
            return HRESULT_FROM_WIN32(GetLastError());
        }
        return S_OK;
    }

    HRESULT STDMETHODCALLTYPE RunIdleAsync(IUnknown* handler, IUnknown** asyncAction) override {
        return RunAsync(0, reinterpret_cast<IDispatchedHandler*>(handler), asyncAction);
    }
};

// ---------------------------------------------------------------------------
// CoreWindow
// ---------------------------------------------------------------------------

struct ICoreWindow : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE get_AutomationHostProvider(IInspectable** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Bounds(WinRtRect* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_CustomProperties(IUnknown** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Dispatcher(ICoreDispatcher** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_FlowDirection(uint32_t* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE put_FlowDirection(uint32_t value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_IsInputEnabled(boolean* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE put_IsInputEnabled(boolean value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_PointerCursor(IUnknown** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE put_PointerCursor(IUnknown* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_PointerPosition(WinRtPoint* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Visible(boolean* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE Activate() = 0;
    virtual HRESULT STDMETHODCALLTYPE Close() = 0;
    virtual HRESULT STDMETHODCALLTYPE GetAsyncKeyState(int32_t vk, uint32_t* state) = 0;
    virtual HRESULT STDMETHODCALLTYPE GetKeyState(int32_t vk, uint32_t* state) = 0;
    virtual HRESULT STDMETHODCALLTYPE ReleasePointerCapture() = 0;
    virtual HRESULT STDMETHODCALLTYPE SetPointerCapture() = 0;
    virtual HRESULT STDMETHODCALLTYPE add_Activated(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_Activated(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_AutomationProviderRequested(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_AutomationProviderRequested(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_CharacterReceived(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_CharacterReceived(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_Closed(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_Closed(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_InputEnabled(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_InputEnabled(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_KeyDown(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_KeyDown(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_KeyUp(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_KeyUp(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_PointerCaptureLost(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_PointerCaptureLost(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_PointerEntered(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_PointerEntered(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_PointerExited(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_PointerExited(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_PointerMoved(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_PointerMoved(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_PointerPressed(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_PointerPressed(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_PointerReleased(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_PointerReleased(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_TouchHitTesting(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_TouchHitTesting(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_PointerWheelChanged(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_PointerWheelChanged(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_SizeChanged(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_SizeChanged(EventRegistrationTokenCompat t) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_VisibilityChanged(IUnknown*, EventRegistrationTokenCompat* t) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_VisibilityChanged(EventRegistrationTokenCompat t) = 0;
};

struct CoreWindowObj final : WinRtObject<ICoreWindow> {
    HWND hwnd;
    DWORD tid;
    bool input_enabled = true;
    int64_t next_tok = 1;

    CoreWindowObj() {
        hwnd = pnt_create_or_get_core_window(L"PocketNT UWP", 1024, 680);
        tid = g_core_tid ? g_core_tid : GetCurrentThreadId();
    }

    bool matches_iid(REFIID iid) const override { return IsEqualIID(iid, kIID_ICoreWindow); }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* n) override {
        return make_hstring_from_z(L"Windows.UI.Core.CoreWindow", n);
    }

    HRESULT STDMETHODCALLTYPE get_AutomationHostProvider(IInspectable** v) override {
        if (v) *v = nullptr;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_Bounds(WinRtRect* v) override {
        if (!v) return E_POINTER;
        RECT r{};
        if (hwnd && GetClientRect(hwnd, &r)) {
            *v = {0.f, 0.f, static_cast<float>(r.right - r.left), static_cast<float>(r.bottom - r.top)};
        } else {
            *v = {0.f, 0.f, 1024.f, 680.f};
        }
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_CustomProperties(IUnknown** v) override {
        if (v) *v = nullptr;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_Dispatcher(ICoreDispatcher** v) override {
        if (!v) return E_POINTER;
        *v = new (std::nothrow) CoreDispatcherObj(hwnd, tid);
        return *v ? S_OK : E_OUTOFMEMORY;
    }
    HRESULT STDMETHODCALLTYPE get_FlowDirection(uint32_t* v) override {
        if (!v) return E_POINTER;
        *v = 0;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE put_FlowDirection(uint32_t) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE get_IsInputEnabled(boolean* v) override {
        if (!v) return E_POINTER;
        *v = input_enabled ? 1 : 0;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE put_IsInputEnabled(boolean v) override {
        input_enabled = v != 0;
        if (hwnd) EnableWindow(hwnd, input_enabled);
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_PointerCursor(IUnknown** v) override {
        if (v) *v = nullptr;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE put_PointerCursor(IUnknown*) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE get_PointerPosition(WinRtPoint* v) override {
        if (!v) return E_POINTER;
        POINT pt{};
        GetCursorPos(&pt);
        if (hwnd) ScreenToClient(hwnd, &pt);
        *v = {static_cast<float>(pt.x), static_cast<float>(pt.y)};
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_Visible(boolean* v) override {
        if (!v) return E_POINTER;
        *v = (hwnd && IsWindowVisible(hwnd)) ? 1 : 0;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE Activate() override {
        if (!hwnd) hwnd = pnt_create_or_get_core_window(L"PocketNT UWP", 1024, 680);
        if (hwnd) {
            ShowWindow(hwnd, SW_SHOWNORMAL);
            UpdateWindow(hwnd);
            SetForegroundWindow(hwnd);
            apply_dwm_chrome(hwnd);
            register_core_window_with_plm(hwnd);
        }
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE Close() override {
        if (hwnd) PostMessageW(hwnd, WM_CLOSE, 0, 0);
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE GetAsyncKeyState(int32_t vk, uint32_t* state) override {
        if (!state) return E_POINTER;
        SHORT s = ::GetAsyncKeyState(vk);
        *state = (s < 0) ? 1u : 0u;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE GetKeyState(int32_t vk, uint32_t* state) override {
        if (!state) return E_POINTER;
        SHORT s = ::GetKeyState(vk);
        *state = ((s < 0) ? 1u : 0u) | ((s & 1) ? 2u : 0u);
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE ReleasePointerCapture() override {
        ReleaseCapture();
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE SetPointerCapture() override {
        if (hwnd) SetCapture(hwnd);
        return S_OK;
    }

    HRESULT reg_noop(EventRegistrationTokenCompat* t) {
        if (t) t->value = next_tok++;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE add_Activated(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_Activated(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_AutomationProviderRequested(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_AutomationProviderRequested(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_CharacterReceived(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_CharacterReceived(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_Closed(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_Closed(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_InputEnabled(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_InputEnabled(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_KeyDown(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_KeyDown(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_KeyUp(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_KeyUp(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_PointerCaptureLost(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_PointerCaptureLost(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_PointerEntered(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_PointerEntered(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_PointerExited(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_PointerExited(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_PointerMoved(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_PointerMoved(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_PointerPressed(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_PointerPressed(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_PointerReleased(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_PointerReleased(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_TouchHitTesting(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_TouchHitTesting(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_PointerWheelChanged(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_PointerWheelChanged(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_SizeChanged(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_SizeChanged(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE add_VisibilityChanged(IUnknown*, EventRegistrationTokenCompat* t) override { return reg_noop(t); }
    HRESULT STDMETHODCALLTYPE remove_VisibilityChanged(EventRegistrationTokenCompat) override { return S_OK; }
};

struct CoreWindowFactory final : IActivationFactory {
    struct StaticsVtbl {
        HRESULT (STDMETHODCALLTYPE* QueryInterface)(StaticsVtbl**, REFIID, void**);
        ULONG (STDMETHODCALLTYPE* AddRef)(StaticsVtbl**);
        ULONG (STDMETHODCALLTYPE* Release)(StaticsVtbl**);
        HRESULT (STDMETHODCALLTYPE* GetIids)(StaticsVtbl**, ULONG*, IID**);
        HRESULT (STDMETHODCALLTYPE* GetRuntimeClassName)(StaticsVtbl**, HSTRING*);
        HRESULT (STDMETHODCALLTYPE* GetTrustLevel)(StaticsVtbl**, TrustLevel*);
        HRESULT (STDMETHODCALLTYPE* GetForCurrentThread)(StaticsVtbl**, ICoreWindow** out);
    };

    static HRESULT STDMETHODCALLTYPE statics_qi(StaticsVtbl**, REFIID iid, void** out);
    static ULONG STDMETHODCALLTYPE statics_addref(StaticsVtbl**) { return 2; }
    static ULONG STDMETHODCALLTYPE statics_release(StaticsVtbl**) { return 1; }
    static HRESULT STDMETHODCALLTYPE statics_iids(StaticsVtbl**, ULONG* c, IID** p) {
        if (!c || !p) return E_POINTER;
        *c = 0; *p = nullptr;
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE statics_name(StaticsVtbl**, HSTRING* n) {
        return make_hstring_from_z(L"Windows.UI.Core.CoreWindow", n);
    }
    static HRESULT STDMETHODCALLTYPE statics_trust(StaticsVtbl**, TrustLevel* t) {
        if (!t) return E_POINTER;
        *t = BaseTrust;
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE statics_current(StaticsVtbl**, ICoreWindow** out) {
        if (!out) return E_POINTER;
        *out = new (std::nothrow) CoreWindowObj();
        return *out ? S_OK : E_OUTOFMEMORY;
    }

    static inline StaticsVtbl s_statics = {
        statics_qi, statics_addref, statics_release, statics_iids, statics_name, statics_trust, statics_current
    };
    StaticsVtbl* statics_iface = &s_statics;

    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID iid, void** out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        if (IsEqualIID(iid, IID_IUnknown) || IsEqualIID(iid, IID_IInspectable) || IsEqualIID(iid, IID_IActivationFactory)) {
            *out = static_cast<IActivationFactory*>(this);
            return S_OK;
        }
        if (IsEqualIID(iid, kIID_ICoreWindowStatic)) {
            *out = &statics_iface;
            return S_OK;
        }
        return E_NOINTERFACE;
    }
    ULONG STDMETHODCALLTYPE AddRef() override { return 2; }
    ULONG STDMETHODCALLTYPE Release() override { return 1; }
    HRESULT STDMETHODCALLTYPE GetIids(ULONG* c, IID** p) override {
        if (!c || !p) return E_POINTER;
        *c = 0; *p = nullptr;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* n) override {
        return make_hstring_from_z(L"Windows.UI.Core.CoreWindow", n);
    }
    HRESULT STDMETHODCALLTYPE GetTrustLevel(TrustLevel* t) override {
        if (!t) return E_POINTER;
        *t = BaseTrust;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE ActivateInstance(IInspectable** out) override {
        if (!out) return E_POINTER;
        *out = new (std::nothrow) CoreWindowObj();
        return *out ? S_OK : E_OUTOFMEMORY;
    }
} g_core_window_factory;

HRESULT STDMETHODCALLTYPE CoreWindowFactory::statics_qi(StaticsVtbl**, REFIID iid, void** out) {
    return g_core_window_factory.QueryInterface(iid, out);
}

// ---------------------------------------------------------------------------
// SwapChainPanel (IInspectable + ISwapChainPanelNative DirectComposition bridge)
// ---------------------------------------------------------------------------

struct ISwapChainPanelNative : IUnknown {
    virtual HRESULT STDMETHODCALLTYPE SetSwapChain(IDXGISwapChain* swapChain) = 0;
};

struct SwapChainPanelObj final : IInspectable {
    std::atomic<ULONG> refs{1};
    IDXGISwapChain* current_chain = nullptr;
    IDCompositionVisual* panel_visual = nullptr;

    struct NativeVtbl {
        HRESULT (STDMETHODCALLTYPE* QueryInterface)(NativeVtbl** self, REFIID iid, void** out);
        ULONG (STDMETHODCALLTYPE* AddRef)(NativeVtbl** self);
        ULONG (STDMETHODCALLTYPE* Release)(NativeVtbl** self);
        HRESULT (STDMETHODCALLTYPE* SetSwapChain)(NativeVtbl** self, IDXGISwapChain* swapChain);
    };

    struct NativeBox {
        const NativeVtbl* vtbl;
        SwapChainPanelObj* owner;
    };

    static HRESULT STDMETHODCALLTYPE native_qi(NativeVtbl** self, REFIID iid, void** out) {
        return reinterpret_cast<NativeBox*>(self)->owner->QueryInterface(iid, out);
    }
    static ULONG STDMETHODCALLTYPE native_addref(NativeVtbl** self) {
        return reinterpret_cast<NativeBox*>(self)->owner->AddRef();
    }
    static ULONG STDMETHODCALLTYPE native_release(NativeVtbl** self) {
        return reinterpret_cast<NativeBox*>(self)->owner->Release();
    }
    static HRESULT STDMETHODCALLTYPE native_set_chain(NativeVtbl** self, IDXGISwapChain* chain) {
        return reinterpret_cast<NativeBox*>(self)->owner->bind_swap_chain(chain);
    }

    static inline const NativeVtbl s_native_vtbl = {
        native_qi, native_addref, native_release, native_set_chain
    };
    NativeBox native_box{&s_native_vtbl, this};

    ~SwapChainPanelObj() {
        if (current_chain) current_chain->Release();
        if (panel_visual) panel_visual->Release();
    }

    HRESULT bind_swap_chain(IDXGISwapChain* swapChain) {
        HWND hwnd = pnt_create_or_get_core_window(L"PocketNT UWP", 1024, 680);
        if (!hwnd) return E_FAIL;

        if (current_chain) {
            current_chain->Release();
            current_chain = nullptr;
        }
        if (swapChain) {
            swapChain->AddRef();
            current_chain = swapChain;
        }

        if (!swapChain) {
            if (panel_visual) panel_visual->SetContent(nullptr);
            if (g_dcomp_dev) g_dcomp_dev->Commit();
            return S_OK;
        }

        // Load dcomp.dll dynamically and bind IDXGISwapChain directly into DirectComposition -> win32k/dcomp.cpp -> DWM!
        HMODULE dcomp_mod = GetModuleHandleW(L"dcomp.dll");
        if (!dcomp_mod) dcomp_mod = LoadLibraryW(L"dcomp.dll");
        if (!dcomp_mod) return HRESULT_FROM_WIN32(GetLastError());

        using FnCreateDev = HRESULT(WINAPI*)(IDXGIDevice*, REFIID, void**);
        auto create_dev = reinterpret_cast<FnCreateDev>(reinterpret_cast<void*>(
            GetProcAddress(dcomp_mod, "DCompositionCreateDevice")));
        if (!create_dev) return E_NOTIMPL;

        SrwGuard lk(g_win_lock);
        if (!g_dcomp_dev) {
            IDXGIDevice* dxgi_dev = nullptr;
            swapChain->GetDevice(__uuidof(IDXGIDevice), reinterpret_cast<void**>(&dxgi_dev));
            HRESULT hr = create_dev(dxgi_dev, kIID_IDCompositionDevice, reinterpret_cast<void**>(&g_dcomp_dev));
            if (dxgi_dev) dxgi_dev->Release();
            if (FAILED(hr) || !g_dcomp_dev) return FAILED(hr) ? hr : E_FAIL;
        }

        if (!g_dcomp_target) {
            HRESULT hr = g_dcomp_dev->CreateTargetForHwnd(hwnd, TRUE, &g_dcomp_target);
            if (FAILED(hr) || !g_dcomp_target) return FAILED(hr) ? hr : E_FAIL;
        }
        if (!g_dcomp_root) {
            HRESULT hr = g_dcomp_dev->CreateVisual(&g_dcomp_root);
            if (FAILED(hr) || !g_dcomp_root) return FAILED(hr) ? hr : E_FAIL;
            g_dcomp_target->SetRoot(g_dcomp_root);
        }
        if (!panel_visual) {
            HRESULT hr = g_dcomp_dev->CreateVisual(&panel_visual);
            if (FAILED(hr) || !panel_visual) return FAILED(hr) ? hr : E_FAIL;
            g_dcomp_root->AddVisual(panel_visual, TRUE, nullptr);
        }

        HRESULT hr = panel_visual->SetContent(swapChain);
        if (SUCCEEDED(hr)) {
            hr = g_dcomp_dev->Commit();
        }
        return hr;
    }

    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID iid, void** out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        if (IsEqualIID(iid, IID_IUnknown) || IsEqualIID(iid, IID_IInspectable) || IsEqualIID(iid, kIID_ISwapChainPanel)) {
            *out = static_cast<IInspectable*>(this);
            AddRef();
            return S_OK;
        }
        if (IsEqualIID(iid, kIID_ISwapChainPanelNative) ||
            IsEqualIID(iid, kIID_ISwapChainPanelNativeWin10)) {
            *out = &native_box;
            AddRef();
            return S_OK;
        }
        return E_NOINTERFACE;
    }
    ULONG STDMETHODCALLTYPE AddRef() override { return ++refs; }
    ULONG STDMETHODCALLTYPE Release() override {
        ULONG r = --refs;
        if (r == 0) delete this;
        return r;
    }
    HRESULT STDMETHODCALLTYPE GetIids(ULONG* c, IID** p) override {
        if (!c || !p) return E_POINTER;
        *c = 0; *p = nullptr;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* n) override {
        return make_hstring_from_z(L"Windows.UI.Xaml.Controls.SwapChainPanel", n);
    }
    HRESULT STDMETHODCALLTYPE GetTrustLevel(TrustLevel* t) override {
        if (!t) return E_POINTER;
        *t = BaseTrust;
        return S_OK;
    }
};

struct SwapChainPanelFactory final : IActivationFactory {
    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID iid, void** out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        if (IsEqualIID(iid, IID_IUnknown) || IsEqualIID(iid, IID_IInspectable) || IsEqualIID(iid, IID_IActivationFactory)) {
            *out = static_cast<IActivationFactory*>(this);
            return S_OK;
        }
        return E_NOINTERFACE;
    }
    ULONG STDMETHODCALLTYPE AddRef() override { return 2; }
    ULONG STDMETHODCALLTYPE Release() override { return 1; }
    HRESULT STDMETHODCALLTYPE GetIids(ULONG* c, IID** p) override {
        if (!c || !p) return E_POINTER;
        *c = 0; *p = nullptr;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* n) override {
        return make_hstring_from_z(L"Windows.UI.Xaml.Controls.SwapChainPanel", n);
    }
    HRESULT STDMETHODCALLTYPE GetTrustLevel(TrustLevel* t) override {
        if (!t) return E_POINTER;
        *t = BaseTrust;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE ActivateInstance(IInspectable** out) override {
        if (!out) return E_POINTER;
        *out = new (std::nothrow) SwapChainPanelObj();
        return *out ? S_OK : E_OUTOFMEMORY;
    }
} g_swapchain_panel_factory;

}  // namespace

HWND pnt_create_or_get_core_window(const wchar_t* title, int width, int height) {
    SrwGuard lk(g_win_lock);
    if (g_core_hwnd && IsWindow(g_core_hwnd)) return g_core_hwnd;

    static const wchar_t kClassName[] = L"PocketNT.CoreWindow";
    WNDCLASSEXW wc{};
    wc.cbSize = sizeof(wc);
    wc.style = CS_HREDRAW | CS_VREDRAW;
    wc.lpfnWndProc = core_wnd_proc;
    wc.hInstance = GetModuleHandleW(nullptr);
    wc.hCursor = LoadCursorW(nullptr, IDC_ARROW);
    wc.hbrBackground = reinterpret_cast<HBRUSH>(GetStockObject(BLACK_BRUSH));
    wc.lpszClassName = kClassName;
    RegisterClassExW(&wc);

    RECT wr{0, 0, width, height};
    AdjustWindowRectEx(&wr, WS_OVERLAPPEDWINDOW, FALSE, WS_EX_NOREDIRECTIONBITMAP);
    g_core_hwnd = CreateWindowExW(
        WS_EX_APPWINDOW | WS_EX_NOREDIRECTIONBITMAP,
        kClassName,
        title ? title : L"PocketNT UWP",
        WS_OVERLAPPEDWINDOW | WS_VISIBLE,
        CW_USEDEFAULT, CW_USEDEFAULT,
        wr.right - wr.left, wr.bottom - wr.top,
        nullptr, nullptr, wc.hInstance, nullptr);

    if (g_core_hwnd) {
        g_core_tid = GetCurrentThreadId();
        apply_dwm_chrome(g_core_hwnd);
        register_core_window_with_plm(g_core_hwnd);
    }
    return g_core_hwnd;
}

void pnt_run_core_window_loop() {
    g_exit_requested.store(false);
    MSG msg{};
    while (!g_exit_requested.load() && GetMessageW(&msg, nullptr, 0, 0) > 0) {
        TranslateMessage(&msg);
        DispatchMessageW(&msg);
    }
}

void pnt_request_core_window_exit() {
    g_exit_requested.store(true);
    HWND h = g_core_hwnd;
    if (h && IsWindow(h)) PostMessageW(h, WM_CLOSE, 0, 0);
}

IActivationFactory* get_core_window_factory(const wchar_t* class_id) {
    if (!class_id) return nullptr;
    if (std::wcscmp(class_id, L"Windows.UI.Core.CoreWindow") == 0) return &g_core_window_factory;
    if (std::wcscmp(class_id, L"Windows.UI.Xaml.Controls.SwapChainPanel") == 0) return &g_swapchain_panel_factory;
    return nullptr;
}

}  // namespace pntwinrt
