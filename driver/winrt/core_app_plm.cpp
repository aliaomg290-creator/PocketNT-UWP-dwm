// Windows.ApplicationModel.Core.CoreApplication and Process Lifetime Management (PLM)
// Suspending/Resuming/Deferral runtime connected to \Device\PntUwp.
#include "winrt_base.hpp"

#include <cwchar>

namespace pntwinrt {

namespace {

// {0AACF7A4-5E1D-49DF-8034-FB6A68BC5ED1}
constexpr GUID kIID_ICoreApplication = {0x0AACF7A4, 0x5E1D, 0x49DF, {0x80, 0x34, 0xFB, 0x6A, 0x68, 0xBC, 0x5E, 0xD1}};
// {998681FB-1AB6-4B7F-BE4A-9A0645224C04}
constexpr GUID kIID_ICoreApplication2 = {0x998681FB, 0x1AB6, 0x4B7F, {0xBE, 0x4A, 0x9A, 0x06, 0x45, 0x22, 0x4C, 0x04}};
// {CF86461D-261E-4B72-9ACD-44ED2ACE6A29}
constexpr GUID kIID_ICoreApplicationExit = {0xCF86461D, 0x261E, 0x4B72, {0x9A, 0xCD, 0x44, 0xED, 0x2A, 0xCE, 0x6A, 0x29}};
// {638BB2DB-451D-4661-B099-414F34FFB9F1}
constexpr GUID kIID_ICoreApplicationView = {0x638BB2DB, 0x451D, 0x4661, {0xB0, 0x99, 0x41, 0x4F, 0x34, 0xFF, 0xB9, 0xF1}};
// {96061C05-2DBA-4D08-B0BD-2B30A131C6AA}
constexpr GUID kIID_ISuspendingEventArgs = {0x96061C05, 0x2DBA, 0x4D08, {0xB0, 0xBD, 0x2B, 0x30, 0xA1, 0x31, 0xC6, 0xAA}};
// {9DA4CA41-20E1-4E9B-9F65-A9F435340C3A}
constexpr GUID kIID_ISuspendingOperation = {0x9DA4CA41, 0x20E1, 0x4E9B, {0x9F, 0x65, 0xA9, 0xF4, 0x35, 0x34, 0x0C, 0x3A}};
// {59140509-8BC9-4EB4-B636-DABDC4F46F66}
constexpr GUID kIID_ISuspendingDeferral = {0x59140509, 0x8BC9, 0x4EB4, {0xB6, 0x36, 0xDA, 0xBD, 0xC4, 0xF4, 0x6F, 0x66}};
// {79B9D5F2-879E-4B89-B1AD-7129F68E262E}
constexpr GUID kIID_ICoreWindow = {0x79B9D5F2, 0x879E, 0x4B89, {0xB1, 0xAD, 0x71, 0x29, 0xF6, 0x8E, 0x26, 0x2E}};

// WinRT generic handler ABI (IUnknown::QueryInterface, AddRef, Release, Invoke(sender, args)).
struct EventHandlerRaw : IUnknown {
    virtual HRESULT STDMETHODCALLTYPE Invoke(IInspectable* sender, IInspectable* args) = 0;
};

struct IFrameworkView : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE Initialize(IInspectable* applicationView) = 0;
    virtual HRESULT STDMETHODCALLTYPE SetWindow(IInspectable* window) = 0;
    virtual HRESULT STDMETHODCALLTYPE Load(HSTRING entryPoint) = 0;
    virtual HRESULT STDMETHODCALLTYPE Run() = 0;
    virtual HRESULT STDMETHODCALLTYPE Uninitialize() = 0;
};

struct IFrameworkViewSource : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE CreateView(IFrameworkView** viewProvider) = 0;
};

struct ISuspendingDeferral : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE Complete() = 0;
};

struct ISuspendingOperation : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE GetDeferral(ISuspendingDeferral** deferral) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Deadline(int64_t* value) = 0;
};

struct ISuspendingEventArgs : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE get_SuspendingOperation(ISuspendingOperation** value) = 0;
};

struct HandlerSlot {
    int64_t token;
    EventHandlerRaw* handler;
};

