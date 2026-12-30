// HSTRING runtime and WinRT RoInitialize / RoGetActivationFactory / RoActivateInstance
// implementation for pntwinrt.dll.
#include "winrt_base.hpp"

#include <cwchar>
#include <unordered_map>

namespace pntwinrt {

namespace {

constexpr uint32_t kHStringMagic = 0x504E4853u;  // "PNHS"

struct alignas(void*) HStringImpl {
    uint32_t magic;
    uint32_t flags;  // bit 0: reference (fast-pass)
    uint32_t length;
    std::atomic<LONG> refs;
    const wchar_t* buffer;
    // Inline storage follows for owned strings (flags == 0).
};

static_assert(sizeof(HStringImpl) <= 32, "HStringImpl must fit inside Win32 HSTRING_HEADER (24 bytes on x64 / 20 on x86) or heap block");

HStringImpl* as_impl(HSTRING s) {
    if (!s) return nullptr;
    auto* p = reinterpret_cast<HStringImpl*>(s);
    return p->magic == kHStringMagic ? p : nullptr;
}

struct HStringBufferImpl {
    uint32_t magic;
    uint32_t length;
    wchar_t data[1];
};

constexpr uint32_t kHStringBufMagic = 0x504E4842u;  // "PNHB"

// Per-thread apartment state tracked via TLS.
DWORD g_tls_init = TLS_OUT_OF_INDEXES;

struct ThreadAptState {
    LONG count;
    int ro_init_type;
};

ThreadAptState* get_apt_state(bool create) {
    if (g_tls_init == TLS_OUT_OF_INDEXES) return nullptr;
    auto* st = static_cast<ThreadAptState*>(TlsGetValue(g_tls_init));
    if (!st && create) {
        st = new (std::nothrow) ThreadAptState{0, 0};
        if (st) TlsSetValue(g_tls_init, st);
    }
    return st;
}

struct RegisteredFactoryEntry {
    HSTRING class_id;
    PFNGETACTIVATIONFACTORY callback;
};

SrwLock g_reg_lock;
std::vector<RegisteredFactoryEntry> g_registered_factories;

IActivationFactory* try_delegate_dll(const wchar_t* dll_name, HSTRING activatableClassId) {
    HMODULE mod = GetModuleHandleW(dll_name);
    if (!mod) mod = LoadLibraryW(dll_name);
    if (!mod) return nullptr;
    auto proc = reinterpret_cast<HRESULT(WINAPI*)(HSTRING, IActivationFactory**)>(
        reinterpret_cast<void*>(GetProcAddress(mod, "DllGetActivationFactory")));
    if (!proc) return nullptr;
    IActivationFactory* factory = nullptr;
    if (SUCCEEDED(proc(activatableClassId, &factory)) && factory) return factory;
    return nullptr;
}

IActivationFactory* try_registry_activation(const wchar_t* cid_raw, HSTRING activatableClassId) {
    if (!cid_raw || !*cid_raw) return nullptr;
    std::wstring subkey = L"SOFTWARE\\Microsoft\\WindowsRuntime\\ActivatableClassId\\";
    subkey += cid_raw;

    wchar_t dll_path[520] = {};
    DWORD cb = sizeof(dll_path);
    DWORD type = 0;
    LSTATUS st = RegGetValueW(HKEY_LOCAL_MACHINE, subkey.c_str(), L"DllPath",
                              RRF_RT_REG_SZ | RRF_RT_REG_EXPAND_SZ, &type, dll_path, &cb);
    if (st != ERROR_SUCCESS) {
        st = RegGetValueW(HKEY_CLASSES_ROOT, (L"ActivatableClasses\\Package\\" + std::wstring(cid_raw)).c_str(),
                          L"DllPath", RRF_RT_REG_SZ | RRF_RT_REG_EXPAND_SZ, &type, dll_path, &cb);
    }
    if (st != ERROR_SUCCESS || !dll_path[0]) return nullptr;

    wchar_t expanded[520] = {};
    ExpandEnvironmentStringsW(dll_path, expanded, 520);
    return try_delegate_dll(expanded, activatableClassId);
}

bool starts_with(const wchar_t* s, const wchar_t* prefix) {
    size_t n = std::wcslen(prefix);
    return std::wcsncmp(s, prefix, n) == 0;
}

}  // namespace

HRESULT make_hstring_from_utf16(const wchar_t* src, UINT32 len, HSTRING* out) {
    if (!out) return E_INVALIDARG;
    *out = nullptr;
    if (len == 0) return S_OK;  // In WinRT, an empty HSTRING is NULL!
    if (!src) return E_POINTER;

    const size_t bytes = sizeof(HStringImpl) + (static_cast<size_t>(len) + 1) * sizeof(wchar_t);
    auto* raw = static_cast<uint8_t*>(HeapAlloc(GetProcessHeap(), 0, bytes));
    if (!raw) return E_OUTOFMEMORY;

    auto* impl = reinterpret_cast<HStringImpl*>(raw);
    auto* chars = reinterpret_cast<wchar_t*>(raw + sizeof(HStringImpl));
    std::memcpy(chars, src, static_cast<size_t>(len) * sizeof(wchar_t));
    chars[len] = L'\0';

    impl->magic = kHStringMagic;
    impl->flags = 0;
    impl->length = len;
    new (&impl->refs) std::atomic<LONG>(1);
    impl->buffer = chars;

    *out = reinterpret_cast<HSTRING>(impl);
    return S_OK;
}

HRESULT make_hstring_from_z(const wchar_t* src, HSTRING* out) {
    if (!out) return E_INVALIDARG;
    if (!src || !*src) {
        *out = nullptr;
        return S_OK;
    }
    return make_hstring_from_utf16(src, static_cast<UINT32>(std::wcslen(src)), out);
}

HRESULT delete_hstring(HSTRING s) {
    if (!s) return S_OK;
    auto* impl = as_impl(s);
    if (!impl) return E_INVALIDARG;
    if (impl->flags & 1u) return S_OK;  // fast-pass reference doesn't free heap memory
    if (--impl->refs == 0) {
        HeapFree(GetProcessHeap(), 0, impl);
    }
    return S_OK;
}

const wchar_t* hstring_raw(HSTRING s, UINT32* len_out) {
    if (!s) {
        if (len_out) *len_out = 0;
        return L"";
    }
    auto* impl = as_impl(s);
    if (!impl) {
        if (len_out) *len_out = 0;
        return L"";
    }
    if (len_out) *len_out = impl->length;
    return impl->buffer ? impl->buffer : L"";
}

}  // namespace pntwinrt

