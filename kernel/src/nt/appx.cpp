// AppxManifest.xml parser, AppContainer sandbox isolation, and UWP Process Lifetime Management (PLM).
#include "appx.hpp"

#include <dirent.h>
#include <fcntl.h>
#include <signal.h>
#include <strings.h>
#include <sys/stat.h>
#include <unistd.h>

#include <algorithm>
#include <cctype>
#include <cstring>
#include <vector>

#include "../boot.hpp"
#include "../file.hpp"
#include "../fs.hpp"
#include "../ke.hpp"
#include "../log.hpp"
#include "../syscall.hpp"
#include "../vm.hpp"
#include "../win32k/session.hpp"
#include "token.hpp"

namespace pn {

namespace {

// ---- compact SHA-256 (RFC 6234) ------------------------------------------------------------

struct Sha256 {
    u32 h[8] = {0x6A09E667u, 0xBB67AE85u, 0x3C6EF372u, 0xA54FF53Au,
                0x510E527Fu, 0x9B05688Cu, 0x1F83D9ABu, 0x5BE0CD19u};
    u64 bits = 0;
    u8 buf[64]{};
    size_t len = 0;

    static constexpr u32 rotr(u32 x, u32 n) { return (x >> n) | (x << (32 - n)); }

    void block(const u8* p) {
        static constexpr u32 k[64] = {
            0x428a2f98u, 0x71374491u, 0xb5c0fbcfu, 0xe9b5dba5u, 0x3956c25bu, 0x59f111f1u, 0x923f82a4u, 0xab1c5ed5u,
            0xd807aa98u, 0x12835b01u, 0x243185beu, 0x550c7dc3u, 0x72be5d74u, 0x80deb1feu, 0x9bdc06a7u, 0xc19bf174u,
            0xe49b69c1u, 0xefbe4786u, 0x0fc19dc6u, 0x240ca1ccu, 0x2de92c6fu, 0x4a7484aau, 0x5cb0a9dcu, 0x76f988dau,
            0x983e5152u, 0xa831c66du, 0xb00327c8u, 0xbf597fc7u, 0xc6e00bf3u, 0xd5a79147u, 0x06ca6351u, 0x14292967u,
            0x27b70a85u, 0x2e1b2138u, 0x4d2c6dfcu, 0x53380d13u, 0x650a7354u, 0x766a0abbu, 0x81c2c92eu, 0x92722c85u,
            0xa2bfe8a1u, 0xa81a664bu, 0xc24b8b70u, 0xc76c51a3u, 0xd192e819u, 0xd6990624u, 0xf40e3585u, 0x106aa070u,
            0x19a4c116u, 0x1e376c08u, 0x2748774cu, 0x34b0bcb5u, 0x391c0cb3u, 0x4ed8aa4au, 0x5b9cca4fu, 0x682e6ff3u,
            0x748f82eeu, 0x78a5636fu, 0x84c87814u, 0x8cc70208u, 0x90befffau, 0xa4506cebu, 0xbef9a3f7u, 0xc67178f2u,
        };
        u32 w[64];
        for (int i = 0; i < 16; ++i)
            w[i] = (u32(p[4 * i]) << 24) | (u32(p[4 * i + 1]) << 16) | (u32(p[4 * i + 2]) << 8) | u32(p[4 * i + 3]);
        for (int i = 16; i < 64; ++i) {
            u32 s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >> 3);
            u32 s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16] + s0 + w[i - 7] + s1;
        }
        u32 a = h[0], b = h[1], c = h[2], d = h[3], e = h[4], f = h[5], g = h[6], hh = h[7];
        for (int i = 0; i < 64; ++i) {
            u32 s1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
            u32 ch = (e & f) ^ ((~e) & g);
            u32 t1 = hh + s1 + ch + k[i] + w[i];
            u32 s0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
            u32 maj = (a & b) ^ (a & c) ^ (b & c);
            u32 t2 = s0 + maj;
            hh = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2;
        }
        h[0] += a; h[1] += b; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += hh;
    }

    void update(const void* data, size_t n) {
        const auto* p = static_cast<const u8*>(data);
        bits += u64(n) * 8;
        while (n > 0) {
            size_t take = std::min(n, 64 - len);
            std::memcpy(buf + len, p, take);
            len += take;
            p += take;
            n -= take;
            if (len == 64) {
                block(buf);
                len = 0;
            }
        }
    }

    std::array<u8, 32> finish() {
        buf[len++] = 0x80;
        if (len > 56) {
            while (len < 64) buf[len++] = 0;
            block(buf);
            len = 0;
        }
        while (len < 56) buf[len++] = 0;
        for (int i = 7; i >= 0; --i) buf[len++] = static_cast<u8>((bits >> (i * 8)) & 0xFF);
        block(buf);
        std::array<u8, 32> out{};
        for (int i = 0; i < 8; ++i) {
            out[4 * i]     = static_cast<u8>((h[i] >> 24) & 0xFF);
            out[4 * i + 1] = static_cast<u8>((h[i] >> 16) & 0xFF);
            out[4 * i + 2] = static_cast<u8>((h[i] >> 8) & 0xFF);
            out[4 * i + 3] = static_cast<u8>(h[i] & 0xFF);
        }
        return out;
    }
};

std::u16string locase_u16(std::u16string s) {
    for (char16_t& c : s)
        if (c >= u'A' && c <= u'Z') c = static_cast<char16_t>(c + 32);
    return s;
}

std::string locase_ascii(std::string s) {
    for (char& c : s)
        if (c >= 'A' && c <= 'Z') c = static_cast<char>(c + 32);
    return s;
}

template <size_t N>
void copy_u16(char16_t (&dst)[N], const std::u16string& src) {
    std::memset(dst, 0, sizeof(dst));
    size_t n = std::min(N - 1, src.size());
    if (n) std::memcpy(dst, src.data(), n * sizeof(char16_t));
}

template <size_t N>
std::u16string read_u16_fixed(const char16_t (&src)[N]) {
    size_t n = 0;
    while (n < N && src[n] != 0) ++n;
    return std::u16string(src, n);
}

// ---- shared memory state for Appx packages and LowBox containers -------------------------

constexpr size_t kMaxAppxRecords = 512;
constexpr size_t kMaxPlmEntries = 64;

struct AppxRecord {
    bool used = false;
    bool is_package = false;
    u32 slot = 0;
    u32 ac_number = 0;
    u64 cap_flags = 0;
    u32 ac_count = 0;
    u32 ac_subs[15] = {};
    u32 extra_cap_count = 0;
    AppxCapSid extra_caps[32] = {};
    char16_t name[128] = {};
    char16_t publisher[256] = {};
    char16_t publisher_id[32] = {};
    char16_t version[64] = {};
    char16_t arch[32] = {};
    char16_t resource_id[64] = {};
    char16_t family_name[256] = {};
    char16_t full_name[320] = {};
    char16_t display_name[128] = {};
    char16_t publisher_display_name[128] = {};
    char16_t description[256] = {};
    char16_t logo[260] = {};
    char16_t install_dir[260] = {};
    char16_t local_data_dir[260] = {};
    char16_t app_id[128] = {};
    char16_t executable[260] = {};
    char16_t entry_point[256] = {};
    char16_t sid_string[128] = {};
    char install_host[512] = {};
    char local_data_host[512] = {};
};

struct AppxState {
    win32k::ShmLock lock;
    u32 next_pkg_slot = 1;     // 1..255 reserved for registered Appx packages
    u32 next_dyn_slot = 256;   // 256..511 reserved for dynamic NtCreateLowBoxToken containers
    u32 next_ac_number = 1;
    AppxRecord records[kMaxAppxRecords]{};
};

struct PlmEntry {
    bool used = false;
    bool acknowledged = false;
    bool freeze_pending = false;
    bool frozen = false;
    u32 pid = 0;
    i32 host_pid = 0;
    u32 pkg_slot = 0;
    PlmAppState state = PlmAppState::NotRunning;
    u64 hwnd = 0;
    u32 pending_mask = 0;
    u32 active_deferrals = 0;
    u64 suspend_deadline_ms = 0;
    u64 last_transition_ms = 0;
};

