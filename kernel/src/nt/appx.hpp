// AppxManifest parser, AppContainer sandbox isolation, and UWP Process Lifetime Management (PLM).
#pragma once
#include <memory>
#include <string>
#include <vector>

#include "../nt.hpp"

namespace pn {

struct Call;
struct File;

// Capability bit flags stored in shared AppContainer records.
enum : u64 {
    kCapInternetClient       = 1ull << 0,
    kCapInternetClientServer = 1ull << 1,
    kCapPrivateNetwork       = 1ull << 2,
    kCapPicturesLibrary      = 1ull << 3,
    kCapVideosLibrary        = 1ull << 4,
    kCapMusicLibrary         = 1ull << 5,
    kCapDocumentsLibrary     = 1ull << 6,
    kCapRemovableStorage     = 1ull << 7,
    kCapBroadFileSystemAccess = 1ull << 8,
    kCapSharedUserCerts      = 1ull << 9,
    kCapRunFullTrust         = 1ull << 10,
    kCapCodeGeneration       = 1ull << 11,
    kCapWebcam               = 1ull << 12,
    kCapMicrophone           = 1ull << 13,
    kCapLocation             = 1ull << 14,
};

enum class PlmAppState : u32 {
    NotRunning = 0,
    Launching  = 1,
    Running    = 2,
    Suspending = 3,
    Suspended  = 4,
    Resuming   = 5,
    Terminated = 6,
};

// Pending PLM event flags delivered to CoreApplication via IOCTL_UWP_PLM_POLL.
enum : u32 {
    kPlmEvSuspending        = 1u << 0,
    kPlmEvResuming          = 1u << 1,
    kPlmEvEnteredBackground = 1u << 2,
    kPlmEvLeavingBackground = 1u << 3,
    kPlmEvTerminating       = 1u << 4,
};

// IOCTL codes for \Device\PntUwp (FILE_DEVICE_UNKNOWN = 0x22, function 0x800..0x806, METHOD_BUFFERED).
constexpr u32 IOCTL_UWP_REGISTER_MANIFEST = 0x22A000;
constexpr u32 IOCTL_UWP_QUERY_PACKAGE     = 0x22A004;
constexpr u32 IOCTL_UWP_LIST_PACKAGES     = 0x22A008;
constexpr u32 IOCTL_UWP_PLM_POLL          = 0x22A00C;
constexpr u32 IOCTL_UWP_PLM_ACK           = 0x22A010;
constexpr u32 IOCTL_UWP_SET_CORE_WINDOW   = 0x22A014;
constexpr u32 IOCTL_UWP_PLM_CONTROL       = 0x22A018;

struct AppxCapSid {
    u8 count = 0;
    u32 subs[15] = {};
    char name[64] = {};
};

struct AppxMeta {
    u32 slot = 0;
    u32 ac_number = 0;
    bool is_package = false;
    u64 cap_flags = 0;
    u32 ac_count = 0;
    u32 ac_subs[15] = {};
    std::u16string name;
    std::u16string publisher;
    std::u16string publisher_id;
    std::u16string version;
    std::u16string arch;
    std::u16string resource_id;
    std::u16string family_name;
    std::u16string full_name;
    std::u16string display_name;
    std::u16string publisher_display_name;
    std::u16string description;
    std::u16string logo;
    std::u16string install_dir;
    std::u16string local_data_dir;
    std::u16string app_id;
    std::u16string executable;
    std::u16string entry_point;
    std::u16string sid_string;
};

// ABI structures exchanged over \Device\PntUwp (shared layout with driver/winrt).
struct UwpPackageInfo {
    u32 size;
    u32 slot;
    u32 ac_number;
    u32 is_package;
    u64 cap_flags;
    u32 ac_sub_count;
    u32 ac_subs[15];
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

struct UwpPlmEvent {
    u32 pid;
    u32 pkg_slot;
    u32 state;
    u32 pending_mask;
    u64 deadline_ms;
    u32 active_deferrals;
    u32 reserved;
};

struct UwpRegisterManifestReq {
    u32 size;
    u32 flags;
    char16_t install_dir[260];
    char16_t manifest_path[260];
};

struct UwpPlmAckReq {
    u32 size;
    u32 ev_mask;
    i32 deferral_delta;  // +1 acquire deferral, -1 complete deferral, 0 ack completion
    u32 reserved;
};

struct UwpSetCoreWindowReq {
    u32 size;
    u32 flags;
    u64 hwnd;
};

struct UwpPlmControlReq {
    u32 size;
    u32 target_pid;
    u32 op;  // 1 = suspend, 2 = resume, 3 = terminate, 4 = query
    u32 timeout_ms;
};

// SHA-256 + Windows identity derivation helpers.
std::u16string appx_publisher_id(const std::u16string& publisher);
std::vector<u32> appx_derive_appcontainer_sid(const std::u16string& moniker);
AppxCapSid appx_derive_capability_sid(const std::string& cap_name);
std::u16string appx_format_sid(u8 authority, const u32* subs, u8 count);

// Registers an AppxManifest.xml file (host path) whose package root is `install_dir_dos`.
// Creates package AppData directories and returns the SLOT_APPX slot (>0) or 0 on error.
u32 appx_register_manifest(const std::string& host_manifest, const std::u16string& install_dir_dos,
                           std::string* error_out = nullptr);

// Looks up or creates an AppContainer record for NtCreateLowBoxToken.
u32 appx_find_or_create_lowbox(u64 package_sid_guest, u32 cap_count, u64 caps_guest);
u32 appx_find_by_family(const std::u16string& family_name);
u32 appx_find_by_full_name(const std::u16string& full_name);
u32 appx_find_by_image(const std::u16string& nt_path);

bool appx_slot_sid(u32 ac_slot, std::vector<u32>& subs_out);
std::u16string appx_slot_sid_string(u32 ac_slot);
std::vector<AppxCapSid> appx_slot_caps(u32 ac_slot);
bool appx_package_meta(u32 ac_slot, AppxMeta& out);
u32 appx_package_slot_for_image(const std::u16string& nt_path);

// AppContainer filesystem sandbox enforcement called from nt/file.cpp.
NTSTATUS appx_check_file_access(u32 ac_slot, const std::string& host_path, u32 desired_access,
                                u32 disposition, u32 options);

// Process Lifetime Management (PLM) in SLOT_PLM.
void plm_register_process(u32 pid, i32 host_pid, u32 ac_slot);
void plm_unregister_process(u32 pid);
void plm_set_window(u32 pid, u64 hwnd);
void plm_window_visibility(u64 hwnd, bool visible, bool minimized);
bool plm_suspend_process(u32 pid, u32 timeout_ms = 5000);
bool plm_resume_process(u32 pid);
void plm_tick_deadlines();

// \Device\PntUwp IOCTL handler.
NTSTATUS uwp_ioctl(Call& c, const std::shared_ptr<File>& f, u32 code, u64 in, u32 in_len,
                   u64 out, u32 out_len, u64& info);

}  // namespace pn