using namespace pntwinrt;

// ---------------------------------------------------------------------------
// Exported C ABI functions (mapped via pntwinrt.def)
// ---------------------------------------------------------------------------

extern "C" HRESULT WINAPI PntWindowsCreateString(const wchar_t* sourceString, UINT32 length, HSTRING* string) {
    if (!string) return E_INVALIDARG;
    if (length == 0) {
        *string = nullptr;
        return S_OK;
    }
    if (!sourceString) return E_POINTER;
    return make_hstring_from_utf16(sourceString, length, string);
}

extern "C" HRESULT WINAPI PntWindowsCreateStringReference(const wchar_t* sourceString, UINT32 length,
                                                          void* hstringHeader, HSTRING* string) {
    if (!string || !hstringHeader) return E_INVALIDARG;
    *string = nullptr;
    if (length == 0) return S_OK;
    if (!sourceString) return E_POINTER;
    if (sourceString[length] != L'\0') return E_INVALIDARG;  // Fast-pass requires trailing NUL

    auto* impl = reinterpret_cast<HStringImpl*>(hstringHeader);
    impl->magic = kHStringMagic;
    impl->flags = 1u;
    impl->length = length;
    new (&impl->refs) std::atomic<LONG>(1);
    impl->buffer = sourceString;
    *string = reinterpret_cast<HSTRING>(impl);
    return S_OK;
}

extern "C" HRESULT WINAPI PntWindowsDeleteString(HSTRING string) {
    return delete_hstring(string);
}

extern "C" HRESULT WINAPI PntWindowsDuplicateString(HSTRING string, HSTRING* newString) {
    if (!newString) return E_INVALIDARG;
    *newString = nullptr;
    if (!string) return S_OK;
    auto* impl = as_impl(string);
    if (!impl) return E_INVALIDARG;
    if (impl->flags & 1u) {
        return make_hstring_from_utf16(impl->buffer, impl->length, newString);
    }
    ++impl->refs;
    *newString = string;
    return S_OK;
}