SrwLock g_plm_lock;
std::vector<HandlerSlot> g_suspending_handlers;
std::vector<HandlerSlot> g_resuming_handlers;
std::vector<HandlerSlot> g_entered_bg_handlers;
std::vector<HandlerSlot> g_leaving_bg_handlers;
int64_t g_next_token = 1;
HANDLE g_plm_thread = nullptr;
std::atomic<bool> g_plm_stop{false};

void send_plm_ack(uint32_t ev_mask, int32_t deferral_delta) {
    UwpPlmAckReq req{};
    req.size = sizeof(req);
    req.ev_mask = ev_mask;
    req.deferral_delta = deferral_delta;
    uwp_ioctl(IOCTL_UWP_PLM_ACK, &req, sizeof(req), nullptr, 0);
}

struct SuspendingDeferralObj final : WinRtObject<ISuspendingDeferral> {
    std::atomic<bool> completed{false};

    SuspendingDeferralObj() {
        send_plm_ack(0, +1);
    }

    ~SuspendingDeferralObj() override {
        if (!completed.exchange(true)) {
            send_plm_ack(0, -1);
        }
    }

    bool matches_iid(REFIID iid) const override { return IsEqualIID(iid, kIID_ISuspendingDeferral); }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* n) override {
        return make_hstring_from_z(L"Windows.ApplicationModel.SuspendingDeferral", n);
    }

    HRESULT STDMETHODCALLTYPE Complete() override {
        if (!completed.exchange(true)) {
            send_plm_ack(0, -1);
        }
        return S_OK;
    }
};

struct SuspendingOperationObj final : WinRtObject<ISuspendingOperation> {
    uint64_t deadline_ms;
    explicit SuspendingOperationObj(uint64_t ms) : deadline_ms(ms) {}

    bool matches_iid(REFIID iid) const override { return IsEqualIID(iid, kIID_ISuspendingOperation); }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* n) override {
        return make_hstring_from_z(L"Windows.ApplicationModel.SuspendingOperation", n);
    }

    HRESULT STDMETHODCALLTYPE GetDeferral(ISuspendingDeferral** deferral) override {
        if (!deferral) return E_POINTER;
        *deferral = new (std::nothrow) SuspendingDeferralObj();
        return *deferral ? S_OK : E_OUTOFMEMORY;
    }

    HRESULT STDMETHODCALLTYPE get_Deadline(int64_t* value) override {
        if (!value) return E_POINTER;
        FILETIME ft{};
        GetSystemTimeAsFileTime(&ft);
        int64_t now_100ns = (static_cast<int64_t>(ft.dwHighDateTime) << 32) | ft.dwLowDateTime;
        // Convert remaining window to Windows DateTime (100ns intervals since 1601).
        *value = now_100ns + 50000000LL;
        (void)deadline_ms;
        return S_OK;
    }
};

struct SuspendingEventArgsObj final : WinRtObject<ISuspendingEventArgs> {
    uint64_t deadline_ms;
    explicit SuspendingEventArgsObj(uint64_t ms) : deadline_ms(ms) {}

    bool matches_iid(REFIID iid) const override { return IsEqualIID(iid, kIID_ISuspendingEventArgs); }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* n) override {
        return make_hstring_from_z(L"Windows.ApplicationModel.SuspendingEventArgs", n);
    }

    HRESULT STDMETHODCALLTYPE get_SuspendingOperation(ISuspendingOperation** value) override {
        if (!value) return E_POINTER;
        *value = new (std::nothrow) SuspendingOperationObj(deadline_ms);
        return *value ? S_OK : E_OUTOFMEMORY;
    }
};

struct EmptyEventArgsObj final : WinRtObject<IInspectable> {
    const wchar_t* cls;
    explicit EmptyEventArgsObj(const wchar_t* c) : cls(c) {}
    bool matches_iid(REFIID) const override { return false; }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* n) override {
        return make_hstring_from_z(cls, n);
    }
};

std::vector<EventHandlerRaw*> snapshot_handlers(std::vector<HandlerSlot>& vec) {
    SrwGuard lk(g_plm_lock);
    std::vector<EventHandlerRaw*> out;
    out.reserve(vec.size());
    for (const auto& s : vec) {
        if (s.handler) {
            s.handler->AddRef();
            out.push_back(s.handler);
        }
    }
    return out;
}