struct PlmTable {
    win32k::ShmLock lock;
    win32k::ShmEvent ev;
    PlmEntry entries[kMaxPlmEntries]{};
};

struct ShmGuard {
    win32k::ShmLock& lk;
    explicit ShmGuard(win32k::ShmLock& l) : lk(l) { lk.lock(); }
    ~ShmGuard() { lk.unlock(); }
    ShmGuard(const ShmGuard&) = delete;
};

AppxState& appx_state() { return win32k::shared_state<AppxState>(win32k::SLOT_APPX); }
PlmTable& plm_table() { return win32k::shared_state<PlmTable>(win32k::SLOT_PLM); }

u64 cap_flag_for_name(const std::string& cap_raw) {
    const std::string cap = locase_ascii(cap_raw);
    if (cap == "internetclient") return kCapInternetClient;
    if (cap == "internetclientserver") return kCapInternetClientServer;
    if (cap == "privatenetworkclientserver") return kCapPrivateNetwork;
    if (cap == "pictureslibrary") return kCapPicturesLibrary;
    if (cap == "videoslibrary") return kCapVideosLibrary;
    if (cap == "musiclibrary") return kCapMusicLibrary;
    if (cap == "documentslibrary") return kCapDocumentsLibrary;
    if (cap == "removablestorage") return kCapRemovableStorage;
    if (cap == "broadfilesystemaccess") return kCapBroadFileSystemAccess;
    if (cap == "sharedusercertificates") return kCapSharedUserCerts;
    if (cap == "runfulltrust") return kCapRunFullTrust;
    if (cap == "codegeneration") return kCapCodeGeneration;
    if (cap == "webcam") return kCapWebcam;
    if (cap == "microphone") return kCapMicrophone;
    if (cap == "location") return kCapLocation;
    return 0;
}

u64 cap_flag_for_sid(const AppxCapSid& sid) {
    if (sid.count == 1) {
        switch (sid.subs[0]) {
            case 1: return kCapInternetClient;
            case 2: return kCapInternetClientServer;
            case 3: return kCapPrivateNetwork;
            case 4: return kCapPicturesLibrary;
            case 5: return kCapVideosLibrary;
            case 6: return kCapMusicLibrary;
            case 7: return kCapDocumentsLibrary;
            case 9: return kCapSharedUserCerts;
            case 10: return kCapRemovableStorage;
            default: break;
        }
    }
    return cap_flag_for_name(sid.name);
}

// ---- zero-dependency XML reader for AppxManifest.xml ---------------------------------------

struct XmlAttr {
    std::string name;
    std::string value;
};

struct XmlNode {
    std::string tag;
    std::vector<XmlAttr> attrs;
    std::string text;
    std::vector<XmlNode> children;

    std::string attr(const char* name) const {
        for (const auto& a : attrs) {
            // Match exact or local name after ':'.
            std::string local = a.name;
            if (auto c = local.find(':'); c != std::string::npos) local = local.substr(c + 1);
            if (!strcasecmp(a.name.c_str(), name) || !strcasecmp(local.c_str(), name)) return a.value;
        }
        return {};
    }

    const XmlNode* child(const char* local_tag) const {
        for (const auto& ch : children) {
            if (!strcasecmp(ch.local_name().c_str(), local_tag)) return &ch;
        }
        return nullptr;
    }

    std::string local_name() const {
        auto c = tag.find(':');
        return c == std::string::npos ? tag : tag.substr(c + 1);
    }
};

std::string decode_xml_entities(const std::string& in) {
    std::string out;
    out.reserve(in.size());
    for (size_t i = 0; i < in.size(); ++i) {
        if (in[i] == '&') {
            auto semi = in.find(';', i);
            if (semi != std::string::npos && semi - i <= 10) {
                std::string ent = in.substr(i + 1, semi - i - 1);
                if (ent == "amp") out.push_back('&');
                else if (ent == "lt") out.push_back('<');
                else if (ent == "gt") out.push_back('>');
                else if (ent == "quot") out.push_back('"');
                else if (ent == "apos") out.push_back('\'');
                else if (!ent.empty() && ent[0] == '#') {
                    unsigned long cp = (ent.size() > 1 && (ent[1] == 'x' || ent[1] == 'X'))
                                           ? std::strtoul(ent.c_str() + 2, nullptr, 16)
                                           : std::strtoul(ent.c_str() + 1, nullptr, 10);
                    if (cp < 0x80) out.push_back(static_cast<char>(cp));
                    else if (cp < 0x800) {
                        out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
                        out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
                    } else if (cp < 0x10000) {
                        out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
                        out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
                        out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
                    }
                } else {
                    out += '&' + ent + ';';
                }
                i = semi;
                continue;
            }
        }
        out.push_back(in[i]);
    }
    return out;
}

std::string utf16le_to_utf8(const u8* bytes, size_t nbytes) {
    std::u16string u16;
    u16.reserve(nbytes / 2);
    for (size_t i = 0; i + 1 < nbytes; i += 2) {
        char16_t ch = static_cast<char16_t>(bytes[i] | (static_cast<char16_t>(bytes[i + 1]) << 8));
        if (ch != 0) u16.push_back(ch);
    }
    return narrow(u16);
}

std::string load_xml_utf8(const std::string& host_path) {
    int fd = ::open(host_path.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0) return {};
    struct stat sb {};
    if (fstat(fd, &sb) != 0 || sb.st_size <= 0 || sb.st_size > 8 * 1024 * 1024) {
        ::close(fd);
        return {};
    }
    std::vector<u8> raw(static_cast<size_t>(sb.st_size));
    size_t got = 0;
    while (got < raw.size()) {
        ssize_t r = ::read(fd, raw.data() + got, raw.size() - got);
        if (r <= 0) break;
        got += static_cast<size_t>(r);
    }
    ::close(fd);
    raw.resize(got);
    if (raw.size() >= 2 && raw[0] == 0xFF && raw[1] == 0xFE) return utf16le_to_utf8(raw.data() + 2, raw.size() - 2);
    if (raw.size() >= 3 && raw[0] == 0xEF && raw[1] == 0xBB && raw[2] == 0xBF)
        return std::string(reinterpret_cast<const char*>(raw.data() + 3), raw.size() - 3);
    return std::string(reinterpret_cast<const char*>(raw.data()), raw.size());
}