extern "C" const wchar_t* WINAPI PntWindowsGetStringRawBuffer(HSTRING string, UINT32* length) {
    return hstring_raw(string, length);
}

extern "C" UINT32 WINAPI PntWindowsGetStringLen(HSTRING string) {
    auto* impl = as_impl(string);
    return impl ? impl->length : 0u;
}

extern "C" BOOL WINAPI PntWindowsIsStringEmpty(HSTRING string) {
    auto* impl = as_impl(string);
    return (!impl || impl->length == 0) ? TRUE : FALSE;
}

extern "C" HRESULT WINAPI PntWindowsStringHasEmbeddedNull(HSTRING string, BOOL* hasEmbedNull) {
    if (!hasEmbedNull) return E_INVALIDARG;
    *hasEmbedNull = FALSE;
    UINT32 len = 0;
    const wchar_t* p = hstring_raw(string, &len);
    for (UINT32 i = 0; i < len; ++i) {
        if (p[i] == L'\0') {
            *hasEmbedNull = TRUE;
            break;
        }
    }
    return S_OK;
}

extern "C" HRESULT WINAPI PntWindowsCompareStringOrdinal(HSTRING string1, HSTRING string2, INT32* result) {
    if (!result) return E_INVALIDARG;
    UINT32 l1 = 0, l2 = 0;
    const wchar_t* s1 = hstring_raw(string1, &l1);
    const wchar_t* s2 = hstring_raw(string2, &l2);
    UINT32 n = l1 < l2 ? l1 : l2;
    int cmp = std::wmemcmp(s1, s2, n);
    if (cmp == 0) {
        cmp = (l1 < l2) ? -1 : (l1 > l2) ? 1 : 0;
    } else {
        cmp = cmp < 0 ? -1 : 1;
    }
    *result = cmp;
    return S_OK;
}

extern "C" HRESULT WINAPI PntWindowsConcatString(HSTRING string1, HSTRING string2, HSTRING* newString) {
    if (!newString) return E_INVALIDARG;
    *newString = nullptr;
    UINT32 l1 = 0, l2 = 0;
    const wchar_t* s1 = hstring_raw(string1, &l1);
    const wchar_t* s2 = hstring_raw(string2, &l2);
    if (l1 + l2 == 0) return S_OK;

    const size_t total = static_cast<size_t>(l1) + l2;
    std::wstring joined;
    joined.reserve(total);
    joined.append(s1, l1);
    joined.append(s2, l2);
    return make_hstring_from_utf16(joined.data(), static_cast<UINT32>(total), newString);
}

extern "C" HRESULT WINAPI PntWindowsSubstring(HSTRING string, UINT32 startIndex, HSTRING* newString) {
    if (!newString) return E_INVALIDARG;
    *newString = nullptr;
    UINT32 len = 0;
    const wchar_t* s = hstring_raw(string, &len);
    if (startIndex > len) return E_BOUNDS;
    return make_hstring_from_utf16(s + startIndex, len - startIndex, newString);
}

extern "C" HRESULT WINAPI PntWindowsSubstringWithSpecifiedLength(HSTRING string, UINT32 startIndex,
                                                                 UINT32 length, HSTRING* newString) {
    if (!newString) return E_INVALIDARG;
    *newString = nullptr;
    UINT32 len = 0;
    const wchar_t* s = hstring_raw(string, &len);
    if (startIndex > len || length > len - startIndex) return E_BOUNDS;
    return make_hstring_from_utf16(s + startIndex, length, newString);
}

extern "C" HRESULT WINAPI PntWindowsTrimStringStart(HSTRING string, HSTRING trimString, HSTRING* newString) {
    if (!newString) return E_INVALIDARG;
    *newString = nullptr;
    UINT32 len = 0, tlen = 0;
    const wchar_t* s = hstring_raw(string, &len);
    const wchar_t* t = hstring_raw(trimString, &tlen);
    if (tlen == 0 || len == 0) return PntWindowsDuplicateString(string, newString);
    UINT32 start = 0;
    while (start < len && std::wmemchr(t, s[start], tlen)) ++start;
    return make_hstring_from_utf16(s + start, len - start, newString);
}