void release_snapshot(std::vector<EventHandlerRaw*>& vec) {
    for (auto* h : vec) {
        if (h) h->Release();
    }
}

void remove_handler(std::vector<HandlerSlot>& vec, EventRegistrationTokenCompat tok) {
    SrwGuard lk(g_plm_lock);
    for (size_t i = 0; i < vec.size(); ++i) {
        if (vec[i].token == tok.value) {
            if (vec[i].handler) vec[i].handler->Release();
            vec.erase(vec.begin() + static_cast<ptrdiff_t>(i));
            return;
        }
    }
}

int64_t add_handler(std::vector<HandlerSlot>& vec, IUnknown* raw) {
    if (!raw) return 0;
    raw->AddRef();
    SrwGuard lk(g_plm_lock);
    int64_t id = g_next_token++;
    vec.push_back({id, static_cast<EventHandlerRaw*>(raw)});
    return id;
}

struct CoreAppViewObj final : WinRtObject<IInspectable> {
    bool matches_iid(REFIID iid) const override { return IsEqualIID(iid, kIID_ICoreApplicationView); }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* n) override {
        return make_hstring_from_z(L"Windows.ApplicationModel.Core.CoreApplicationView", n);
    }
};

DWORD WINAPI plm_monitor_proc(void*) {
    while (!g_plm_stop.load()) {
        uint32_t timeout_ms = 5000;
        UwpPlmEvent ev{};
        DWORD got = 0;
        if (!uwp_ioctl(IOCTL_UWP_PLM_POLL, &timeout_ms, sizeof(timeout_ms), &ev, sizeof(ev), &got)) {
            Sleep(250);
            continue;
        }
        if (got < sizeof(ev) || ev.pending_mask == 0) continue;

        if (ev.pending_mask & kPlmEvEnteredBackground) {
            auto handlers = snapshot_handlers(g_entered_bg_handlers);
            auto* args = new (std::nothrow) EmptyEventArgsObj(L"Windows.ApplicationModel.EnteredBackgroundEventArgs");
            for (auto* h : handlers) h->Invoke(nullptr, args);
            if (args) args->Release();
            release_snapshot(handlers);
            send_plm_ack(kPlmEvEnteredBackground, 0);
        }

        if (ev.pending_mask & kPlmEvSuspending) {
            auto handlers = snapshot_handlers(g_suspending_handlers);
            auto* args = new (std::nothrow) SuspendingEventArgsObj(ev.deadline_ms);
            for (auto* h : handlers) h->Invoke(nullptr, args);
            if (args) args->Release();
            release_snapshot(handlers);
            // If all handlers returned without acquiring a deferral (or deferrals already completed),
            // this clears kPlmEvSuspending and lets the kernel suspend the process via SIGSTOP.
            send_plm_ack(kPlmEvSuspending, 0);
        }

        if (ev.pending_mask & kPlmEvResuming) {
            auto handlers = snapshot_handlers(g_resuming_handlers);
            for (auto* h : handlers) h->Invoke(nullptr, nullptr);
            release_snapshot(handlers);
            send_plm_ack(kPlmEvResuming, 0);
        }

        if (ev.pending_mask & kPlmEvLeavingBackground) {
            auto handlers = snapshot_handlers(g_leaving_bg_handlers);
            auto* args = new (std::nothrow) EmptyEventArgsObj(L"Windows.ApplicationModel.LeavingBackgroundEventArgs");
            for (auto* h : handlers) h->Invoke(nullptr, args);
            if (args) args->Release();
            release_snapshot(handlers);
            send_plm_ack(kPlmEvLeavingBackground, 0);
        }

        if (ev.pending_mask & kPlmEvTerminating) {
            pnt_request_core_window_exit();
            send_plm_ack(kPlmEvTerminating, 0);
            break;
        }
    }
    return 0;
}

// ---------------------------------------------------------------------------
// CoreApplication singleton factory (ICoreApplication + ICoreApplication2 + Exit)
// ---------------------------------------------------------------------------