bool parse_xml(const std::string& src, XmlNode& root_out) {
    size_t pos = 0;
    const size_t n = src.size();
    auto skip_ws = [&]() {
        while (pos < n && static_cast<unsigned char>(src[pos]) <= ' ') ++pos;
    };
    std::vector<XmlNode> stack;
    while (pos < n) {
        size_t lt = src.find('<', pos);
        if (lt == std::string::npos) break;
        if (lt > pos && !stack.empty()) {
            std::string chunk = decode_xml_entities(src.substr(pos, lt - pos));
            size_t b = 0, e = chunk.size();
            while (b < e && static_cast<unsigned char>(chunk[b]) <= ' ') ++b;
            while (e > b && static_cast<unsigned char>(chunk[e - 1]) <= ' ') --e;
            if (e > b) {
                if (!stack.back().text.empty()) stack.back().text.push_back(' ');
                stack.back().text.append(chunk, b, e - b);
            }
        }
        pos = lt + 1;
        if (pos >= n) break;
        if (src.compare(pos, 3, "!--") == 0) {
            size_t end = src.find("-->", pos + 3);
            pos = end == std::string::npos ? n : end + 3;
            continue;
        }
        if (src[pos] == '?') {
            size_t end = src.find("?>", pos + 1);
            pos = end == std::string::npos ? n : end + 2;
            continue;
        }
        if (src.compare(pos, 8, "![CDATA[") == 0) {
            size_t end = src.find("]]>", pos + 8);
            if (!stack.empty()) {
                size_t stop = end == std::string::npos ? n : end;
                stack.back().text.append(src, pos + 8, stop - (pos + 8));
            }
            pos = end == std::string::npos ? n : end + 3;
            continue;
        }
        if (src[pos] == '!') {
            size_t end = src.find('>', pos + 1);
            pos = end == std::string::npos ? n : end + 1;
            continue;
        }
        if (src[pos] == '/') {
            ++pos;
            size_t end = src.find('>', pos);
            std::string close_tag = src.substr(pos, end == std::string::npos ? n - pos : end - pos);
            while (!close_tag.empty() && static_cast<unsigned char>(close_tag.back()) <= ' ') close_tag.pop_back();
            pos = end == std::string::npos ? n : end + 1;
            if (stack.size() > 1) {
                XmlNode finished = std::move(stack.back());
                stack.pop_back();
                stack.back().children.push_back(std::move(finished));
            } else if (stack.size() == 1) {
                root_out = std::move(stack.back());
                stack.pop_back();
                return true;
            }
            (void)close_tag;
            continue;
        }
        XmlNode node;
        size_t tag_start = pos;
        while (pos < n && src[pos] != '>' && src[pos] != '/' && static_cast<unsigned char>(src[pos]) > ' ') ++pos;
        node.tag = src.substr(tag_start, pos - tag_start);
        bool self_close = false;
        while (pos < n) {
            skip_ws();
            if (pos >= n) break;
            if (src[pos] == '/') {
                self_close = true;
                ++pos;
                size_t gt = src.find('>', pos);
                pos = gt == std::string::npos ? n : gt + 1;
                break;
            }
            if (src[pos] == '>') {
                ++pos;
                break;
            }
            size_t kstart = pos;
            while (pos < n && src[pos] != '=' && src[pos] != '>' && src[pos] != '/' &&
                   static_cast<unsigned char>(src[pos]) > ' ')
                ++pos;
            std::string key = src.substr(kstart, pos - kstart);
            skip_ws();
            std::string val;
            if (pos < n && src[pos] == '=') {
                ++pos;
                skip_ws();
                if (pos < n && (src[pos] == '"' || src[pos] == '\'')) {
                    char q = src[pos++];
                    size_t vstart = pos;
                    while (pos < n && src[pos] != q) ++pos;
                    val = decode_xml_entities(src.substr(vstart, pos - vstart));
                    if (pos < n && src[pos] == q) ++pos;
                } else {
                    size_t vstart = pos;
                    while (pos < n && src[pos] != '>' && static_cast<unsigned char>(src[pos]) > ' ') ++pos;
                    val = decode_xml_entities(src.substr(vstart, pos - vstart));
                }
            }
            if (!key.empty()) node.attrs.push_back({std::move(key), std::move(val)});
        }
        if (self_close) {
            if (!stack.empty()) stack.back().children.push_back(std::move(node));
            else {
                root_out = std::move(node);
                return true;
            }
        } else {
            stack.push_back(std::move(node));
        }
    }
    if (!stack.empty()) {
        while (stack.size() > 1) {
            XmlNode finished = std::move(stack.back());
            stack.pop_back();
            stack.back().children.push_back(std::move(finished));
        }
        root_out = std::move(stack.back());
        return true;
    }
    return false;
}

void fill_meta(const AppxRecord& r, AppxMeta& out) {
    out.slot = r.slot;
    out.ac_number = r.ac_number;
    out.is_package = r.is_package;
    out.cap_flags = r.cap_flags;
    out.ac_count = r.ac_count;
    std::memcpy(out.ac_subs, r.ac_subs, sizeof(out.ac_subs));
    out.name = read_u16_fixed(r.name);
    out.publisher = read_u16_fixed(r.publisher);
    out.publisher_id = read_u16_fixed(r.publisher_id);
    out.version = read_u16_fixed(r.version);
    out.arch = read_u16_fixed(r.arch);
    out.resource_id = read_u16_fixed(r.resource_id);
    out.family_name = read_u16_fixed(r.family_name);
    out.full_name = read_u16_fixed(r.full_name);
    out.display_name = read_u16_fixed(r.display_name);
    out.publisher_display_name = read_u16_fixed(r.publisher_display_name);
    out.description = read_u16_fixed(r.description);
    out.logo = read_u16_fixed(r.logo);
    out.install_dir = read_u16_fixed(r.install_dir);
    out.local_data_dir = read_u16_fixed(r.local_data_dir);
    out.app_id = read_u16_fixed(r.app_id);
    out.executable = read_u16_fixed(r.executable);
    out.entry_point = read_u16_fixed(r.entry_point);
    out.sid_string = read_u16_fixed(r.sid_string);
}

void fill_uwp_info(const AppxRecord& r, UwpPackageInfo& out) {
    std::memset(&out, 0, sizeof(out));
    out.size = sizeof(UwpPackageInfo);
    out.slot = r.slot;
    out.ac_number = r.ac_number;
    out.is_package = r.is_package ? 1u : 0u;
    out.cap_flags = r.cap_flags;
    out.ac_sub_count = r.ac_count;
    std::memcpy(out.ac_subs, r.ac_subs, sizeof(out.ac_subs));
    std::memcpy(out.name, r.name, sizeof(out.name));
    std::memcpy(out.publisher, r.publisher, sizeof(out.publisher));
    std::memcpy(out.publisher_id, r.publisher_id, sizeof(out.publisher_id));
    std::memcpy(out.version, r.version, sizeof(out.version));
    std::memcpy(out.arch, r.arch, sizeof(out.arch));
    std::memcpy(out.family_name, r.family_name, sizeof(out.family_name));
    std::memcpy(out.full_name, r.full_name, sizeof(out.full_name));
    std::memcpy(out.display_name, r.display_name, sizeof(out.display_name));
    std::memcpy(out.publisher_display_name, r.publisher_display_name, sizeof(out.publisher_display_name));
    std::memcpy(out.install_dir, r.install_dir, sizeof(out.install_dir));
    std::memcpy(out.local_data_dir, r.local_data_dir, sizeof(out.local_data_dir));
    std::memcpy(out.app_id, r.app_id, sizeof(out.app_id));
    std::memcpy(out.executable, r.executable, sizeof(out.executable));
    std::memcpy(out.entry_point, r.entry_point, sizeof(out.entry_point));
    std::memcpy(out.sid_string, r.sid_string, sizeof(out.sid_string));
}

bool read_sid_subs(u64 sid_ptr, u8& auth, u8& count, u32* subs) {
    if (!sid_ptr || !AddressSpace::get().readable(sid_ptr, 8)) return false;
    const u8 rev = *gp<u8>(sid_ptr);
    count = *gp<u8>(sid_ptr + 1);
    auth = *gp<u8>(sid_ptr + 7);
    if (rev != 1 || count > 15 || !AddressSpace::get().readable(sid_ptr, 8 + 4u * count)) return false;
    if (count) std::memcpy(subs, gp<void>(sid_ptr + 8), 4u * count);
    return true;
}

bool path_under_ci(const std::string& path, const std::string& base) {
    if (base.empty() || path.size() < base.size()) return false;
    if (strncasecmp(path.c_str(), base.c_str(), base.size()) != 0) return false;
    return path.size() == base.size() || path[base.size()] == '/';
}

std::string normalize_host_path(std::string p) {
    while (p.size() > 1 && p.back() == '/') p.pop_back();
    return p;
}

PlmEntry* find_plm_by_pid_locked(PlmTable& t, u32 pid) {
    for (auto& e : t.entries)
        if (e.used && e.pid == pid) return &e;
    return nullptr;
}

void to_uwp_event(const PlmEntry& e, UwpPlmEvent& out) {
    out.pid = e.pid;
    out.pkg_slot = e.pkg_slot;
    out.state = static_cast<u32>(e.state);
    out.pending_mask = e.pending_mask;
    out.deadline_ms = e.suspend_deadline_ms;
    out.active_deferrals = e.active_deferrals;
    out.reserved = 0;
}

