// Windows.ApplicationModel.Package, PackageId, Windows.Storage.ApplicationData, and StorageFolder
// backed by \Device\PntUwp (IOCTL_UWP_QUERY_PACKAGE) and per-AppContainer LocalState registry hives.
#include "winrt_base.hpp"

#include <shlobj.h>
#include <cstdio>
#include <cwchar>

namespace pntwinrt {

namespace {

// {1ADB665E-37C7-4790-9980-DD7AE74E8BB2}
constexpr GUID kIID_IPackageId = {0x1ADB665E, 0x37C7, 0x4790, {0x99, 0x80, 0xDD, 0x7A, 0xE7, 0x4E, 0x8B, 0xB2}};
// {163C792F-BD75-413C-BF23-B1FE7B95D825}
constexpr GUID kIID_IPackage = {0x163C792F, 0xBD75, 0x413C, {0xBF, 0x23, 0xB1, 0xFE, 0x7B, 0x95, 0xD8, 0x25}};
// {4E534BDF-2960-4878-97A4-9624DEB72F2D}
constexpr GUID kIID_IPackageStatics = {0x4E534BDF, 0x2960, 0x4878, {0x97, 0xA4, 0x96, 0x24, 0xDE, 0xB7, 0x2F, 0x2D}};
// {A6612FB6-7688-4ACE-95FB-359538E7AA01}
constexpr GUID kIID_IPackage2 = {0xA6612FB6, 0x7688, 0x4ACE, {0x95, 0xFB, 0x35, 0x95, 0x38, 0xE7, 0xAA, 0x01}};
// {4207A996-CA2F-42F7-BDE8-8B10457A7F30}
constexpr GUID kIID_IStorageItem = {0x4207A996, 0xCA2F, 0x42F7, {0xBD, 0xE8, 0x8B, 0x10, 0x45, 0x7A, 0x7F, 0x30}};
// {72D1CB78-B3EF-4F75-A80B-6FD9DAE2944B}
constexpr GUID kIID_IStorageFolder = {0x72D1CB78, 0xB3EF, 0x4F75, {0xA8, 0x0B, 0x6F, 0xD9, 0xDA, 0xE2, 0x94, 0x4B}};
// {5612147B-E843-45E3-94D8-06169E3C8E17}
constexpr GUID kIID_IApplicationDataStatics = {0x5612147B, 0xE843, 0x45E3, {0x94, 0xD8, 0x06, 0x16, 0x9E, 0x3C, 0x8E, 0x17}};
// {C3DA6FB7-B744-4B45-B0B8-223A0938D0DC}
constexpr GUID kIID_IApplicationData = {0xC3DA6FB7, 0xB744, 0x4B45, {0xB0, 0xB8, 0x22, 0x3A, 0x09, 0x38, 0xD0, 0xDC}};
// {C51999A1-1E19-4C48-B7E9-4B1E6E758A21}
constexpr GUID kIID_IApplicationDataContainer = {0xC51999A1, 0x1E19, 0x4C48, {0xB7, 0xE9, 0x4B, 0x1E, 0x6E, 0x75, 0x8A, 0x21}};

struct WinRtPackageVersion {
    uint16_t Major;
    uint16_t Minor;
    uint16_t Build;
    uint16_t Revision;
};

UwpPackageInfo query_current_pkg() {
    UwpPackageInfo info{};
    DWORD got = 0;
    if (uwp_ioctl(IOCTL_UWP_QUERY_PACKAGE, nullptr, 0, &info, sizeof(info), &got) &&
        got >= sizeof(UwpPackageInfo) && info.size == sizeof(UwpPackageInfo)) {
        return info;
    }
    // Fallback synthesized identity from the running executable path if not launched from a manifest.
    wchar_t exe[260] = {};
    GetModuleFileNameW(nullptr, exe, 260);
    wchar_t* slash = std::wcsrchr(exe, L'\\');
    std::wstring dir = slash ? std::wstring(exe, slash) : L"C:\\Windows\\System32";
    const wchar_t* base = slash ? (slash + 1) : exe;
    std::wstring app_name(base);
    if (size_t dot = app_name.rfind(L'.'); dot != std::wstring::npos) app_name.resize(dot);
    if (app_name.empty()) app_name = L"PocketNTApp";

    auto copy16 = [](char16_t* dst, size_t cap, const std::wstring& s) {
        size_t n = s.size() < (cap - 1) ? s.size() : (cap - 1);
        for (size_t i = 0; i < n; ++i) dst[i] = static_cast<char16_t>(s[i]);
        dst[n] = 0;
    };

    info.size = sizeof(info);
    info.is_package = 0;
    copy16(info.name, 128, app_name);
    copy16(info.publisher, 256, L"CN=PocketNT");
    copy16(info.publisher_id, 32, L"0000000000000");
    copy16(info.version, 64, L"1.0.0.0");
    copy16(info.arch, 32, L"arm64");
    copy16(info.family_name, 256, app_name + L"_0000000000000");
    copy16(info.full_name, 320, app_name + L"_1.0.0.0_arm64__0000000000000");
    copy16(info.display_name, 128, app_name);
    copy16(info.publisher_display_name, 128, L"PocketNT");
    copy16(info.install_dir, 260, dir);
    wchar_t local_app[260] = {};
    if (SUCCEEDED(SHGetFolderPathW(nullptr, CSIDL_LOCAL_APPDATA, nullptr, 0, local_app)) && local_app[0]) {
        std::wstring ld = std::wstring(local_app) + L"\\Packages\\" + app_name + L"_0000000000000";
        copy16(info.local_data_dir, 260, ld);
    } else {
        copy16(info.local_data_dir, 260, dir);
    }
    copy16(info.executable, 260, exe);
    return info;
}

WinRtPackageVersion parse_version_str(const char16_t* v) {
    WinRtPackageVersion ver{1, 0, 0, 0};
    if (!v) return ver;
    unsigned a = 1, b = 0, c = 0, d = 0;
    if (std::swscanf(reinterpret_cast<const wchar_t*>(v), L"%u.%u.%u.%u", &a, &b, &c, &d) >= 1) {
        ver.Major = static_cast<uint16_t>(a);
        ver.Minor = static_cast<uint16_t>(b);
        ver.Build = static_cast<uint16_t>(c);
        ver.Revision = static_cast<uint16_t>(d);
    }
    return ver;
}

int32_t parse_arch_enum(const char16_t* arch) {
    if (!arch) return 11;
    const wchar_t* w = reinterpret_cast<const wchar_t*>(arch);
    if (_wcsicmp(w, L"x86") == 0) return 0;
    if (_wcsicmp(w, L"arm") == 0) return 5;
    if (_wcsicmp(w, L"x64") == 0 || _wcsicmp(w, L"amd64") == 0) return 9;
    if (_wcsicmp(w, L"neutral") == 0) return 11;
    if (_wcsicmp(w, L"arm64") == 0) return 12;
    return 11;
}

void ensure_dir_tree(const std::wstring& path) {
    if (path.empty()) return;
    std::wstring cur;
    for (size_t i = 0; i < path.size(); ++i) {
        cur.push_back(path[i]);
        if ((path[i] == L'\\' || i + 1 == path.size()) && cur.size() > 3) {
            CreateDirectoryW(cur.c_str(), nullptr);
        }
    }
}

// ---------------------------------------------------------------------------
// StorageFolder (implements IStorageItem + IStorageFolder)
// ---------------------------------------------------------------------------

struct IStorageItem : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE RenameAsyncOverloadDefaultOptions(HSTRING desiredName, IUnknown** operation) = 0;
    virtual HRESULT STDMETHODCALLTYPE RenameAsync(HSTRING desiredName, uint32_t option, IUnknown** operation) = 0;
    virtual HRESULT STDMETHODCALLTYPE DeleteAsyncOverloadDefaultOptions(IUnknown** operation) = 0;
    virtual HRESULT STDMETHODCALLTYPE DeleteAsync(uint32_t option, IUnknown** operation) = 0;
    virtual HRESULT STDMETHODCALLTYPE GetBasicPropertiesAsync(IUnknown** operation) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Name(HSTRING* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Path(HSTRING* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Attributes(uint32_t* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_DateCreated(int64_t* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE IsOfType(uint32_t type, boolean* value) = 0;
};

struct StorageFolderObj final : WinRtObject<IStorageItem> {
    std::wstring full_path;
    std::wstring folder_name;

    explicit StorageFolderObj(std::wstring path) : full_path(std::move(path)) {
        while (full_path.size() > 3 && full_path.back() == L'\\') full_path.pop_back();
        ensure_dir_tree(full_path);
        size_t pos = full_path.rfind(L'\\');
        folder_name = (pos == std::wstring::npos) ? full_path : full_path.substr(pos + 1);
    }

    bool matches_iid(REFIID iid) const override {
        return IsEqualIID(iid, kIID_IStorageItem) || IsEqualIID(iid, kIID_IStorageFolder);
    }

    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* name) override {
        return make_hstring_from_z(L"Windows.Storage.StorageFolder", name);
    }

    HRESULT STDMETHODCALLTYPE RenameAsyncOverloadDefaultOptions(HSTRING, IUnknown** op) override {
        if (op) *op = nullptr;
        return E_NOTIMPL;
    }
    HRESULT STDMETHODCALLTYPE RenameAsync(HSTRING, uint32_t, IUnknown** op) override {
        if (op) *op = nullptr;
        return E_NOTIMPL;
    }
    HRESULT STDMETHODCALLTYPE DeleteAsyncOverloadDefaultOptions(IUnknown** op) override {
        if (op) *op = nullptr;
        return E_NOTIMPL;
    }
    HRESULT STDMETHODCALLTYPE DeleteAsync(uint32_t, IUnknown** op) override {
        if (op) *op = nullptr;
        return E_NOTIMPL;
    }
    HRESULT STDMETHODCALLTYPE GetBasicPropertiesAsync(IUnknown** op) override {
        if (op) *op = nullptr;
        return E_NOTIMPL;
    }
    HRESULT STDMETHODCALLTYPE get_Name(HSTRING* value) override {
        return make_hstring_from_z(folder_name.c_str(), value);
    }
    HRESULT STDMETHODCALLTYPE get_Path(HSTRING* value) override {
        return make_hstring_from_z(full_path.c_str(), value);
    }
    HRESULT STDMETHODCALLTYPE get_Attributes(uint32_t* value) override {
        if (!value) return E_POINTER;
        DWORD a = GetFileAttributesW(full_path.c_str());
        *value = (a == INVALID_FILE_ATTRIBUTES) ? FILE_ATTRIBUTE_DIRECTORY : a;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_DateCreated(int64_t* value) override {
        if (!value) return E_POINTER;
        FILETIME ft{};
        GetSystemTimeAsFileTime(&ft);
        *value = (static_cast<int64_t>(ft.dwHighDateTime) << 32) | ft.dwLowDateTime;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE IsOfType(uint32_t type, boolean* value) override {
        if (!value) return E_POINTER;
        *value = (type == 2) ? 1 : 0;  // StorageItemTypes_Folder == 2
        return S_OK;
    }
};

// ---------------------------------------------------------------------------
// PackageId
// ---------------------------------------------------------------------------

struct IPackageId : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE get_Name(HSTRING* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Version(WinRtPackageVersion* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Architecture(int32_t* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_ResourceId(HSTRING* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Publisher(HSTRING* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_PublisherId(HSTRING* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_FullName(HSTRING* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_FamilyName(HSTRING* value) = 0;
};

struct PackageIdObj final : WinRtObject<IPackageId> {
    UwpPackageInfo info;
    explicit PackageIdObj(const UwpPackageInfo& i) : info(i) {}

    bool matches_iid(REFIID iid) const override { return IsEqualIID(iid, kIID_IPackageId); }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* name) override {
        return make_hstring_from_z(L"Windows.ApplicationModel.PackageId", name);
    }

    HRESULT STDMETHODCALLTYPE get_Name(HSTRING* value) override {
        return make_hstring_from_char16(info.name, value);
    }
    HRESULT STDMETHODCALLTYPE get_Version(WinRtPackageVersion* value) override {
        if (!value) return E_POINTER;
        *value = parse_version_str(info.version);
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_Architecture(int32_t* value) override {
        if (!value) return E_POINTER;
        *value = parse_arch_enum(info.arch);
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_ResourceId(HSTRING* value) override {
        return make_hstring_from_z(L"", value);
    }
    HRESULT STDMETHODCALLTYPE get_Publisher(HSTRING* value) override {
        return make_hstring_from_char16(info.publisher, value);
    }
    HRESULT STDMETHODCALLTYPE get_PublisherId(HSTRING* value) override {
        return make_hstring_from_char16(info.publisher_id, value);
    }
    HRESULT STDMETHODCALLTYPE get_FullName(HSTRING* value) override {
        return make_hstring_from_char16(info.full_name, value);
    }
    HRESULT STDMETHODCALLTYPE get_FamilyName(HSTRING* value) override {
        return make_hstring_from_char16(info.family_name, value);
    }
};

// ---------------------------------------------------------------------------
// Package + IPackageStatics
// ---------------------------------------------------------------------------

struct IPackage : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE get_Id(IPackageId** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_InstalledLocation(IStorageItem** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_IsFramework(boolean* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Dependencies(IUnknown** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_DisplayName(HSTRING* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_PublisherDisplayName(HSTRING* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Description(HSTRING* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Logo(IUnknown** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_IsResourcePackage(boolean* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_IsBundle(boolean* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_IsDevelopmentMode(boolean* value) = 0;
};

struct PackageObj final : WinRtObject<IPackage> {
    UwpPackageInfo info;
    explicit PackageObj(const UwpPackageInfo& i) : info(i) {}

    bool matches_iid(REFIID iid) const override {
        return IsEqualIID(iid, kIID_IPackage) || IsEqualIID(iid, kIID_IPackage2);
    }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* name) override {
        return make_hstring_from_z(L"Windows.ApplicationModel.Package", name);
    }

    HRESULT STDMETHODCALLTYPE get_Id(IPackageId** value) override {
        if (!value) return E_POINTER;
        *value = new (std::nothrow) PackageIdObj(info);
        return *value ? S_OK : E_OUTOFMEMORY;
    }
    HRESULT STDMETHODCALLTYPE get_InstalledLocation(IStorageItem** value) override {
        if (!value) return E_POINTER;
        *value = new (std::nothrow) StorageFolderObj(reinterpret_cast<const wchar_t*>(info.install_dir));
        return *value ? S_OK : E_OUTOFMEMORY;
    }
    HRESULT STDMETHODCALLTYPE get_IsFramework(boolean* value) override {
        if (!value) return E_POINTER;
        *value = 0;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_Dependencies(IUnknown** value) override {
        if (!value) return E_POINTER;
        *value = nullptr;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_DisplayName(HSTRING* value) override {
        return make_hstring_from_char16(info.display_name, value);
    }
    HRESULT STDMETHODCALLTYPE get_PublisherDisplayName(HSTRING* value) override {
        return make_hstring_from_char16(info.publisher_display_name, value);
    }
    HRESULT STDMETHODCALLTYPE get_Description(HSTRING* value) override {
        return make_hstring_from_char16(info.display_name, value);
    }
    HRESULT STDMETHODCALLTYPE get_Logo(IUnknown** value) override {
        if (!value) return E_POINTER;
        *value = nullptr;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_IsResourcePackage(boolean* value) override {
        if (!value) return E_POINTER;
        *value = 0;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_IsBundle(boolean* value) override {
        if (!value) return E_POINTER;
        *value = 0;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_IsDevelopmentMode(boolean* value) override {
        if (!value) return E_POINTER;
        *value = info.is_package ? 1 : 0;
        return S_OK;
    }
};

struct PackageFactory final : IActivationFactory {
    IUnknown* statics_ptr() { return static_cast<IUnknown*>(this); }

    struct StaticsVtbl {
        HRESULT (STDMETHODCALLTYPE* QueryInterface)(StaticsVtbl** self, REFIID iid, void** out);
        ULONG (STDMETHODCALLTYPE* AddRef)(StaticsVtbl** self);
        ULONG (STDMETHODCALLTYPE* Release)(StaticsVtbl** self);
        HRESULT (STDMETHODCALLTYPE* GetIids)(StaticsVtbl** self, ULONG*, IID**);
        HRESULT (STDMETHODCALLTYPE* GetRuntimeClassName)(StaticsVtbl** self, HSTRING*);
        HRESULT (STDMETHODCALLTYPE* GetTrustLevel)(StaticsVtbl** self, TrustLevel*);
        HRESULT (STDMETHODCALLTYPE* get_Current)(StaticsVtbl** self, IPackage** out);
    };

    static HRESULT STDMETHODCALLTYPE statics_qi(StaticsVtbl** self, REFIID iid, void** out);
    static ULONG STDMETHODCALLTYPE statics_addref(StaticsVtbl**) { return 2; }
    static ULONG STDMETHODCALLTYPE statics_release(StaticsVtbl**) { return 1; }
    static HRESULT STDMETHODCALLTYPE statics_iids(StaticsVtbl**, ULONG* c, IID** p) {
        if (!c || !p) return E_POINTER;
        *c = 0; *p = nullptr;
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE statics_name(StaticsVtbl**, HSTRING* n) {
        return make_hstring_from_z(L"Windows.ApplicationModel.Package", n);
    }
    static HRESULT STDMETHODCALLTYPE statics_trust(StaticsVtbl**, TrustLevel* t) {
        if (!t) return E_POINTER;
        *t = BaseTrust;
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE statics_current(StaticsVtbl**, IPackage** out) {
        if (!out) return E_POINTER;
        *out = new (std::nothrow) PackageObj(query_current_pkg());
        return *out ? S_OK : E_OUTOFMEMORY;
    }

    static inline StaticsVtbl s_statics_vtbl = {
        statics_qi, statics_addref, statics_release, statics_iids, statics_name, statics_trust, statics_current
    };
    StaticsVtbl* statics_iface = &s_statics_vtbl;

    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID iid, void** out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        if (IsEqualIID(iid, IID_IUnknown) || IsEqualIID(iid, IID_IInspectable) || IsEqualIID(iid, IID_IActivationFactory)) {
            *out = static_cast<IActivationFactory*>(this);
            return S_OK;
        }
        if (IsEqualIID(iid, kIID_IPackageStatics)) {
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
        return make_hstring_from_z(L"Windows.ApplicationModel.Package", n);
    }
    HRESULT STDMETHODCALLTYPE GetTrustLevel(TrustLevel* t) override {
        if (!t) return E_POINTER;
        *t = BaseTrust;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE ActivateInstance(IInspectable** out) override {
        if (!out) return E_POINTER;
        *out = new (std::nothrow) PackageObj(query_current_pkg());
        return *out ? S_OK : E_OUTOFMEMORY;
    }
} g_package_factory;

HRESULT STDMETHODCALLTYPE PackageFactory::statics_qi(StaticsVtbl**, REFIID iid, void** out) {
    return g_package_factory.QueryInterface(iid, out);
}

// ---------------------------------------------------------------------------
// ApplicationDataContainer (LocalSettings / RoamingSettings)
// ---------------------------------------------------------------------------

struct IApplicationDataContainer : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE get_Name(HSTRING* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Locality(uint32_t* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Values(IUnknown** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_Containers(IUnknown** value) = 0;
};

struct AppDataContainerObj final : WinRtObject<IApplicationDataContainer> {
    std::wstring name;
    uint32_t locality;
    AppDataContainerObj(std::wstring n, uint32_t l) : name(std::move(n)), locality(l) {}

    bool matches_iid(REFIID iid) const override { return IsEqualIID(iid, kIID_IApplicationDataContainer); }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* n) override {
        return make_hstring_from_z(L"Windows.Storage.ApplicationDataContainer", n);
    }
    HRESULT STDMETHODCALLTYPE get_Name(HSTRING* value) override {
        return make_hstring_from_z(name.c_str(), value);
    }
    HRESULT STDMETHODCALLTYPE get_Locality(uint32_t* value) override {
        if (!value) return E_POINTER;
        *value = locality;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_Values(IUnknown** value) override {
        if (!value) return E_POINTER;
        *value = nullptr;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_Containers(IUnknown** value) override {
        if (!value) return E_POINTER;
        *value = nullptr;
        return S_OK;
    }
};

// ---------------------------------------------------------------------------
// ApplicationData + IApplicationDataStatics
// ---------------------------------------------------------------------------

struct IApplicationData : IInspectable {
    virtual HRESULT STDMETHODCALLTYPE get_Version(uint32_t* value) = 0;
    virtual HRESULT STDMETHODCALLTYPE SetVersionAsync(uint32_t desiredVersion, IUnknown* handler, IUnknown** op) = 0;
    virtual HRESULT STDMETHODCALLTYPE ClearAsyncOverloadDefault(IUnknown** op) = 0;
    virtual HRESULT STDMETHODCALLTYPE ClearAsync(uint32_t locality, IUnknown** op) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_LocalSettings(IApplicationDataContainer** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_RoamingSettings(IApplicationDataContainer** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_LocalFolder(IStorageItem** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_RoamingFolder(IStorageItem** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE get_TemporaryFolder(IStorageItem** value) = 0;
    virtual HRESULT STDMETHODCALLTYPE add_DataChanged(IUnknown*, EventRegistrationTokenCompat* tok) = 0;
    virtual HRESULT STDMETHODCALLTYPE remove_DataChanged(EventRegistrationTokenCompat tok) = 0;
    virtual HRESULT STDMETHODCALLTYPE SignalDataChanged() = 0;
    virtual HRESULT STDMETHODCALLTYPE get_RoamingStorageQuota(uint64_t* value) = 0;
};

struct AppDataObj final : WinRtObject<IApplicationData> {
    std::wstring base_dir;
    std::wstring family;

    AppDataObj() {
        UwpPackageInfo info = query_current_pkg();
        base_dir = reinterpret_cast<const wchar_t*>(info.local_data_dir);
        family = reinterpret_cast<const wchar_t*>(info.family_name);
        if (base_dir.empty()) base_dir = L"C:\\Users\\user\\AppData\\Local\\Packages\\Default";
        ensure_dir_tree(base_dir);
    }

    bool matches_iid(REFIID iid) const override { return IsEqualIID(iid, kIID_IApplicationData); }
    HRESULT STDMETHODCALLTYPE GetRuntimeClassName(HSTRING* n) override {
        return make_hstring_from_z(L"Windows.Storage.ApplicationData", n);
    }

    HRESULT STDMETHODCALLTYPE get_Version(uint32_t* value) override {
        if (!value) return E_POINTER;
        *value = 1;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE SetVersionAsync(uint32_t, IUnknown*, IUnknown** op) override {
        if (op) *op = nullptr;
        return E_NOTIMPL;
    }
    HRESULT STDMETHODCALLTYPE ClearAsyncOverloadDefault(IUnknown** op) override {
        if (op) *op = nullptr;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE ClearAsync(uint32_t, IUnknown** op) override {
        if (op) *op = nullptr;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE get_LocalSettings(IApplicationDataContainer** value) override {
        if (!value) return E_POINTER;
        *value = new (std::nothrow) AppDataContainerObj(L"LocalSettings", 0);
        return *value ? S_OK : E_OUTOFMEMORY;
    }
    HRESULT STDMETHODCALLTYPE get_RoamingSettings(IApplicationDataContainer** value) override {
        if (!value) return E_POINTER;
        *value = new (std::nothrow) AppDataContainerObj(L"RoamingSettings", 1);
        return *value ? S_OK : E_OUTOFMEMORY;
    }
    HRESULT STDMETHODCALLTYPE get_LocalFolder(IStorageItem** value) override {
        if (!value) return E_POINTER;
        *value = new (std::nothrow) StorageFolderObj(base_dir + L"\\LocalState");
        return *value ? S_OK : E_OUTOFMEMORY;
    }
    HRESULT STDMETHODCALLTYPE get_RoamingFolder(IStorageItem** value) override {
        if (!value) return E_POINTER;
        *value = new (std::nothrow) StorageFolderObj(base_dir + L"\\RoamingState");
        return *value ? S_OK : E_OUTOFMEMORY;
    }
    HRESULT STDMETHODCALLTYPE get_TemporaryFolder(IStorageItem** value) override {
        if (!value) return E_POINTER;
        *value = new (std::nothrow) StorageFolderObj(base_dir + L"\\TempState");
        return *value ? S_OK : E_OUTOFMEMORY;
    }
    HRESULT STDMETHODCALLTYPE add_DataChanged(IUnknown*, EventRegistrationTokenCompat* tok) override {
        if (tok) tok->value = 1;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE remove_DataChanged(EventRegistrationTokenCompat) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE SignalDataChanged() override { return S_OK; }
    HRESULT STDMETHODCALLTYPE get_RoamingStorageQuota(uint64_t* value) override {
        if (!value) return E_POINTER;
        *value = 100 * 1024;
        return S_OK;
    }
};

struct AppDataFactory final : IActivationFactory {
    struct StaticsVtbl {
        HRESULT (STDMETHODCALLTYPE* QueryInterface)(StaticsVtbl** self, REFIID iid, void** out);
        ULONG (STDMETHODCALLTYPE* AddRef)(StaticsVtbl** self);
        ULONG (STDMETHODCALLTYPE* Release)(StaticsVtbl** self);
        HRESULT (STDMETHODCALLTYPE* GetIids)(StaticsVtbl** self, ULONG*, IID**);
        HRESULT (STDMETHODCALLTYPE* GetRuntimeClassName)(StaticsVtbl** self, HSTRING*);
        HRESULT (STDMETHODCALLTYPE* GetTrustLevel)(StaticsVtbl** self, TrustLevel*);
        HRESULT (STDMETHODCALLTYPE* get_Current)(StaticsVtbl** self, IApplicationData** out);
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
        return make_hstring_from_z(L"Windows.Storage.ApplicationData", n);
    }
    static HRESULT STDMETHODCALLTYPE statics_trust(StaticsVtbl**, TrustLevel* t) {
        if (!t) return E_POINTER;
        *t = BaseTrust;
        return S_OK;
    }
    static HRESULT STDMETHODCALLTYPE statics_current(StaticsVtbl**, IApplicationData** out) {
        if (!out) return E_POINTER;
        *out = new (std::nothrow) AppDataObj();
        return *out ? S_OK : E_OUTOFMEMORY;
    }

    static inline StaticsVtbl s_statics_vtbl = {
        statics_qi, statics_addref, statics_release, statics_iids, statics_name, statics_trust, statics_current
    };
    StaticsVtbl* statics_iface = &s_statics_vtbl;

    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID iid, void** out) override {
        if (!out) return E_POINTER;
        *out = nullptr;
        if (IsEqualIID(iid, IID_IUnknown) || IsEqualIID(iid, IID_IInspectable) || IsEqualIID(iid, IID_IActivationFactory)) {
            *out = static_cast<IActivationFactory*>(this);
            return S_OK;
        }
        if (IsEqualIID(iid, kIID_IApplicationDataStatics)) {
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
        return make_hstring_from_z(L"Windows.Storage.ApplicationData", n);
    }
    HRESULT STDMETHODCALLTYPE GetTrustLevel(TrustLevel* t) override {
        if (!t) return E_POINTER;
        *t = BaseTrust;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE ActivateInstance(IInspectable** out) override {
        if (!out) return E_POINTER;
        *out = new (std::nothrow) AppDataObj();
        return *out ? S_OK : E_OUTOFMEMORY;
    }
} g_appdata_factory;

HRESULT STDMETHODCALLTYPE AppDataFactory::statics_qi(StaticsVtbl**, REFIID iid, void** out) {
    return g_appdata_factory.QueryInterface(iid, out);
}

}  // namespace

IActivationFactory* get_package_factory(const wchar_t* class_id) {
    if (!class_id) return nullptr;
    if (std::wcscmp(class_id, L"Windows.ApplicationModel.Package") == 0) return &g_package_factory;
    if (std::wcscmp(class_id, L"Windows.Storage.ApplicationData") == 0) return &g_appdata_factory;
    return nullptr;
}

}  // namespace pntwinrt
