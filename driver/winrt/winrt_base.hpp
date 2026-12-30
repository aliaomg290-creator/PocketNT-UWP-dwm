// Shared WinRT ABI primitives, custom IInspectable/HSTRING runtime helpers,
// and \Device\PntUwp IOCTL client interface for pntwinrt.dll.
#pragma once

#include <windows.h>
#include <objbase.h>
#include <inspectable.h>
#include <activation.h>
#include <d3d11_1.h>

#ifndef E_BOUNDS
#define E_BOUNDS ((HRESULT)0x8000000BL)
#endif

#include <atomic>
#include <cstdint>
#include <cstring>
#include <new>
#include <string>
#include <vector>

namespace pntwinrt {

// ---------------------------------------------------------------------------
// \Device\PntUwp IOCTL ABI (must match kernel/src/nt/appx.hpp byte-for-byte)
// ---------------------------------------------------------------------------

constexpr DWORD IOCTL_UWP_REGISTER_MANIFEST = 0x22A000;
constexpr DWORD IOCTL_UWP_QUERY_PACKAGE     = 0x22A004;
constexpr DWORD IOCTL_UWP_LIST_PACKAGES     = 0x22A008;
constexpr DWORD IOCTL_UWP_PLM_POLL          = 0x22A00C;
constexpr DWORD IOCTL_UWP_PLM_ACK           = 0x22A010;
constexpr DWORD IOCTL_UWP_SET_CORE_WINDOW   = 0x22A014;
constexpr DWORD IOCTL_UWP_PLM_CONTROL       = 0x22A018;

enum PlmAppState : uint32_t {
    PlmNotRunning = 0,
    PlmLaunching  = 1,
    PlmRunning    = 2,
    PlmSuspending = 3,
    PlmSuspended  = 4,
    PlmResuming   = 5,
    PlmTerminated = 6,
};

enum : uint32_t {
    kPlmEvSuspending        = 1u << 0,
    kPlmEvResuming          = 1u << 1,
    kPlmEvEnteredBackground = 1u << 2,
    kPlmEvLeavingBackground = 1u << 3,
    kPlmEvTerminating       = 1u << 4,
};

struct UwpPackageInfo {
    uint32_t size;
    uint32_t slot;
    uint32_t ac_number;
    uint32_t is_package;
    uint64_t cap_flags;
    uint32_t ac_sub_count;
    uint32_t ac_subs[15];
    char16_t name[128];
    char16_t publisher[256];
    char16_t publisher_id[32];
    char16_t version[64];
    char16_t arch[32];
    char16_t family_name[256];
    char16_t full_name[320];
    char16_t display_name[128];
    char16_t publisher_display_name[128];
    char16_t install_dir[260];
    char16_t local_data_dir[260];
    char16_t app_id[128];
    char16_t executable[260];
    char16_t entry_point[256];
    char16_t sid_string[128];
};
static_assert(sizeof(UwpPackageInfo) == 48 + (128 + 256 + 32 + 64 + 32 + 256 + 320 + 128 + 128 + 260 + 260 + 128 + 260 + 256 + 128) * 2);

struct UwpPlmEvent {
    uint32_t pid;
    uint32_t pkg_slot;
    uint32_t state;
    uint32_t pending_mask;
    uint64_t deadline_ms;
    uint32_t active_deferrals;
    uint32_t reserved;
};
static_assert(sizeof(UwpPlmEvent) == 32);

struct UwpPlmAckReq {
    uint32_t size;
    uint32_t ev_mask;
    int32_t deferral_delta;
    uint32_t reserved;
};
static_assert(sizeof(UwpPlmAckReq) == 16);

struct UwpSetCoreWindowReq {
    uint32_t size;
    uint32_t flags;
    uint64_t hwnd;
};
static_assert(sizeof(UwpSetCoreWindowReq) == 16);

// ---------------------------------------------------------------------------
// Synchronization helper (SRWLOCK wrapper)
// ---------------------------------------------------------------------------

struct SrwLock {
    SRWLOCK lock = SRWLOCK_INIT;
    void enter() { AcquireSRWLockExclusive(&lock); }
    void leave() { ReleaseSRWLockExclusive(&lock); }
};

struct SrwGuard {
    SrwLock& l;
    explicit SrwGuard(SrwLock& lock) : l(lock) { l.enter(); }
    ~SrwGuard() { l.leave(); }
    SrwGuard(const SrwGuard&) = delete;
    SrwGuard& operator=(const SrwGuard&) = delete;
};

// ---------------------------------------------------------------------------
// \Device\PntUwp client helper
// ---------------------------------------------------------------------------

inline bool uwp_ioctl(DWORD code, const void* in_buf, DWORD in_len,
                      void* out_buf, DWORD out_len, DWORD* bytes_out = nullptr) {
    HANDLE h = CreateFileW(L"\\\\.\\PntUwp", GENERIC_READ | GENERIC_WRITE,
                           FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr, OPEN_EXISTING, 0, nullptr);
    if (h == INVALID_HANDLE_VALUE) return false;
    DWORD got = 0;
    BOOL ok = DeviceIoControl(h, code, const_cast<void*>(in_buf), in_len, out_buf, out_len, &got, nullptr);
    DWORD err = GetLastError();
    CloseHandle(h);
    if (bytes_out) *bytes_out = got;
    SetLastError(err);
    return ok != FALSE;
}

// ---------------------------------------------------------------------------
// Internal HSTRING runtime functions (aliased to Windows* in pntwinrt.def)
// ---------------------------------------------------------------------------

HRESULT make_hstring_from_utf16(const wchar_t* src, UINT32 len, HSTRING* out);
HRESULT make_hstring_from_z(const wchar_t* src, HSTRING* out);
HRESULT delete_hstring(HSTRING s);
const wchar_t* hstring_raw(HSTRING s, UINT32* len_out);

inline HRESULT make_hstring_from_char16(const char16_t* s, HSTRING* out) {
    if (!s) return make_hstring_from_utf16(L"", 0, out);
    size_t n = 0;
    while (s[n]) ++n;
    return make_hstring_from_utf16(reinterpret_cast<const wchar_t*>(s), static_cast<UINT32>(n), out);
}

// ---------------------------------------------------------------------------
// Base COM/WinRT IInspectable implementation template
// ---------------------------------------------------------------------------

struct EventRegistrationTokenCompat {
    int64_t value;
};

template <typename Interface>
struct WinRtObject : public Interface {
    std::atomic<ULONG> ref_count{1};