void add_unique_cap(AppxRecord& r, const AppxCapSid& cap) {
    for (u32 i = 0; i < r.extra_cap_count; ++i) {
        if (r.extra_caps[i].count == cap.count &&
            std::memcmp(r.extra_caps[i].subs, cap.subs, 4u * cap.count) == 0) {
            return;
        }
    }
    if (r.extra_cap_count < std::size(r.extra_caps)) {
        r.extra_caps[r.extra_cap_count++] = cap;
    }
    r.cap_flags |= cap_flag_for_sid(cap);
}

void ensure_bno_dir(const std::u16string& sid_str) {
    if (sid_str.empty()) return;
    ke::add_directory(u"\\Sessions\\1\\AppContainerNamedObjects\\" + sid_str);
    ke::add_directory(u"\\Sessions\\0\\AppContainerNamedObjects\\" + sid_str);
}

}  // namespace

// ---- SHA-256 identity derivation -----------------------------------------------------------

std::u16string appx_publisher_id(const std::u16string& publisher) {
    Sha256 sha;
    for (char16_t c : publisher) {
        u8 le[2] = {static_cast<u8>(c & 0xFF), static_cast<u8>((c >> 8) & 0xFF)};
        sha.update(le, 2);
    }
    const auto digest = sha.finish();
    // Windows encodes the first 64 bits (8 bytes) as 13 Crockford Base32 characters (65 bits, last bit 0).
    static constexpr char16_t kAlphabet[] = u"0123456789abcdefghjkmnpqrstvwxyz";
    std::u16string out;
    out.reserve(13);
    u32 acc = 0;
    int bits = 0;
    for (int i = 0; i < 8; ++i) {
        acc = (acc << 8) | digest[i];
        bits += 8;
        while (bits >= 5) {
            bits -= 5;
            out.push_back(kAlphabet[(acc >> bits) & 31]);
        }
    }
    if (bits > 0) out.push_back(kAlphabet[(acc << (5 - bits)) & 31]);
    return out;
}

std::vector<u32> appx_derive_appcontainer_sid(const std::u16string& moniker) {
    const std::u16string lower = locase_u16(moniker);
    Sha256 sha;
    for (char16_t c : lower) {
        u8 le[2] = {static_cast<u8>(c & 0xFF), static_cast<u8>((c >> 8) & 0xFF)};
        sha.update(le, 2);
    }
    const auto digest = sha.finish();
    // AppContainer SID: S-1-15-2-<7 uint32 LE words from SHA-256>
    std::vector<u32> real_subs(8);
    real_subs[0] = 2;
    for (int i = 0; i < 7; ++i) {
        const size_t off = static_cast<size_t>(i) * 4;
        real_subs[static_cast<size_t>(i) + 1] = u32(digest[off]) | (u32(digest[off + 1]) << 8) |
                                                (u32(digest[off + 2]) << 16) | (u32(digest[off + 3]) << 24);
    }
    return real_subs;
}

AppxCapSid appx_derive_capability_sid(const std::string& cap_name_raw) {
    AppxCapSid out{};
    const std::string cap = locase_ascii(cap_name_raw);
    std::snprintf(out.name, sizeof(out.name), "%s", cap.c_str());

    auto known = [&](u32 rid) {
        out.count = 2;
        out.subs[0] = 3;
        out.subs[1] = rid;
        return out;
    };
    if (cap == "internetclient") return known(1);
    if (cap == "internetclientserver") return known(2);
    if (cap == "privatenetworkclientserver") return known(3);
    if (cap == "pictureslibrary") return known(4);
    if (cap == "videoslibrary") return known(5);
    if (cap == "musiclibrary") return known(6);
    if (cap == "documentslibrary") return known(7);
    if (cap == "enterpriseauthentication") return known(8);
    if (cap == "sharedusercertificates") return known(9);
    if (cap == "removablestorage") return known(10);
    if (cap == "appointments") return known(11);
    if (cap == "contacts") return known(12);

    // Named capability SID: S-1-15-3-1024-<8 LE words of SHA-256(UTF-16LE lowercase capability)>
    const std::u16string wcap = widen(cap);
    Sha256 sha;
    for (char16_t c : wcap) {
        u8 le[2] = {static_cast<u8>(c & 0xFF), static_cast<u8>((c >> 8) & 0xFF)};
        sha.update(le, 2);
    }
    const auto digest = sha.finish();
    out.count = 10;
    out.subs[0] = 3;
    out.subs[1] = 1024;
    for (int i = 0; i < 8; ++i) {
        const size_t off = static_cast<size_t>(i) * 4;
        out.subs[i + 2] = u32(digest[off]) | (u32(digest[off + 1]) << 8) |
                          (u32(digest[off + 2]) << 16) | (u32(digest[off + 3]) << 24);
    }
    return out;
}

std::u16string appx_format_sid(u8 authority, const u32* subs, u8 count) {
    std::string s = "S-1-" + std::to_string(authority);
    for (u8 i = 0; i < count; ++i) s += "-" + std::to_string(subs[i]);
    return widen(s);
}

// ---- AppxManifest registration and lookup --------------------------------------------------