struct ICoreApplication : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE get_Id(HSTRING* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_Suspending(IUnknown* handler, EventRegistrationTokenCompat* token) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_Suspending(EventRegistrationTokenCompat token) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_Resuming(IUnknown* handler, EventRegistrationTokenCompat* token) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_Resuming(EventRegistrationTokenCompat token) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Properties(IUnknown** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE GetCurrentView(IInspectable** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE Run(IFrameworkViewSource* viewSource) = 0;
    virtual HRESULT STDMETHODCALLTYPE RunWithActivationFactories(IUnknown* activationFactoryCallback) = 0;
};

struct CoreApplicationFactory final : IActivationFactory {
    struct App1Vtbl {
        HRESULT (STDMETHODCALLTYPE* QueryInterface)(App1Vtbl**, REFIID, void**);
        ULONG (STDMETHODCALLTYPE* AddRef)(App1Vtbl**);
        ULONG (STDMETHODCALLTYPE* Release)(App1Vtbl**);
        HRESULT (STDMETHODCALLTYPE* GetIids)(App1Vtbl**, ULONG*, IID**);
        HRESULT (STDMETHODCALLTYPE* GetRuntimeClassName)(App1Vtbl**, HSTRING*);
        HRESULT (STDMETHODCALLTYPE* GetTrustLevel)(App1Vtbl**, TrustLevel*);
        HRESULT (STDMETHODCALLTYPE* get_Id)(App1Vtbl**, HSTRING* value);
        HRESULT (STDMETHODCALLTYPE* add_Suspending)(App1Vtbl**, IUnknown* handler, EventRegistrationTokenCompat* token);
        HRESULT (STDMETHODCALLTYPE* remove_Suspending)(App1Vtbl**, EventRegistrationTokenCompat token);
        HRESULT (STDMETHODCALLTYPE* add_Resuming)(App1Vtbl**, IUnknown* handler, EventRegistrationTokenCompat* token);
        HRESULT (STDMETHODCALLTYPE* remove_Resuming)(App1Vtbl**, EventRegistrationTokenCompat token);
        HRESULT (STDMETHODCALLTYPE* get_Properties)(App1Vtbl**, IUnknown** value);
        HRESULT (STDMETHODCALLTYPE* GetCurrentView)(App1Vtbl**, IInspectable** value);
        HRESULT (STDMETHODCALLTYPE* Run)(App1Vtbl**, IFrameworkViewSource* viewSource);
        HRESULT (STDMETHODCALLTYPE* RunWithActivationFactories)(App1Vtbl**, IUnknown* callback);
    };

    struct App2Vtbl {
        HRESULT (STDMETHODCALLTYPE* QueryInterface)(App2Vtbl**, REFIID, void**);
        ULONG (STDMETHODCALLTYPE* AddRef)(App2Vtbl**);
        ULONG (STDMETHODCALLTYPE* Release)(App2Vtbl**);
        HRESULT (STDMETHODCALLTYPE* GetIids)(App2Vtbl**, ULONG*, IID**);
        HRESULT (STDMETHODCALLTYPE* GetRuntimeClassName)(App2Vtbl**, HSTRING*);
        HRESULT (STDMETHODCALLTYPE* GetTrustLevel)(App2Vtbl**, TrustLevel*);
        HRESULT (STDMETHODCALLTYPE* add_EnteredBackground)(App2Vtbl**, IUnknown* handler, EventRegistrationTokenCompat* tok);
        HRESULT (STDMETHODCALLTYPE* remove_EnteredBackground)(App2Vtbl**, EventRegistrationTokenCompat tok);
        HRESULT (STDMETHODCALLTYPE* add_LeavingBackground)(App2Vtbl**, IUnknown* handler, EventRegistrationTokenCompat* tok);
        HRESULT (STDMETHODCALLTYPE* remove_LeavingBackground)(App2Vtbl**, EventRegistrationTokenCompat tok);
        HRESULT (STDMETHODCALLTYPE* EnablePrelaunch)(App2Vtbl**, boolean);
    };

    struct ExitVtbl {
        HRESULT (STDMETHODCALLTYPE* QueryInterface)(ExitVtbl**, REFIID, void**);
        ULONG (STDMETHODCALLTYPE* AddRef)(ExitVtbl**);
        ULONG (STDMETHODCALLTYPE* Release)(ExitVtbl**);
        HRESULT (STDMETHODCALLTYPE* GetIids)(ExitVtbl**, ULONG*, IID**);
        HRESULT (STDMETHODCALLTYPE* GetRuntimeClassName)(ExitVtbl**, HSTRING*);
        HRESULT (STDMETHODCALLTYPE* GetTrustLevel)(ExitVtbl**, TrustLevel*);
        HRESULT (STDMETHODCALLTYPE* Exit)(ExitVtbl**);
        HRESULT (STDMETHODCALLTYPE* add_Exiting)(ExitVtbl**, IUnknown*, EventRegistrationTokenCompat* tok);
        HRESULT (STDMETHODCALLTYPE* remove_Exiting)(ExitVtbl**, EventRegistrationTokenCompat tok);
    };

    static HRESULT STDMETHODCALLTYPE app1_qi(App1Vtbl**, REFIID iid, void** out);
    static HRESULT STDMETHODCALLTYPE app2_qi(App2Vtbl**, REFIID iid, void** out);
    static HRESULT STDMETHODCALLTYPE exit_qi(ExitVtbl**, REFIID iid, void** out);
    static ULONG STDMETHODCALLTYPE keep_ref(void*) { return 2; }
    static ULONG STDMETHODCALLTYPE drop_ref(void*) { return 1; }
    static HRESULT STDMETHODCALLTYPE noop_iids(void*, ULONG* c, IID** p) {
        if (!c || !p) return E_POINTER;
        *c = 0; *p = nullptr;
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE class_name(void*, HSTRING* n) {
        return make_hstring_from_z(L"Windows.ApplicationModel.Core.CoreApplication", n);
    }
    static HRESULT STDMETHODCALLTYPE trust_base(void*, TrustLevel* t) {
        if (!t) return E_POINTER;
        *t = BaseTrust;
        return S_OK;
    }

    static HRESULT STDMETHODCALLTYPE app1_get_id(App1Vtbl**, HSTRING* value) {
        UwpPackageInfo info{};
        if (uwp_ioctl(IOCTL_UWP_QUERY_PACKAGE, nullptr, 0, &info, sizeof(info)) && info.app_id[0]) {
            return make_hstring_from_char16(info.app_id, value);
        }
        return make_hstring_from_z(L"App", value);
    }
    static HRESULT STDMETHODCALLTYPE app1_add_susp(App1Vtbl**, IUnknown* handler, EventRegistrationTokenCompat* token) {
        if (!handler || !token) return E_INVALIDARG;
        pnt_plm_ensure_started();
        token->value = add_handler(g_suspending_handlers, handler);
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE app1_rem_susp(App1Vtbl**, EventRegistrationTokenCompat token) {
        remove_handler(g_suspending_handlers, token);
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE app1_add_res(App1Vtbl**, IUnknown* handler, EventRegistrationTokenCompat* token) {
        if (!handler || !token) return E_INVALIDARG;
        pnt_plm_ensure_started();
        token->value = add_handler(g_resuming_handlers, handler);
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE app1_rem_res(App1Vtbl**, EventRegistrationTokenCompat token) {
        remove_handler(g_resuming_handlers, token);
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE app1_props(App1Vtbl**, IUnknown** value) {
        if (!value) return E_POINTER;
        *value = nullptr;
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE app1_cur_view(App1Vtbl**, IInspectable** value) {
        if (!value) return E_POINTER;
        *value = new (std::nothrow) CoreAppViewObj();
        return *value ? S_OK : E_OUTOFMEMORY;
    }
    static HRESULT STDMETHODCALLTYPE app1_run(App1Vtbl**, IFrameworkViewSource* viewSource) {
        if (!viewSource) return E_INVALIDARG;
        pnt_plm_ensure_started();

        IFrameworkView* view = nullptr;
        HRESULT hr = viewSource->CreateView(&view);
        if (FAILED(hr) || !view) return FAILED(hr) ? hr : E_FAIL;

        UwpPackageInfo info{};
        const wchar_t* title = L"PocketNT UWP";
        if (uwp_ioctl(IOCTL_UWP_QUERY_PACKAGE, nullptr, 0, &info, sizeof(info)) && info.display_name[0]) {
            title = reinterpret_cast<const wchar_t*>(info.display_name);
        }

        auto* app_view = new (std::nothrow) CoreAppViewObj();
        view->Initialize(app_view);
        if (app_view) app_view->Release();

        pnt_create_or_get_core_window(title, 1024, 680);

        IActivationFactory* cw_factory = get_core_window_factory(L"Windows.UI.Core.CoreWindow");
        IInspectable* core_window = nullptr;
        if (cw_factory && SUCCEEDED(cw_factory->ActivateInstance(&core_window)) && core_window) {
            view->SetWindow(core_window);
        }

        HSTRING entry = nullptr;
        make_hstring_from_char16(info.entry_point[0] ? info.entry_point : u"App", &entry);
        view->Load(entry);
        delete_hstring(entry);

        hr = view->Run();
        view->Uninitialize();
        if (core_window) core_window->Release();
        view->Release();
        return hr;
    }
    static HRESULT STDMETHODCALLTYPE app1_run_cb(App1Vtbl**, IUnknown* callback) {
        if (!callback) return E_INVALIDARG;
        pnt_plm_ensure_started();
        pnt_create_or_get_core_window(L"PocketNT UWP", 1024, 680);
        pnt_run_core_window_loop();
        return S_OK;
    }

    static HRESULT STDMETHODCALLTYPE app2_add_eb(App2Vtbl**, IUnknown* h, EventRegistrationTokenCompat* t) {
        if (!h || !t) return E_INVALIDARG;
        t->value = add_handler(g_entered_bg_handlers, h);
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE app2_rem_eb(App2Vtbl**, EventRegistrationTokenCompat t) {
        remove_handler(g_entered_bg_handlers, t);
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE app2_add_lb(App2Vtbl**, IUnknown* h, EventRegistrationTokenCompat* t) {
        if (!h || !t) return E_INVALIDARG;
        t->value = add_handler(g_leaving_bg_handlers, h);
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE app2_rem_lb(App2Vtbl**, EventRegistrationTokenCompat t) {
        remove_handler(g_leaving_bg_handlers, t);
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE app2_prelaunch(App2Vtbl**, boolean) { return S_OK; }

    static HRESULT STDMETHODCALLTYPE exit_call(ExitVtbl**) {
        g_plm_stop.store(true);
        pnt_request_core_window_exit();
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE exit_add(ExitVtbl**, IUnknown*, EventRegistrationTokenCompat* t) {
        if (t) t->value = 1;
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE exit_rem(ExitVtbl**, EventRegistrationTokenCompat) { return S_OK; }

    static inline App1Vtbl s_app1_vtbl = {
        app1_qi,
        reinterpret_cast<ULONG(STDMETHODCALLTYPE*)(App1Vtbl**)>(keep_ref),
        reinterpret_cast<ULONG(STDMETHODCALLTYPE*)(App1Vtbl**)>(drop_ref),
        reinterpret_cast<HRESULT(STDMETHODCALLTYPE*)(App1Vtbl**, ULONG*, IID**)>(noop_iids),
        reinterpret_cast<HRESULT(STDMETHODCALLTYPE*)(App1Vtbl**, HSTRING*)>(class_name),
        reinterpret_cast<HRESULT(STDMETHODCALLTYPE*)(App1Vtbl**, TrustLevel*)>(trust_base),
        app1_get_id, app1_add_susp, app1_rem_susp, app1_add_res, app1_rem_res,
        app1_props, app1_cur_view, app1_run, app1_run_cb
    };
    static inline App2Vtbl s_app2_vtbl = {
        app2_qi,
        reinterpret_cast<ULONG(STDMETHODCALLTYPE*)(App2Vtbl**)>(keep_ref),
        reinterpret_cast<ULONG(STDMETHODCALLTYPE*)(App2Vtbl**)>(drop_ref),
        reinterpret_cast<HRESULT(STDMETHODCALLTYPE*)(App2Vtbl**, ULONG*, IID**)>(noop_iids),
        reinterpret_cast<HRESULT(STDMETHODCALLTYPE*)(App2Vtbl**, HSTRING*)>(class_name),
        reinterpret_cast<HRESULT(STDMETHODCALLTYPE*)(App2Vtbl**, TrustLevel*)>(trust_base),
        app2_add_eb, app2_rem_eb, app2_add_lb, app2_rem_lb, app2_prelaunch
    };
    static inline ExitVtbl s_exit_vtbl = {
        exit_qi,
        reinterpret_cast<ULONG(STDMETHODCALLTYPE*)(ExitVtbl**)>(keep_ref),
        reinterpret_cast<ULONG(STDMETHODCALLTYPE*)(ExitVtbl**)>(drop_ref),
        reinterpret_cast<HRESULT(STDMETHODCALLTYPE*)(ExitVtbl**, ULONG*, IID**)>(noop_iids),
        reinterpret_cast<HRESULT(STDMETHODCALLTYPE*)(ExitVtbl**, HSTRING*)>(class_name),
        reinterpret_cast<HRESULT(STDMETHODCALLTYPE*)(ExitVtbl**, TrustLevel*)>(trust_base),
        exit_call, exit_add, exit_rem
    };

    App1Vtbl* app1_iface = &s_app1_vtbl;
    App2Vtbl* app2_iface = &s_app2_vtbl;
    ExitVtbl* exit_iface = &s_exit_vtbl;

    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID iid, void** out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        if (IsEqualIID(iid, IID_IUnknown) || IsEqualIID(iid, IID_IInspectable) || IsEqualIID(iid, IID_IActivationFactory)) {
            *out = static_cast<IActivationFactory*>(this);
            return S_OK;
        }
        if (IsEqualIID(iid, kIID_ICoreApplication)) {
            *out = &app1_iface;
            return S_OK;
        }
        if (IsEqualIID(iid, kIID_ICoreApplication2)) {
            *out = &app2_iface;
            return S_OK;
        }
        if (IsEqualIID(iid, kIID_ICoreApplicationExit)) {
            *out = &exit_iface;
            return S_OK;
        }
        return E_NOINTERFACE;
    }
    ULONG STDMETHODCALLTYPE AddRef() override { return 2; }
    ULONG STDMETHODCALLTYPE Release() override { return 1; }
    HRESULT STDMETHODCALLTYPE GetIids(ULONG* c, IID** p) override { return noop_iids(this, c, p); }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* n) override { return class_name(this, n); }
    HRESULT STDMETHODCALLTYPE GetTrustLevel(TrustLevel* t) override { return trust_base(this, t); }
    HRESULT STDMETHODCALLTYPE ActivateInstance(IInspectable** out) override {
        if (out) *out = nullptr;
        return E_NOTIMPL;
    }
} g_core_app_factory;

HRESULT STDMETHODCALLTYPE CoreApplicationFactory::app1_qi(App1Vtbl**, REFIID iid, void** out) {
    return g_core_app_factory.QueryInterface(iid, out);
}
HRESULT STDMETHODCALLTYPE CoreApplicationFactory::app2_qi(App2Vtbl**, REFIID iid, void** out) {
    return g_core_app_factory.QueryInterface(iid, out);
}
HRESULT STDMETHODCALLTYPE CoreApplicationFactory::exit_qi(ExitVtbl**, REFIID iid, void** out) {
    return g_core_app_factory.QueryInterface(iid, out);
}

}  // namespace

void pnt_plm_ensure_started() {
    SrwGuard lk(g_plm_lock);
    if (!g_plm_thread) {
        g_plm_stop.store(false);
        g_plm_thread = CreateThread(nullptr, 0, plm_monitor_proc, nullptr, 0, nullptr);
    }
}

IActivationFactory* get_core_app_factory(const wchar_t* class_id) {
    if (!class_id) return nullptr;
    if (std::wcscmp(class_id, L"Windows.ApplicationModel.Core.CoreApplication") == 0) {
        return &g_core_app_factory;
    }
    return nullptr;
}

}  // namespace pntwinrt
