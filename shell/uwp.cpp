#include "uwp.hpp"

#include <windows.h>
#include <shlwapi.h>

#include <cstdint>
#include <cstring>
#include <string>
#include <vector>

namespace uwp {

namespace {

constexpr DWORD IOCTL_UWP_REGISTER_MANIFEST = 0x22A000;
constexpr DWORD IOCTL_UWP_QUERY_PACKAGE     = 0x22A004;
constexpr DWORD IOCTL_UWP_LIST_PACKAGES     = 0x22A008;
constexpr DWORD IOCTL_UWP_PLM_CONTROL       = 0x22A018;

struct UwpRegisterManifestReq {
    uint32_t size;
    uint32_t flags;
    char16_t install_dir[260];
    char16_t manifest_path[260];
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

struct UwpPlmControlReq {
    uint32_t size;
    uint32_t target_pid;
    uint32_t op;
    uint32_t timeout_ms;
};

struct UwpPlmEvent {
    uint32_t pid;
    uint32_t pkg_slot;
    uint32_t state;
    uint32_t pending_mask;
    uint64_t deadline_ms;
    uint32_t active_deferrals;
    uint32_t reserved;
};

struct AlignSid {
    uint8_t revision;
    uint8_t sub_count;
    SID_IDENTIFIER_AUTHORITY auth;
    uint32_t subs[15];
};

using FnNtCreateLowBoxToken = LONG(NTAPI *)(
    PHANDLE token_out,
    HANDLE existing_token,
    ACCESS_MASK access,
    void *object_attrs,
    void *package_sid,
    ULONG cap_count,
    void *capabilities,
    ULONG handle_count,
    HANDLE *handles);

bool uwp_ioctl(DWORD code, const void *in_buf, DWORD in_len, void *out_buf, DWORD out_len, DWORD *got_out = nullptr) {
    HANDLE h = CreateFileW(L"\\\\.\\PntUwp", GENERIC_READ | GENERIC_WRITE,
                           FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr, OPEN_EXISTING, 0, nullptr);
    if (h == INVALID_HANDLE_VALUE) return false;
    DWORD got = 0;
    BOOL ok = DeviceIoControl(h, code, const_cast<void *>(in_buf), in_len, out_buf, out_len, &got, nullptr);
    CloseHandle(h);
    if (got_out) *got_out = got;
    return ok != FALSE;
}

void copy_w_to_u16(char16_t *dst, size_t cap, const std::wstring &src) {
    size_t n = src.size() < (cap - 1) ? src.size() : (cap - 1);
    for (size_t i = 0; i < n; ++i) dst[i] = static_cast<char16_t>(src[i]);
    dst[n] = 0;
}

int launch_package(const wchar_t *target) {
    std::wstring path(target);
    wchar_t full[MAX_PATH] = {};
    if (GetFullPathNameW(path.c_str(), MAX_PATH, full, nullptr)) path = full;

    std::wstring manifest = path;
    std::wstring install_dir = path;
    DWORD attrs = GetFileAttributesW(path.c_str());
    if (attrs != INVALID_FILE_ATTRIBUTES && (attrs & FILE_ATTRIBUTE_DIRECTORY)) {
        while (install_dir.size() > 3 && install_dir.back() == L'\\') install_dir.pop_back();
        manifest = install_dir + L"\\AppxManifest.xml";
    } else {
        size_t pos = install_dir.rfind(L'\\');
        if (pos != std::wstring::npos) install_dir.resize(pos);
    }

    UwpRegisterManifestReq req{};
    req.size = sizeof(req);
    copy_w_to_u16(req.install_dir, 260, install_dir);
    copy_w_to_u16(req.manifest_path, 260, manifest);

    UwpPackageInfo info{};
    DWORD got = 0;
    if (!uwp_ioctl(IOCTL_UWP_REGISTER_MANIFEST, &req, sizeof(req), &info, sizeof(info), &got) ||
        got < sizeof(info) || !info.executable[0]) {
        return 1;
    }

    std::wstring exe_path(reinterpret_cast<const wchar_t *>(info.executable));
    if (exe_path.find(L':') == std::wstring::npos && exe_path.rfind(L"\\", 0) != 0) {
        exe_path = install_dir + L"\\" + exe_path;
    }

    HMODULE ntdll = GetModuleHandleW(L"ntdll.dll");
    auto nt_create_lowbox = reinterpret_cast<FnNtCreateLowBoxToken>(
        reinterpret_cast<void *>(ntdll ? GetProcAddress(ntdll, "NtCreateLowBoxToken") : nullptr));
    if (!nt_create_lowbox) return 2;

    HANDLE cur_token = nullptr;
    if (!OpenProcessToken(GetCurrentProcess(), TOKEN_ALL_ACCESS, &cur_token)) return 3;

    AlignSid pkg_sid{};
    pkg_sid.revision = 1;
    pkg_sid.sub_count = static_cast<uint8_t>(info.ac_sub_count <= 15 ? info.ac_sub_count : 12);
    pkg_sid.auth = {{0, 0, 0, 0, 0, 15}};  // SECURITY_APP_PACKAGE_AUTHORITY (S-1-15)
    for (uint8_t i = 0; i < pkg_sid.sub_count; ++i) pkg_sid.subs[i] = info.ac_subs[i];

    HANDLE lowbox = nullptr;
    LONG nt_st = nt_create_lowbox(&lowbox, cur_token, TOKEN_ALL_ACCESS, nullptr, &pkg_sid, 0, nullptr, 0, nullptr);
    CloseHandle(cur_token);
    if (nt_st < 0 || !lowbox) return 4;

    std::wstring cmd = L"\"" + exe_path + L"\"";
    STARTUPINFOW si{};
    si.cb = sizeof(si);
    PROCESS_INFORMATION pi{};
    BOOL launched = CreateProcessAsUserW(
        lowbox,
        exe_path.c_str(),
        cmd.data(),
        nullptr, nullptr,
        FALSE,
        CREATE_DEFAULT_ERROR_MODE,
        nullptr,
        install_dir.c_str(),
        &si, &pi);
    CloseHandle(lowbox);
    if (!launched) return 5;

    CloseHandle(pi.hThread);
    CloseHandle(pi.hProcess);
    return 0;
}

int control_plm(uint32_t op, uint32_t pid) {
    UwpPlmControlReq req{};
    req.size = sizeof(req);
    req.target_pid = pid;
    req.op = op;
    req.timeout_ms = 5000;
    UwpPlmEvent ev{};
    return uwp_ioctl(IOCTL_UWP_PLM_CONTROL, &req, sizeof(req), &ev, sizeof(ev)) ? 0 : 1;
}

}  // namespace

int run_command(int argc, wchar_t **argv) {
    if (argc < 3) return 1;
    if (!wcscmp(argv[2], L"--suspend") && argc >= 4) {
        return control_plm(1, static_cast<uint32_t>(_wtoi(argv[3])));
    }
    if (!wcscmp(argv[2], L"--resume") && argc >= 4) {
        return control_plm(2, static_cast<uint32_t>(_wtoi(argv[3])));
    }
    if (!wcscmp(argv[2], L"--terminate") && argc >= 4) {
        return control_plm(3, static_cast<uint32_t>(_wtoi(argv[3])));
    }
    if (!wcscmp(argv[2], L"--list")) {
        std::vector<uint8_t> buf(4 + 64 * sizeof(UwpPackageInfo), 0);
        DWORD got = 0;
        if (!uwp_ioctl(IOCTL_UWP_LIST_PACKAGES, nullptr, 0, buf.data(), static_cast<DWORD>(buf.size()), &got)) {
            return 1;
        }
        return 0;
    }
    return launch_package(argv[2]);
}

}  // namespace uwp