u32 appx_register_manifest(const std::string& host_manifest, const std::u16string& install_dir_dos_in,
                           std::string* error_out) {
    const std::string xml_text = load_xml_utf8(host_manifest);
    if (xml_text.empty()) {
        if (error_out) *error_out = "cannot read AppxManifest.xml: " + host_manifest;
        return 0;
    }
    XmlNode root;
    if (!parse_xml(xml_text, root) || strcasecmp(root.local_name().c_str(), "Package") != 0) {
        if (error_out) *error_out = "invalid AppxManifest.xml root element";
        return 0;
    }
    const XmlNode* ident = root.child("Identity");
    if (!ident) {
        if (error_out) *error_out = "missing <Identity> in AppxManifest.xml";
        return 0;
    }
    std::string name_utf8 = ident->attr("Name");
    std::string pub_utf8 = ident->attr("Publisher");
    std::string ver_utf8 = ident->attr("Version");
    std::string arch_utf8 = ident->attr("ProcessorArchitecture");
    std::string res_utf8 = ident->attr("ResourceId");
    if (name_utf8.empty() || pub_utf8.empty()) {
        if (error_out) *error_out = "<Identity> requires Name and Publisher";
        return 0;
    }
    if (ver_utf8.empty()) ver_utf8 = "1.0.0.0";
    if (arch_utf8.empty()) arch_utf8 = "neutral";

    const std::u16string name = widen(name_utf8);
    const std::u16string pub = widen(pub_utf8);
    const std::u16string pub_id = appx_publisher_id(pub);
    const std::u16string ver = widen(ver_utf8);
    const std::u16string arch = widen(arch_utf8);
    const std::u16string res = widen(res_utf8);
    const std::u16string family = name + u"_" + pub_id;
    const std::u16string full = name + u"_" + ver + u"_" + arch + u"_" + res + u"_" + pub_id;

    std::u16string install_dos = install_dir_dos_in;
    while (!install_dos.empty() && (install_dos.back() == u'\\' || install_dos.back() == u'/'))
        install_dos.pop_back();
    if (install_dos.empty()) {
        auto slash = host_manifest.rfind('/');
        if (slash != std::string::npos) install_dos = host_to_dos(host_manifest.substr(0, slash));
    }

    ResolvedPath rp_inst;
    std::string install_host;
    if (!install_dos.empty() && nt_success(resolve_nt_path(dos_to_nt(install_dos), rp_inst)))
        install_host = normalize_host_path(rp_inst.host);

    const std::u16string local_data_dos = u"C:\\Users\\user\\AppData\\Local\\Packages\\" + family;
    for (const char16_t* sub : {u"", u"\\AC", u"\\AC\\Temp", u"\\LocalCache", u"\\LocalState",
                                u"\\RoamingState", u"\\Settings", u"\\TempState"}) {
        make_folders(dos_to_nt(local_data_dos + sub));
    }
    ResolvedPath rp_data;
    std::string local_data_host;
    if (nt_success(resolve_nt_path(dos_to_nt(local_data_dos), rp_data)))
        local_data_host = normalize_host_path(rp_data.host);

    std::u16string display = name, pub_display = pub, desc, logo;
    if (const XmlNode* props = root.child("Properties")) {
        if (const XmlNode* n = props->child("DisplayName"); n && !n->text.empty()) display = widen(n->text);
        if (const XmlNode* n = props->child("PublisherDisplayName"); n && !n->text.empty()) pub_display = widen(n->text);
        if (const XmlNode* n = props->child("Description"); n && !n->text.empty()) desc = widen(n->text);
        if (const XmlNode* n = props->child("Logo"); n && !n->text.empty()) logo = widen(n->text);
    }

    std::u16string app_id = u"App", executable, entry_point;
    if (const XmlNode* apps = root.child("Applications")) {
        if (const XmlNode* app = apps->child("Application")) {
            if (std::string v = app->attr("Id"); !v.empty()) app_id = widen(v);
            if (std::string v = app->attr("Executable"); !v.empty()) executable = widen(v);
            if (std::string v = app->attr("EntryPoint"); !v.empty()) entry_point = widen(v);
            if (const XmlNode* ve = app->child("VisualElements")) {
                if (std::string v = ve->attr("DisplayName"); !v.empty() && v[0] != 'm') display = widen(v);
                if (std::string v = ve->attr("Description"); !v.empty() && v[0] != 'm') desc = widen(v);
                if (std::string v = ve->attr("Square150x150Logo"); !v.empty()) logo = widen(v);
            }
        }
    }

    std::vector<AppxCapSid> caps;
    if (const XmlNode* cnode = root.child("Capabilities")) {
        for (const auto& ch : cnode->children) {
            std::string lname = locase_ascii(ch.local_name());
            if (lname != "capability" && lname != "devicecapability") continue;
            std::string cname = ch.attr("Name");
            if (!cname.empty()) caps.push_back(appx_derive_capability_sid(cname));
        }
    }

    const std::vector<u32> ac_subs = appx_derive_appcontainer_sid(family);
    const std::u16string sid_str = appx_format_sid(15, ac_subs.data(), static_cast<u8>(ac_subs.size()));

    AppxState& st_app = appx_state();
    u32 chosen = 0;
    {
        ShmGuard lk(st_app.lock);
        for (u32 i = 1; i < 256; ++i) {
            if (st_app.records[i].used && fold(read_u16_fixed(st_app.records[i].family_name)) == fold(family)) {
                chosen = i;
                break;
            }
        }
        if (!chosen) {
            if (st_app.next_pkg_slot >= 256) {
                if (error_out) *error_out = "AppX package table full";
                return 0;
            }
            chosen = st_app.next_pkg_slot++;
        }
        AppxRecord& r = st_app.records[chosen];
        r = AppxRecord{};
        r.used = true;
        r.is_package = true;
        r.slot = chosen;
        r.ac_number = st_app.next_ac_number++;
        r.ac_count = static_cast<u32>(ac_subs.size());
        std::memcpy(r.ac_subs, ac_subs.data(), sizeof(u32) * ac_subs.size());
        for (const auto& cap : caps) add_unique_cap(r, cap);
        copy_u16(r.name, name);
        copy_u16(r.publisher, pub);
        copy_u16(r.publisher_id, pub_id);
        copy_u16(r.version, ver);
        copy_u16(r.arch, arch);
        copy_u16(r.resource_id, res);
        copy_u16(r.family_name, family);
        copy_u16(r.full_name, full);
        copy_u16(r.display_name, display);
        copy_u16(r.publisher_display_name, pub_display);
        copy_u16(r.description, desc);
        copy_u16(r.logo, logo);
        copy_u16(r.install_dir, install_dos);
        copy_u16(r.local_data_dir, local_data_dos);
        copy_u16(r.app_id, app_id);
        copy_u16(r.executable, executable);
        copy_u16(r.entry_point, entry_point);
        copy_u16(r.sid_string, sid_str);
        std::snprintf(r.install_host, sizeof(r.install_host), "%s", install_host.c_str());
        std::snprintf(r.local_data_host, sizeof(r.local_data_host), "%s", local_data_host.c_str());
    }
    ensure_bno_dir(sid_str);
    PN_INFO("[appx] registered %s (slot %u, %s, caps=0x%llx)", narrow(full).c_str(), chosen, narrow(sid_str).c_str(),
            static_cast<unsigned long long>(appx_state().records[chosen].cap_flags));
    return chosen;
}

u32 appx_find_or_create_lowbox(u64 package_sid_guest, u32 cap_count, u64 caps_guest) {
    u8 auth = 0, count = 0;
    u32 subs[15]{};
    if (!read_sid_subs(package_sid_guest, auth, count, subs)) return 0;

    std::vector<AppxCapSid> extra;
    if (cap_count && caps_guest && AddressSpace::get().readable(caps_guest, 16ull * cap_count)) {
        for (u32 i = 0; i < cap_count && i < 32; ++i) {
            const u64 cap_sid_ptr = *gp<u64>(caps_guest + 16ull * i);
            u8 cauth = 0, ccount = 0;
            u32 csubs[15]{};
            if (read_sid_subs(cap_sid_ptr, cauth, ccount, csubs) && cauth == 15 && ccount >= 1) {
                AppxCapSid c{};
                c.count = ccount;
                std::memcpy(c.subs, csubs, 4u * ccount);
                if (ccount == 2 && csubs[0] == 3) {
                    static constexpr const char* kKnownNames[] = {
                        "", "internetClient", "internetClientServer", "privateNetworkClientServer",
                        "picturesLibrary", "videosLibrary", "musicLibrary", "documentsLibrary",
                        "enterpriseAuthentication", "sharedUserCertificates", "removableStorage",
                        "appointments", "contacts"
                    };
                    if (csubs[1] < std::size(kKnownNames))
                        std::snprintf(c.name, sizeof(c.name), "%s", kKnownNames[csubs[1]]);
                }
                extra.push_back(c);
            }
        }
    }

    const std::u16string sid_str = appx_format_sid(auth, subs, count);
    AppxState& st_app = appx_state();
    u32 chosen = 0;
    {
        ShmGuard lk(st_app.lock);
        for (u32 i = 1; i < kMaxAppxRecords; ++i) {
            if (!st_app.records[i].used) continue;
            if (st_app.records[i].ac_count == count &&
                std::memcmp(st_app.records[i].ac_subs, subs, 4u * count) == 0) {
                chosen = i;
                for (const auto& cap : extra) add_unique_cap(st_app.records[i], cap);
                break;
            }
        }
        if (!chosen) {
            if (st_app.next_dyn_slot >= kMaxAppxRecords) return 0;
            chosen = st_app.next_dyn_slot++;
            AppxRecord& r = st_app.records[chosen];
            r = AppxRecord{};
            r.used = true;
            r.is_package = false;
            r.slot = chosen;
            r.ac_number = st_app.next_ac_number++;
            r.ac_count = count;
            std::memcpy(r.ac_subs, subs, 4u * count);
            for (const auto& cap : extra) add_unique_cap(r, cap);
            copy_u16(r.sid_string, sid_str);
            const std::u16string pkg_dir = u"C:\\Users\\user\\AppData\\Local\\Packages\\" + sid_str;
            copy_u16(r.local_data_dir, pkg_dir);
            make_folders(dos_to_nt(pkg_dir + u"\\AC\\Temp"));
            ResolvedPath rp_data;
            if (nt_success(resolve_nt_path(dos_to_nt(pkg_dir), rp_data))) {
                std::snprintf(r.local_data_host, sizeof(r.local_data_host), "%s",
                              normalize_host_path(rp_data.host).c_str());
            }
        }
    }
    ensure_bno_dir(sid_str);
    return chosen;
}