extern "C" HRESULT WINAPI PntWindowsTrimStringEnd(HSTRING string, HSTRING trimString, HSTRING* newString) {
    if (!newString) return E_INVALIDARG;
    *newString = nullptr;
    UINT32 len = 0, tlen = 0;
    const wchar_t* s = hstring_raw(string, &len);
    const wchar_t* t = hstring_raw(trimString, &tlen);
    if (tlen == 0 || len == 0) return PntWindowsDuplicateString(string, newString);
    UINT32 end = len;
    while (end > 0 && std::wmemchr(t, s[end - 1], tlen)) --end;
    return make_hstring_from_utf16(s, end, newString);
}

extern "C" HRESULT WINAPI PntWindowsPreallocateStringBuffer(UINT32 length, wchar_t** charBuffer, void** bufferHandle) {
    if (!charBuffer || !bufferHandle) return E_INVALIDARG;
    *charBuffer = nullptr;
    *bufferHandle = nullptr;
    const size_t bytes = sizeof(HStringBufferImpl) + static_cast<size_t>(length) * sizeof(wchar_t);
    auto* buf = static_cast<HStringBufferImpl*>(HeapAlloc(GetProcessHeap(), HEAP_ZERO_MEMORY, bytes));
    if (!buf) return E_OUTOFMEMORY;
    buf->magic = kHStringBufMagic;
    buf->length = length;
    *charBuffer = buf->data;
    *bufferHandle = buf;
    return S_OK;
}

extern "C" HRESULT WINAPI PntWindowsPromoteStringBuffer(void* bufferHandle, HSTRING* string) {
    if (!string) return E_INVALIDARG;
    *string = nullptr;
    auto* buf = static_cast<HStringBufferImpl*>(bufferHandle);
    if (!buf || buf->magic != kHStringBufMagic) return E_INVALIDARG;
    HRESULT hr = make_hstring_from_utf16(buf->data, buf->length, string);
    HeapFree(GetProcessHeap(), 0, buf);
    return hr;
}

extern "C" HRESULT WINAPI PntWindowsDeleteStringBuffer(void* bufferHandle) {
    auto* buf = static_cast<HStringBufferImpl*>(bufferHandle);
    if (!buf || buf->magic != kHStringBufMagic) return E_INVALIDARG;
    HeapFree(GetProcessHeap(), 0, buf);
    return S_OK;
}

// ---------------------------------------------------------------------------
// RoInitialize / RoGetActivationFactory / RoActivateInstance
// ---------------------------------------------------------------------------

extern "C" HRESULT WINAPI PntRoInitialize(int initType) {
    if (g_tls_init == TLS_OUT_OF_INDEXES) {
        DWORD idx = TlsAlloc();
        if (idx != TLS_OUT_OF_INDEXES) {
            if (InterlockedCompareExchange(reinterpret_cast<volatile LONG*>(&g_tls_init),
                                           static_cast<LONG>(idx),
                                           static_cast<LONG>(TLS_OUT_OF_INDEXES)) != static_cast<LONG>(TLS_OUT_OF_INDEXES)) {
                TlsFree(idx);
            }
        }
    }
    DWORD co_flags = (initType == 0) ? COINIT_APARTMENTTHREADED : COINIT_MULTITHREADED;
    HRESULT hr = CoInitializeEx(nullptr, co_flags);
    if (hr == S_OK || hr == S_FALSE) {
        if (auto* st = get_apt_state(true)) {
            ++st->count;
            st->ro_init_type = initType;
        }
        pnt_plm_ensure_started();
    }
    return hr;
}

extern "C" void WINAPI PntRoUninitialize() {
    if (auto* st = get_apt_state(false)) {
        if (st->count > 0) --st->count;
    }
    CoUninitialize();
}

extern "C" HRESULT WINAPI PntRoGetApartmentIdentifier(UINT64* apartmentIdentifier) {
    if (!apartmentIdentifier) return E_INVALIDARG;
    *apartmentIdentifier = static_cast<UINT64>(GetCurrentThreadId());
    return S_OK;
}

extern "C" HRESULT WINAPI PntGetActivationFactory(HSTRING activatableClassId, IActivationFactory** out) {
    if (!out) return E_POINTER;
    *out = nullptr;
    UINT32 len = 0;
    const wchar_t* cid = hstring_raw(activatableClassId, &len);
    if (!cid || len == 0) return E_INVALIDARG;

    if (auto* f = get_package_factory(cid)) {
        f->AddRef();
        *out = f;
        return S_OK;
    }
    if (auto* f = get_core_app_factory(cid)) {
        f->AddRef();
        *out = f;
        return S_OK;
    }
    if (auto* f = get_core_window_factory(cid)) {
        f->AddRef();
        *out = f;
        return S_OK;
    }
    return REGDB_E_CLASSNOTREG;
}