    virtual ~WinRtObject() = default;

    virtual bool matches_iid(REFIID iid) const = 0;

    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID iid, void** out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        if (IsEqualIID(iid, IID_IUnknown) || IsEqualIID(iid, IID_IInspectable) || matches_iid(iid)) {
            *out = static_cast<Interface*>(this);
            AddRef();
            return S_OK;
        }
        return E_NOINTERFACE;
    }

    ULONG STDMETHODCALLTYPE AddRef() override {
        return ++ref_count;
    }

    ULONG STDMETHODCALLTYPE Release() override {
        ULONG r = --ref_count;
        if (r == 0) delete this;
        return r;
    }

    HRESULT STDMETHODCALLTYPE GetIids(ULONG* iid_count, IID** iids) override {
        if (!iid_count || !iids) return E_POINTER;
        *iid_count = 0;
        *iids = nullptr;
        return S_OK;
    }

    HRESULT STDMETHODCALLTYPE GetTrustLevel(TrustLevel* trust) override {
        if (!trust) return E_POINTER;
        *trust = BaseTrust;
        return S_OK;
    }
};

// ---------------------------------------------------------------------------
// Factory provider entry points linked into hstring.cpp (RoGetActivationFactory)
// ---------------------------------------------------------------------------

IActivationFactory* get_package_factory(const wchar_t* class_id);
IActivationFactory* get_core_app_factory(const wchar_t* class_id);
IActivationFactory* get_core_window_factory(const wchar_t* class_id);

// CoreWindow HWND access for CoreApplication::Run and SwapChainPanel DComp binding
HWND pnt_create_or_get_core_window(const wchar_t* title, int width, int height);
void pnt_run_core_window_loop();
void pnt_request_core_window_exit();

// PLM dispatch hook called from CoreWindow message pump or background thread
void pnt_plm_ensure_started();

}  // namespace pntwinrt