u32 appx_find_by_family(const std::u16string& family_name) {
    if (!win32k::session_has(win32k::SLOT_APPX) || family_name.empty()) return 0;
    AppxState& st_app = appx_state();
    ShmGuard lk(st_app.lock);
    const std::u16string target = fold(family_name);
    for (u32 i = 1; i < 256; ++i) {
        if (st_app.records[i].used && fold(read_u16_fixed(st_app.records[i].family_name)) == target)
            return i;
    }
    return 0;
}

u32 appx_find_by_full_name(const std::u16string& full_name) {
    if (!win32k::session_has(win32k::SLOT_APPX) || full_name.empty()) return 0;
    AppxState& st_app = appx_state();
    ShmGuard lk(st_app.lock);
    const std::u16string target = fold(full_name);
    for (u32 i = 1; i < 256; ++i) {
        if (st_app.records[i].used && fold(read_u16_fixed(st_app.records[i].full_name)) == target)
            return i;
    }
    return 0;
}

u32 appx_find_by_image(const std::u16string& nt_path) {
    if (!win32k::session_has(win32k::SLOT_APPX) || nt_path.empty()) return 0;
    std::u16string dos = nt_path.rfind(u"\\??\\", 0) == 0 ? nt_path.substr(4) : nt_path;
    const std::u16string up = fold(dos);
    AppxState& st_app = appx_state();
    ShmGuard lk(st_app.lock);
    for (u32 i = 1; i < 256; ++i) {
        if (!st_app.records[i].used) continue;
        std::u16string dir = fold(read_u16_fixed(st_app.records[i].install_dir));
        if (!dir.empty() && up.rfind(dir, 0) == 0) return i;
    }
    return 0;
}

u32 appx_package_slot_for_image(const std::u16string& nt_path) {
    return appx_find_by_image(nt_path);
}

bool appx_slot_sid(u32 ac_slot, std::vector<u32>& subs_out) {
    if (!ac_slot || ac_slot >= kMaxAppxRecords || !win32k::session_has(win32k::SLOT_APPX)) return false;
    AppxState& st_app = appx_state();
    ShmGuard lk(st_app.lock);
    const AppxRecord& r = st_app.records[ac_slot];
    if (!r.used || !r.ac_count) return false;
    subs_out.assign(r.ac_subs, r.ac_subs + r.ac_count);
    return true;
}

std::u16string appx_slot_sid_string(u32 ac_slot) {
    if (!ac_slot || ac_slot >= kMaxAppxRecords || !win32k::session_has(win32k::SLOT_APPX)) return {};
    AppxState& st_app = appx_state();
    ShmGuard lk(st_app.lock);
    if (!st_app.records[ac_slot].used) return {};
    return read_u16_fixed(st_app.records[ac_slot].sid_string);
}

std::vector<AppxCapSid> appx_slot_caps(u32 ac_slot) {
    std::vector<AppxCapSid> out;
    if (!ac_slot || ac_slot >= kMaxAppxRecords || !win32k::session_has(win32k::SLOT_APPX)) return out;
    AppxState& st_app = appx_state();
    ShmGuard lk(st_app.lock);
    const AppxRecord& r = st_app.records[ac_slot];
    if (!r.used) return out;
    out.assign(r.extra_caps, r.extra_caps + r.extra_cap_count);
    return out;
}

bool appx_package_meta(u32 ac_slot, AppxMeta& out) {
    if (!ac_slot || ac_slot >= kMaxAppxRecords || !win32k::session_has(win32k::SLOT_APPX)) return false;
    AppxState& st_app = appx_state();
    ShmGuard lk(st_app.lock);
    const AppxRecord& r = st_app.records[ac_slot];
    if (!r.used) return false;
    fill_meta(r, out);
    return true;
}

// ---- AppContainer filesystem sandbox enforcement -------------------------------------------

NTSTATUS appx_check_file_access(u32 ac_slot, const std::string& host_path_in, u32 desired_access,
                                u32 disposition, u32 options) {
    if (!ac_slot || ac_slot >= kMaxAppxRecords || !win32k::session_has(win32k::SLOT_APPX)) return st::SUCCESS;
    u64 caps = 0;
    std::string install_host, local_data_host;
    {
        AppxState& st_app = appx_state();
        ShmGuard lk(st_app.lock);
        const AppxRecord& r = st_app.records[ac_slot];
        if (!r.used) return st::SUCCESS;
        caps = r.cap_flags;
        install_host = r.install_host;
        local_data_host = r.local_data_host;
    }
    if (caps & (kCapRunFullTrust | kCapBroadFileSystemAccess)) return st::SUCCESS;

    const std::string host = normalize_host_path(host_path_in);
    const bool wants_w = (desired_access & (0x2u | 0x4u | 0x10000u /*DELETE*/ | 0x40000000u | 0x10000000u | 0x02000000u)) ||
                         disposition == 0 /*FILE_SUPERSEDE*/ || disposition == 2 /*FILE_CREATE*/ ||
                         disposition == 4 /*FILE_OVERWRITE*/ || disposition == 5 /*FILE_OVERWRITE_IF*/ ||
                         (options & FILE_DELETE_ON_CLOSE);

    if (!local_data_host.empty() && path_under_ci(host, local_data_host)) return st::SUCCESS;

    const std::string& c_root = volumes().front().host;
    if (path_under_ci(host, c_root + "/Users/user/Pictures") || path_under_ci(host, c_root + "/Users/Public/Pictures")) {
        if (caps & kCapPicturesLibrary) return st::SUCCESS;
    }
    if (path_under_ci(host, c_root + "/Users/user/Videos") || path_under_ci(host, c_root + "/Users/Public/Videos")) {
        if (caps & kCapVideosLibrary) return st::SUCCESS;
    }
    if (path_under_ci(host, c_root + "/Users/user/Music") || path_under_ci(host, c_root + "/Users/Public/Music")) {
        if (caps & kCapMusicLibrary) return st::SUCCESS;
    }
    if (path_under_ci(host, c_root + "/Users/user/Documents") || path_under_ci(host, c_root + "/Users/Public/Documents")) {
        if (caps & kCapDocumentsLibrary) return st::SUCCESS;
    }

    if (!wants_w) {
        if (!install_host.empty() && path_under_ci(host, install_host)) return st::SUCCESS;
        for (const char* ro : {"/Windows", "/Program Files/WindowsApps", "/ProgramData"}) {
            if (path_under_ci(host, c_root + ro)) return st::SUCCESS;
        }
        // Directory traversal on root / Users / AppData / Packages itself (not arbitrary user files).
        for (const char* trav : {"", "/Users", "/Users/user", "/Users/user/AppData",
                                 "/Users/user/AppData/Local", "/Users/user/AppData/Local/Packages",
                                 "/Program Files", "/Program Files (x86)"}) {
            if (strcasecmp(host.c_str(), (c_root + trav).c_str()) == 0) return st::SUCCESS;
        }
    } else if (path_under_ci(host, c_root + "/Windows/Temp") ||
               path_under_ci(host, c_root + "/Users/user/AppData/Local/Temp")) {
        // Allow temp directory writes only when strictly inside temp sandbox or shader caches.
        return st::SUCCESS;
    }

    if (const Volume* v = volume_of(host); v && v->letter != u'C') {
        if ((v->removable && (caps & kCapRemovableStorage)) || (v->optical && !wants_w)) return st::SUCCESS;
    }

    PN_INFO("[appx] AppContainer slot %u denied access 0x%x to %s", ac_slot, desired_access, host.c_str());
    return st::ACCESS_DENIED;
}

// ---- Process Lifetime Management (PLM) -----------------------------------------------------