extern "C" HRESULT WINAPI PntRoGetActivationFactory(HSTRING activatableClassId, REFIID iid, void** factory) {
    if (!factory) return E_POINTER;
    *factory = nullptr;
    UINT32 len = 0;
    const wchar_t* cid = hstring_raw(activatableClassId, &len);
    if (!cid || len == 0) return E_INVALIDARG;

    // 1. Check process-local custom registrations.
    {
        SrwGuard lk(g_reg_lock);
        for (const auto& entry : g_registered_factories) {
            INT32 cmp = 1;
            PntWindowsCompareStringOrdinal(entry.class_id, activatableClassId, &cmp);
            if (cmp == 0 && entry.callback) {
                IActivationFactory* af = nullptr;
                if (SUCCEEDED(entry.callback(activatableClassId, &af)) && af) {
                    HRESULT hr = af->QueryInterface(iid, factory);
                    af->Release();
                    return hr;
                }
            }
        }
    }

    // 2. Built-in UWP / WinRT runtime classes implemented in pntwinrt.dll.
    IActivationFactory* af = nullptr;
    if (SUCCEEDED(PntGetActivationFactory(activatableClassId, &af)) && af) {
        HRESULT hr = af->QueryInterface(iid, factory);
        af->Release();
        return hr;
    }

    // 3. Delegate Windows.UI.Composition.* to pntui.dll (InteractionTracker) or dcomp.dll.
    if (std::wcscmp(cid, L"Windows.UI.Composition.Interactions.InteractionTracker") == 0) {
        af = try_delegate_dll(L"pntui.dll", activatableClassId);
    }
    if (!af && starts_with(cid, L"Windows.UI.Composition.")) {
        af = try_delegate_dll(L"dcomp.dll", activatableClassId);
    }
    if (af) {
        HRESULT hr = af->QueryInterface(iid, factory);
        af->Release();
        return hr;
    }

    // 4. Fallback to Windows Runtime registry activation database.
    if (auto* reg_af = try_registry_activation(cid, activatableClassId)) {
        HRESULT hr = reg_af->QueryInterface(iid, factory);
        reg_af->Release();
        return hr;
    }

    return REGDB_E_CLASSNOTREG;
}

extern "C" HRESULT WINAPI PntRoActivateInstance(HSTRING activatableClassId, IInspectable** instance) {
    if (!instance) return E_POINTER;
    *instance = nullptr;
    IActivationFactory* af = nullptr;
    HRESULT hr = PntRoGetActivationFactory(activatableClassId, IID_IActivationFactory, reinterpret_cast<void**>(&af));
    if (FAILED(hr) || !af) return hr;
    hr = af->ActivateInstance(instance);
    af->Release();
    return hr;
}

extern "C" HRESULT WINAPI PntRoRegisterActivationFactories(HSTRING* activatableClassIds,
                                                            PFNGETACTIVATIONFACTORY* activationFactoryCallbacks,
                                                            UINT32 count, void** cookie) {
    if (!activatableClassIds || !activationFactoryCallbacks || !count) return E_INVALIDARG;
    SrwGuard lk(g_reg_lock);
    size_t start_idx = g_registered_factories.size();
    for (UINT32 i = 0; i < count; ++i) {
        HSTRING dup = nullptr;
        PntWindowsDuplicateString(activatableClassIds[i], &dup);
        g_registered_factories.push_back({dup, activationFactoryCallbacks[i]});
    }
    if (cookie) *cookie = reinterpret_cast<void*>(static_cast<uintptr_t>(start_idx + 1));
    return S_OK;
}

extern "C" void WINAPI PntRoRevokeActivationFactories(void* cookie) {
    if (!cookie) return;
    SrwGuard lk(g_reg_lock);
    for (auto& e : g_registered_factories) delete_hstring(e.class_id);
    g_registered_factories.clear();
}

extern "C" HRESULT WINAPI PntCanUnloadNow() {
    return S_FALSE;
}
