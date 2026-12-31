// The desktop window manager's side of dwmapi.dll. Programs reach the window manager through a port,
// \Sessions\1\Windows\DwmApiPort; here the kernel answers and updates the DWM compositor state.
#include <algorithm>
#include <cstdio>
#include <cstdlib>
#include <cstring>

#include "../boot.hpp"
#include "../log.hpp"
#include "../syscall.hpp"
#include "dcomp.hpp"
#include "draw.hpp"
#include "dwm_compositor.hpp"
#include "internal.hpp"
#include "win32k.hpp"
#include "window.hpp"

namespace pn::win32k {

namespace {

constexpr u32 kS_OK = 0;
constexpr u32 kDisabled = 0x80263001u;  // DWM_E_COMPOSITIONDISABLED
constexpr u32 kInvalid = 0x80070057u;   // E_INVALIDARG
constexpr u32 kBufSmall = 0x8007007Au;  // HRESULT_FROM_WIN32(ERROR_INSUFFICIENT_BUFFER)

// DWM_BLURBEHIND flags
constexpr u32 kDwmBbEnable = 0x1;
constexpr u32 kDwmBbBlurRegion = 0x2;

// DWMWINDOWATTRIBUTE values handled by DwmGetWindowAttribute / DwmSetWindowAttribute
enum DwmAttr : u32 {
    DWMWA_NCRENDERING_ENABLED = 1,
    DWMWA_NCRENDERING_POLICY = 2,
    DWMWA_TRANSITIONS_FORCEDISABLED = 3,
    DWMWA_ALLOW_NCPAINT = 4,
    DWMWA_CAPTION_BUTTON_BOUNDS = 5,
    DWMWA_EXTENDED_FRAME_BOUNDS = 9,
    DWMWA_CLOAK = 13,
    DWMWA_CLOAKED = 14,
    DWMWA_USE_IMMERSIVE_DARK_MODE_OLD = 19,
    DWMWA_USE_IMMERSIVE_DARK_MODE = 20,
    DWMWA_WINDOW_CORNER_PREFERENCE = 33,
    DWMWA_BORDER_COLOR = 34,
    DWMWA_CAPTION_COLOR = 35,
    DWMWA_TEXT_COLOR = 36,
    DWMWA_VISIBLE_FRAME_BORDER_THICKNESS = 37,
    DWMWA_SYSTEMBACKDROP_TYPE = 38,
};

u32 read_attr_u32(u64 ptr, u32 cb) {
    u32 v = 0;
    if (cb >= 4) std::memcpy(&v, gp<const void>(ptr), 4);
    else if (cb > 0) std::memcpy(&v, gp<const void>(ptr), cb);
    return v;
}

u32 handle_set_attribute(Window* w, u32 attr, u64 val_ptr, u32 cb) {
    if (!w || cb == 0) return kInvalid;
    const u32 v = read_attr_u32(val_ptr, cb);
    switch (attr) {
    case DWMWA_NCRENDERING_POLICY:
        w->nc_policy = v;
        damage(w);
        return kS_OK;
    case DWMWA_TRANSITIONS_FORCEDISABLED:
        w->transitions_disabled = v != 0;
        return kS_OK;
    case DWMWA_ALLOW_NCPAINT:
        return kS_OK;
    case DWMWA_CLOAK:
        w->cloaked = v ? 1u : 0u;
        damage(shadow_bounds(w->rect()));
        return kS_OK;
    case DWMWA_USE_IMMERSIVE_DARK_MODE_OLD:
    case DWMWA_USE_IMMERSIVE_DARK_MODE:
        w->dark = v != 0;
        if (really_visible(w) && (w->style() & WS_CAPTION) == WS_CAPTION) draw_frame(w);
        redraw_title(w);
        damage(w);
        return kS_OK;
    case DWMWA_WINDOW_CORNER_PREFERENCE:
        if (v > 3) return kInvalid;
        w->corner_preference = v;
        damage(w);
        return kS_OK;
    case DWMWA_BORDER_COLOR:
        w->border_color = v;
        damage(w);
        return kS_OK;
    case DWMWA_CAPTION_COLOR:
        w->caption_color = v;
        if (really_visible(w) && (w->style() & WS_CAPTION) == WS_CAPTION) draw_frame(w);
        damage(w);
        return kS_OK;
    case DWMWA_TEXT_COLOR:
        w->text_color = v;
        if (really_visible(w) && (w->style() & WS_CAPTION) == WS_CAPTION) draw_frame(w);
        damage(w);
        return kS_OK;
    case DWMWA_SYSTEMBACKDROP_TYPE:
        if (v > 4) return kInvalid;
        w->backdrop_type = v;
        damage(w);
        return kS_OK;
    default:
        return kInvalid;
    }
}

u32 handle_get_attribute(Window* w, u32 attr, u64 out_ptr, u32 cb) {
    if (!w || !out_ptr) return kInvalid;
    auto write_u32 = [&](u32 v) -> u32 {
        if (cb < 4) return kBufSmall;
        std::memcpy(gp<void>(out_ptr), &v, 4);
        return kS_OK;
    };
    switch (attr) {
    case DWMWA_NCRENDERING_ENABLED:
        return write_u32(dwm_enabled() && w->nc_policy != 1 ? 1u : 0u);
    case DWMWA_NCRENDERING_POLICY:
        return write_u32(w->nc_policy);
    case DWMWA_TRANSITIONS_FORCEDISABLED:
        return write_u32(w->transitions_disabled ? 1u : 0u);
    case DWMWA_CAPTION_BUTTON_BOUNDS: {
        if (cb < sizeof(Rect)) return kBufSmall;
        Rect close_b = button_rect(w, 20), min_b = button_rect(w, 8), max_b = button_rect(w, 9);
        Rect total = unite(close_b, unite(min_b, max_b));
        std::memcpy(gp<void>(out_ptr), &total, sizeof(Rect));
        return kS_OK;
    }
    case DWMWA_EXTENDED_FRAME_BOUNDS: {
        if (cb < sizeof(Rect)) return kBufSmall;
        Rect bounds = w->rect();
        if (Rect cl = w->client(); !cl.empty() && (w->style() & WS_THICKFRAME)) {
            const i32 inset = std::max(0, frame_width(w) - 1);
            bounds.left += std::clamp(cl.left - bounds.left - 1, 0, inset);
            bounds.right -= std::clamp(bounds.right - cl.right - 1, 0, inset);
            bounds.bottom -= std::clamp(bounds.bottom - cl.bottom - 1, 0, inset);
        }
        std::memcpy(gp<void>(out_ptr), &bounds, sizeof(Rect));
        return kS_OK;
    }
    case DWMWA_CLOAKED:
        return write_u32(w->cloaked);
    case DWMWA_USE_IMMERSIVE_DARK_MODE_OLD:
    case DWMWA_USE_IMMERSIVE_DARK_MODE:
        return write_u32(w->dark ? 1u : 0u);
    case DWMWA_WINDOW_CORNER_PREFERENCE:
        return write_u32(w->corner_preference);
    case DWMWA_BORDER_COLOR:
        return write_u32(w->border_color);
    case DWMWA_CAPTION_COLOR:
        return write_u32(w->caption_color);
    case DWMWA_TEXT_COLOR:
        return write_u32(w->text_color);
    case DWMWA_VISIBLE_FRAME_BORDER_THICKNESS:
        return write_u32(1u);
    case DWMWA_SYSTEMBACKDROP_TYPE:
        return write_u32(w->backdrop_type);
    default:
        return kInvalid;
    }
}

void fill_timing_info(u64 dst_ptr) {
    // DWM_TIMING_INFO layout on 64-bit Windows: cbSize (296 bytes), then rate/period/counts.
    struct DwmTimingInfo {
        u32 cbSize;
        u32 rateRefreshNum, rateRefreshDenom;
        u64 qpcRefreshPeriod;
        u32 rateComposeNum, rateComposeDenom;
        u64 qpcVBlank;
        u64 cRefresh;
        u32 cDXRefresh;
        u64 qpcCompose;
        u64 cFrame;
        u32 cDXPresent;
        u64 cRefreshFrame;
        u64 cFrameSubmitted;
        u32 cDXPresentSubmitted;
        u64 cFrameConfirmed;
        u32 cDXPresentConfirmed;
        u64 cRefreshConfirmed;
        u32 cDXRefreshConfirmed;
        u64 cFramesLate;
        u32 cFramesOutstanding;
        u64 cFrameDisplayed;
        u64 qpcFrameDisplayed;
        u64 cRefreshFrameDisplayed;
        u64 cFrameComplete;
        u64 qpcFrameComplete;
        u64 cFramePending;
        u64 qpcFramePending;
        u64 cFramesDisplayed;
        u64 cFramesComplete;
        u64 cFramesPending;
        u64 cFramesAvailable;
        u64 cFramesDropped;
        u64 cFramesMissed;
        u64 cRefreshNextDisplayed;
        u64 cRefreshNextPresented;
        u64 cRefreshesDisplayed;
        u64 cRefreshesPresented;
        u64 cRefreshStarted;
        u64 cPixelsReceived;
        u64 cPixelsDrawn;
        u64 cBuffersEmpty;
    };
    const u64 freq = performance_frequency();
    const u64 now_qpc = performance_counter();
    const u64 period = std::max<u64>(1, freq / 60);
    const u64 vblanks = std::max<u64>(1, dwm_state().vblank_count.load(std::memory_order_acquire));
    DwmTimingInfo ti{};
    ti.cbSize = sizeof(DwmTimingInfo);
    ti.rateRefreshNum = 60;
    ti.rateRefreshDenom = 1;
    ti.qpcRefreshPeriod = period;
    ti.rateComposeNum = 60;
    ti.rateComposeDenom = 1;
    ti.qpcVBlank = (now_qpc / period) * period;
    ti.cRefresh = vblanks;
    ti.cDXRefresh = static_cast<u32>(vblanks);
    ti.qpcCompose = now_qpc;
    ti.cFrame = vblanks;
    ti.cDXPresent = static_cast<u32>(vblanks);
    ti.cRefreshFrame = vblanks;
    ti.cFrameSubmitted = vblanks;
    ti.cDXPresentSubmitted = static_cast<u32>(vblanks);
    ti.cFrameConfirmed = vblanks;
    ti.cDXPresentConfirmed = static_cast<u32>(vblanks);
    ti.cRefreshConfirmed = vblanks;
    ti.cFrameDisplayed = vblanks;
    ti.qpcFrameDisplayed = ti.qpcVBlank;
    ti.cRefreshFrameDisplayed = vblanks;
    ti.cFrameComplete = vblanks;
    ti.qpcFrameComplete = ti.qpcVBlank;
    ti.cFramesDisplayed = vblanks;
    ti.cFramesComplete = vblanks;
    ti.cRefreshNextDisplayed = vblanks + 1;
    ti.cRefreshNextPresented = vblanks + 1;
    ti.cRefreshesDisplayed = vblanks;
    ti.cRefreshesPresented = vblanks;
    ti.cRefreshStarted = 1;
    std::memcpy(gp<void>(dst_ptr), &ti, sizeof(DwmTimingInfo));
}

}  // namespace

u32 dwm_request(u64 data, u32 len) {
    if (len < 4) return kInvalid;
    user_lock_for(0);
    struct Unlock { ~Unlock() { user_unlock(); } } unlock;
    const u32 what = *gp<u32>(data);
    switch (what) {
    case 0x40000000: {  // DwmEnableComposition {func, action}
        if (len < 8) return kInvalid;
        dwm_set_enabled(*gp<u32>(data + 4) != 0);
        return kS_OK;
    }
    case 0x40000001:
    case 0x40000019: {  // DwmIsCompositionEnabled {func, out pfEnabled}
        if (len >= 8) *gp<u32>(data + 4) = dwm_enabled() ? 1u : 0u;
        return kS_OK;
    }
    case 0x40000002: {  // DwmGetColorizationColor {func, out pcrColorization, out pfOpaqueBlend}
        DwmState& st = dwm_state();
        if (len >= 8) *gp<u32>(data + 4) = st.colorization_color.load(std::memory_order_acquire);
        if (len >= 12) *gp<u32>(data + 8) = st.opaque_blend.load(std::memory_order_acquire);
        return kS_OK;
    }
    case 0x40000005: {  // DwmEnableBlurBehindWindow {func, hwnd:64, dwFlags, fEnable, hRgnBlur}
        if (len < 0x14) return kInvalid;
        Window* w = window(*gp<u64>(data + 4));
        if (!w) return kInvalid;
        const u32 flags = *gp<u32>(data + 0x0C);
        const bool enable = *gp<u32>(data + 0x10) != 0;
        w->blur_flags = flags;
        if (flags & kDwmBbEnable) w->blur_behind = enable;
        w->blur_rgn.clear();
        if ((flags & kDwmBbBlurRegion) && len >= 0x1C) {
            const u64 hrgn = *gp<u64>(data + 0x14);
            if (auto rg = get_region(hrgn)) {
                for (const Rect& r : rg->rects) w->blur_rgn.push_back(r);
            }
        }
        damage(w);
        return kS_OK;
    }
    case 0x40000008: {  // DwmGetWindowAttribute {func, hwnd:64, attr:32, cb:32, out[cb]}
        if (len < 0x14) return kInvalid;
        Window* w = window(*gp<u64>(data + 4));
        if (!w) return kInvalid;
        const u32 attr = *gp<u32>(data + 0x0C);
        const u32 cb = *gp<u32>(data + 0x10);
        if (len < 0x14 + cb) return kInvalid;
        return handle_get_attribute(w, attr, data + 0x14, cb);
    }
    case 0x40000009: {  // DwmSetWindowAttribute {func, hwnd:64, attr:32, cb:32, in[cb]}
        if (len < 0x14) return kInvalid;
        Window* w = window(*gp<u64>(data + 4));
        if (!w) return kInvalid;
        const u32 attr = *gp<u32>(data + 0x0C);
        const u32 cb = *gp<u32>(data + 0x10);
        if (len < 0x14 + cb) return kInvalid;
        return handle_set_attribute(w, attr, data + 0x14, cb);
    }
    case 0x4000000C: {  // DwmRegisterThumbnail {func, dst_hwnd:64, src_hwnd:64, out_handle:64}
        if (len < 0x1C) return kInvalid;
        u64 handle = 0;
        const u32 hr = dwm_register_thumbnail(*gp<u64>(data + 4), *gp<u64>(data + 0x0C), handle);
        if (hr == kS_OK) *gp<u64>(data + 0x14) = handle;
        return hr;
    }
    case 0x4000000D: {  // DwmUnregisterThumbnail {func, handle:64}
        if (len < 0x0C) return kInvalid;
        return dwm_unregister_thumbnail(*gp<u64>(data + 4));
    }
    case 0x4000000E: {  // DwmUpdateThumbnailProperties {func, handle:64, DWM_THUMBNAIL_PROPERTIES}
        if (len < 0x0C + 48) return kInvalid;
        const u64 handle = *gp<u64>(data + 4);
        const u64 tp = data + 0x0C;
        const u32 flags = *gp<u32>(tp + 0);
        const Rect dst = *gp<Rect>(tp + 4);
        const Rect src = *gp<Rect>(tp + 20);
        const u8 opacity = *gp<u8>(tp + 36);
        const bool visible = *gp<u32>(tp + 40) != 0;
        const bool client_only = *gp<u32>(tp + 44) != 0;
        return dwm_update_thumbnail(handle, dst, src, flags, opacity, visible, client_only);
    }
    case 0x4000000F: {  // DwmQueryThumbnailSourceSize {func, handle:64, out cx:32, out cy:32}
        if (len < 0x14) return kInvalid;
        i32 cx = 0, cy = 0;
        const u32 hr = dwm_query_thumbnail_size(*gp<u64>(data + 4), cx, cy);
        if (hr == kS_OK) {
            *gp<i32>(data + 0x0C) = cx;
            *gp<i32>(data + 0x10) = cy;
        }
        return hr;
    }
    case 0x40000014: {  // DwmFlush
        if (!dwm_enabled()) return kDisabled;
        const u32 depth = user_unlock_all();
        dwm_wait_vblank(20);
        user_relock(depth);
        return kS_OK;
    }
    case 0x40000017: {  // DwmGetCompositionTimingInfo {func, hwnd:64, DWM_TIMING_INFO(296)}
        if (!dwm_enabled()) return kDisabled;
        if (len >= 0x0C + 296) {
            fill_timing_info(data + 0x0C);
            return kS_OK;
        }
        if (len >= 4 + 296) {
            fill_timing_info(data + 4);
            return kS_OK;
        }
        return kInvalid;
    }
    case 0x4000001A: {  // DwmExtendFrameIntoClientArea {func, hwnd:64, MARGINS {left, right, top, bottom}}
        Window* w = len >= 0x1C ? window(*gp<u64>(data + 4)) : nullptr;
        if (!w) return kInvalid;
        const i32* m = gp<i32>(data + 0x0C);
        w->glass_margins = Rect{m[0], m[2], m[1], m[3]};
        w->glass = m[0] || m[1] || m[2] || m[3];
        damage(w);
        return kS_OK;
    }
    case 0x40000018: {  // DwmDefWindowProc {func, hwnd:64, message, x, y, wParam:64, lParam:64, -2, result, answered}
        Window* w = len >= 0x34 ? window(*gp<u64>(data + 4)) : nullptr;
        if (!w) return kInvalid;
        const i32 x = *gp<i32>(data + 0x10), y = *gp<i32>(data + 0x14);
        for (u32 hit : {20u, 9u, 8u}) {
            const Rect b = button_rect(w, hit);
            if (x < b.left || x >= b.right || y < b.top || y >= b.bottom) continue;
            *gp<u32>(data + 0x2C) = hit;
            *gp<u32>(data + 0x30) = 1;
        }
        return kS_OK;
    }
    case 0x4000001B:  // DwmDefWindowProc: mouse left caption area
        return kS_OK;
    }
    if (g_verbose >= 1) {
        char text[9 * 20 + 1] = {};
        for (u32 i = 0; i + 4 <= std::min(len, 80u); i += 4)
            std::snprintf(text + i / 4 * 9, 10, "%08x ", *gp<u32>(data + i));
        PN_INFO("[dwm] unhandled request 0x%x, %u bytes: %s", what, len, text);
    }
    return kDisabled;
}

bool watched_pixel_changed() {
    static const auto at = [] {
        struct { int x = -1, y = -1; } p;
        if (const char* e = std::getenv("POCKETNT_WATCH")) std::sscanf(e, "%d,%d", &p.x, &p.y);
        return p;
    }();
    if (at.x < 0) return false;
    static u32 last = 0;
    static u64 of = 0;
    for (Window* w = desktop()->first_child(); w; w = w->next()) {
        const Rect& r = w->rect();
        if (!w->visible() || !w->surf || at.x < r.left || at.x >= r.right || at.y < r.top || at.y >= r.bottom) continue;
        const i32 x = at.x - r.left, y = at.y - r.top;
        if (x >= w->surf_w || y >= w->surf_h) return false;
        const u32 now = w->surf[size_t(y) * w->surf_w + x];
        const bool changed = now != last || of != w->hwnd;
        if (changed) logf("[watch] window %llx: %08x to %08x", static_cast<unsigned long long>(w->hwnd), last, now);
        last = now;
        of = w->hwnd;
        return changed;
    }
    return false;
}

}  // namespace pn::win32k