void plm_register_process(u32 pid, i32 host_pid, u32 ac_slot) {
    if (!pid || !ac_slot) return;
    PlmTable& t = plm_table();
    {
        ShmGuard lk(t.lock);
        PlmEntry* e = find_plm_by_pid_locked(t, pid);
        if (!e) {
            for (auto& slot : t.entries) {
                if (!slot.used || !win32k::process_alive(slot.pid)) {
                    e = &slot;
                    break;
                }
            }
        }
        if (!e) return;
        *e = PlmEntry{};
        e->used = true;
        e->pid = pid;
        e->host_pid = host_pid;
        e->pkg_slot = ac_slot;
        e->state = PlmAppState::Running;
        e->last_transition_ms = win32k::now_ms();
    }
    t.ev.notify_all();
}

void plm_unregister_process(u32 pid) {
    if (!pid || !win32k::session_has(win32k::SLOT_PLM)) return;
    PlmTable& t = plm_table();
    {
        ShmGuard lk(t.lock);
        if (PlmEntry* e = find_plm_by_pid_locked(t, pid)) {
            e->state = PlmAppState::Terminated;
            e->pending_mask = kPlmEvTerminating;
            e->used = false;
        }
    }
    t.ev.notify_all();
}

void plm_set_window(u32 pid, u64 hwnd) {
    if (!pid || !win32k::session_has(win32k::SLOT_PLM)) return;
    PlmTable& t = plm_table();
    ShmGuard lk(t.lock);
    if (PlmEntry* e = find_plm_by_pid_locked(t, pid)) e->hwnd = hwnd;
}

void plm_window_visibility(u64 hwnd, bool visible, bool minimized) {
    if (!hwnd || !win32k::session_has(win32k::SLOT_PLM)) return;
    u32 to_resume = 0;
    u32 to_suspend = 0;
    {
        PlmTable& t = plm_table();
        ShmGuard lk(t.lock);
        for (auto& e : t.entries) {
            if (!e.used || e.hwnd != hwnd) continue;
            if (visible && !minimized &&
                (e.state == PlmAppState::Suspended || e.state == PlmAppState::Suspending)) {
                to_resume = e.pid;
            } else if ((!visible || minimized) && e.state == PlmAppState::Running) {
                to_suspend = e.pid;
            }
            break;
        }
    }
    if (to_resume) plm_resume_process(to_resume);
    else if (to_suspend) plm_suspend_process(to_suspend, 5000);
}

bool plm_suspend_process(u32 pid, u32 timeout_ms) {
    if (!pid) return false;
    PlmTable& t = plm_table();
    bool ok = false;
    {
        ShmGuard lk(t.lock);
        if (PlmEntry* e = find_plm_by_pid_locked(t, pid)) {
            if (e->state == PlmAppState::Running || e->state == PlmAppState::Launching ||
                e->state == PlmAppState::Resuming) {
                e->state = PlmAppState::Suspending;
                e->pending_mask |= kPlmEvEnteredBackground | kPlmEvSuspending;
                e->acknowledged = false;
                e->freeze_pending = false;
                e->active_deferrals = 0;
                e->last_transition_ms = win32k::now_ms();
                e->suspend_deadline_ms = e->last_transition_ms + (timeout_ms ? timeout_ms : 5000);
                ok = true;
            } else if (e->state == PlmAppState::Suspended || e->state == PlmAppState::Suspending) {
                ok = true;
            }
        }
    }
    if (ok) {
        PN_INFO("[plm] suspending pid %u (timeout %u ms)", pid, timeout_ms);
        t.ev.notify_all();
    }
    return ok;
}

bool plm_resume_process(u32 pid) {
    if (!pid) return false;
    PlmTable& t = plm_table();
    i32 wake_host = 0;
    bool ok = false;
    {
        ShmGuard lk(t.lock);
        if (PlmEntry* e = find_plm_by_pid_locked(t, pid)) {
            wake_host = e->host_pid;
            if (e->frozen && wake_host > 0) ::kill(wake_host, SIGCONT);
            e->frozen = false;
            e->freeze_pending = false;
            e->active_deferrals = 0;
            e->suspend_deadline_ms = 0;
            e->state = PlmAppState::Running;
            e->pending_mask &= ~(kPlmEvSuspending | kPlmEvEnteredBackground);
            e->pending_mask |= kPlmEvResuming | kPlmEvLeavingBackground;
            e->last_transition_ms = win32k::now_ms();
            ok = true;
        }
    }
    if (ok) {
        if (wake_host > 0) ::kill(wake_host, SIGCONT);
        PN_INFO("[plm] resumed pid %u", pid);
        t.ev.notify_all();
    }
    return ok;
}

void plm_tick_deadlines() {
    if (!win32k::session_has(win32k::SLOT_PLM)) return;
    PlmTable& t = plm_table();
    const u64 now = win32k::now_ms();
    bool notify = false;
    {
        ShmGuard lk(t.lock);
        for (auto& e : t.entries) {
            if (!e.used) continue;
            if (!win32k::process_alive(e.pid)) {
                e.used = false;
                e.state = PlmAppState::Terminated;
                continue;
            }
            if (e.state == PlmAppState::Suspending && e.suspend_deadline_ms && now >= e.suspend_deadline_ms) {
                PN_INFO("[plm] pid %u suspend deadline elapsed; freezing", e.pid);
                e.state = PlmAppState::Suspended;
                e.pending_mask &= ~(kPlmEvSuspending | kPlmEvEnteredBackground);
                e.active_deferrals = 0;
                e.freeze_pending = true;
                e.last_transition_ms = now;
                notify = true;
            }
            if (e.freeze_pending && !e.frozen && e.host_pid > 0 && e.host_pid != getpid()) {
                ::kill(e.host_pid, SIGSTOP);
                e.freeze_pending = false;
                e.frozen = true;
            }
        }
    }
    if (notify) t.ev.notify_all();
}

// ---- \Device\PntUwp IOCTL handler ----------------------------------------------------------

NTSTATUS uwp_ioctl(Call&, const std::shared_ptr<File>&, u32 code, u64 in, u32 in_len,
                   u64 out, u32 out_len, u64& info) {
    info = 0;
    auto& as = AddressSpace::get();

    switch (code) {
        case IOCTL_UWP_REGISTER_MANIFEST: {
            if (!in || in_len < sizeof(UwpRegisterManifestReq) || !as.readable(in, sizeof(UwpRegisterManifestReq)))
                return st::INVALID_PARAMETER;
            const auto* req = gp<UwpRegisterManifestReq>(in);
            const std::u16string dir_dos = read_u16_fixed(req->install_dir);
            const std::u16string mf_dos = read_u16_fixed(req->manifest_path);
            if (mf_dos.empty()) return st::INVALID_PARAMETER;
            ResolvedPath rp_mf;
            NTSTATUS s = resolve_nt_path(dos_to_nt(mf_dos), rp_mf);
            if (!nt_success(s) || !rp_mf.exists) return st::OBJECT_NAME_NOT_FOUND;
            std::string err;
            const u32 slot = appx_register_manifest(rp_mf.host, dir_dos, &err);
            if (!slot) {
                PN_INFO("[uwp] manifest register failed: %s", err.c_str());
                return st::INVALID_PARAMETER;
            }
            if (out && out_len >= sizeof(UwpPackageInfo)) {
                if (!as.writable(out, sizeof(UwpPackageInfo))) return st::ACCESS_VIOLATION;
                AppxState& st_app = appx_state();
                ShmGuard lk(st_app.lock);
                fill_uwp_info(st_app.records[slot], *gp<UwpPackageInfo>(out));
                info = sizeof(UwpPackageInfo);
            } else if (out && out_len >= sizeof(u32)) {
                if (!as.writable(out, sizeof(u32))) return st::ACCESS_VIOLATION;
                *gp<u32>(out) = slot;
                info = sizeof(u32);
            }
            return st::SUCCESS;
        }

        case IOCTL_UWP_QUERY_PACKAGE: {
            if (!out || out_len < sizeof(UwpPackageInfo)) return st::BUFFER_TOO_SMALL;
            if (!as.writable(out, sizeof(UwpPackageInfo))) return st::ACCESS_VIOLATION;
            u32 target_slot = 0;
            if (in && in_len >= sizeof(u32) && as.readable(in, sizeof(u32))) target_slot = *gp<u32>(in);
            if (!target_slot) target_slot = effective_token()->ac_slot;
            if (!target_slot) target_slot = appx_find_by_image(process().image_path);
            if (!target_slot || target_slot >= kMaxAppxRecords) return st::NOT_FOUND;
            AppxState& st_app = appx_state();
            ShmGuard lk(st_app.lock);
            if (!st_app.records[target_slot].used) return st::NOT_FOUND;
            fill_uwp_info(st_app.records[target_slot], *gp<UwpPackageInfo>(out));
            info = sizeof(UwpPackageInfo);
            return st::SUCCESS;
        }

        case IOCTL_UWP_LIST_PACKAGES: {
            AppxState& st_app = appx_state();
            ShmGuard lk(st_app.lock);
            u32 count = 0;
            for (u32 i = 1; i < 256; ++i)
                if (st_app.records[i].used) ++count;
            const u32 need = 4u + count * static_cast<u32>(sizeof(UwpPackageInfo));
            if (out && out_len >= 4) {
                if (!as.writable(out, out_len)) return st::ACCESS_VIOLATION;
                u32 max_fit = (out_len - 4) / static_cast<u32>(sizeof(UwpPackageInfo));
                u32 written = 0;
                for (u32 i = 1; i < 256 && written < max_fit; ++i) {
                    if (!st_app.records[i].used) continue;
                    fill_uwp_info(st_app.records[i], *gp<UwpPackageInfo>(out + 4 + u64(written) * sizeof(UwpPackageInfo)));
                    ++written;
                }
                *gp<u32>(out) = count;
                info = 4u + written * static_cast<u32>(sizeof(UwpPackageInfo));
                return out_len < need ? st::BUFFER_OVERFLOW : st::SUCCESS;
            }
            return st::BUFFER_TOO_SMALL;
        }

        case IOCTL_UWP_PLM_POLL: {
            if (!out || out_len < sizeof(UwpPlmEvent)) return st::BUFFER_TOO_SMALL;
            if (!as.writable(out, sizeof(UwpPlmEvent))) return st::ACCESS_VIOLATION;
            u32 timeout_ms = 5000;
            if (in && in_len >= sizeof(u32) && as.readable(in, sizeof(u32))) timeout_ms = *gp<u32>(in);
            const u32 my_pid = static_cast<u32>(process().pid);
            if (!win32k::session_has(win32k::SLOT_PLM) || !find_plm_by_pid_locked(plm_table(), my_pid)) {
                u32 slot = effective_token()->ac_slot;
                if (!slot) slot = appx_find_by_image(process().image_path);
                if (slot) plm_register_process(my_pid, getpid(), slot);
            }
            PlmTable& t = plm_table();
            const u64 stop_at = win32k::now_ms() + timeout_ms;
            for (;;) {
                u32 seen = t.ev.seq.load();
                {
                    ShmGuard lk(t.lock);
                    PlmEntry* e = find_plm_by_pid_locked(t, my_pid);
                    if (e && e->pending_mask != 0) {
                        to_uwp_event(*e, *gp<UwpPlmEvent>(out));
                        info = sizeof(UwpPlmEvent);
                        return st::SUCCESS;
                    }
                    if (!timeout_ms || win32k::now_ms() >= stop_at) {
                        if (e) to_uwp_event(*e, *gp<UwpPlmEvent>(out));
                        else {
                            std::memset(gp<void>(out), 0, sizeof(UwpPlmEvent));
                            gp<UwpPlmEvent>(out)->pid = my_pid;
                            gp<UwpPlmEvent>(out)->state = static_cast<u32>(PlmAppState::Running);
                        }
                        info = sizeof(UwpPlmEvent);
                        return st::TIMEOUT;
                    }
                }
                const u64 now = win32k::now_ms();
                if (now >= stop_at) continue;
                t.ev.wait(seen, std::min<u64>(stop_at - now, 500));
            }
        }

        case IOCTL_UWP_PLM_ACK: {
            if (!in || in_len < sizeof(UwpPlmAckReq) || !as.readable(in, sizeof(UwpPlmAckReq)))
                return st::INVALID_PARAMETER;
            const auto* req = gp<UwpPlmAckReq>(in);
            const u32 my_pid = static_cast<u32>(process().pid);
            PlmTable& t = plm_table();
            bool wake = false;
            {
                ShmGuard lk(t.lock);
                PlmEntry* e = find_plm_by_pid_locked(t, my_pid);
                if (!e) return st::NOT_FOUND;
                if (req->deferral_delta > 0) {
                    e->active_deferrals += static_cast<u32>(req->deferral_delta);
                } else if (req->deferral_delta < 0) {
                    u32 dec = static_cast<u32>(-req->deferral_delta);
                    e->active_deferrals = e->active_deferrals > dec ? e->active_deferrals - dec : 0;
                }
                e->pending_mask &= ~req->ev_mask;
                if (req->deferral_delta <= 0 && e->active_deferrals == 0 && e->state == PlmAppState::Suspending &&
                    !(e->pending_mask & kPlmEvSuspending)) {
                    e->state = PlmAppState::Suspended;
                    e->acknowledged = true;
                    e->freeze_pending = true;
                    e->last_transition_ms = win32k::now_ms();
                    wake = true;
                }
                if (out && out_len >= sizeof(UwpPlmEvent) && as.writable(out, sizeof(UwpPlmEvent))) {
                    to_uwp_event(*e, *gp<UwpPlmEvent>(out));
                    info = sizeof(UwpPlmEvent);
                }
            }
            if (wake) t.ev.notify_all();
            return st::SUCCESS;
        }

        case IOCTL_UWP_SET_CORE_WINDOW: {
            if (!in || in_len < sizeof(UwpSetCoreWindowReq) || !as.readable(in, sizeof(UwpSetCoreWindowReq)))
                return st::INVALID_PARAMETER;
            const auto* req = gp<UwpSetCoreWindowReq>(in);
            const u32 my_pid = static_cast<u32>(process().pid);
            if (u32 slot = effective_token()->ac_slot ? effective_token()->ac_slot
                                                      : appx_find_by_image(process().image_path)) {
                plm_register_process(my_pid, getpid(), slot);
            }
            plm_set_window(my_pid, req->hwnd);
            return st::SUCCESS;
        }

        case IOCTL_UWP_PLM_CONTROL: {
            if (!in || in_len < sizeof(UwpPlmControlReq) || !as.readable(in, sizeof(UwpPlmControlReq)))
                return st::INVALID_PARAMETER;
            const auto* req = gp<UwpPlmControlReq>(in);
            bool ok = false;
            if (req->op == 1) ok = plm_suspend_process(req->target_pid, req->timeout_ms ? req->timeout_ms : 5000);
            else if (req->op == 2) ok = plm_resume_process(req->target_pid);
            else if (req->op == 3) {
                PlmTable& t = plm_table();
                i32 hp = 0;
                {
                    ShmGuard lk(t.lock);
                    if (PlmEntry* e = find_plm_by_pid_locked(t, req->target_pid)) hp = e->host_pid;
                }
                if (hp > 0) {
                    ::kill(hp, SIGTERM);
                    plm_unregister_process(req->target_pid);
                    ok = true;
                }
            } else if (req->op == 4) {
                ok = true;
            }
            if (!ok) return st::NOT_FOUND;
            if (out && out_len >= sizeof(UwpPlmEvent) && as.writable(out, sizeof(UwpPlmEvent))) {
                PlmTable& t = plm_table();
                ShmGuard lk(t.lock);
                if (PlmEntry* e = find_plm_by_pid_locked(t, req->target_pid)) {
                    to_uwp_event(*e, *gp<UwpPlmEvent>(out));
                    info = sizeof(UwpPlmEvent);
                } else {
                    return st::NOT_FOUND;
                }
            }
            return st::SUCCESS;
        }

        default:
            return st::INVALID_DEVICE_REQUEST;
    }
}

}  // namespace pn
