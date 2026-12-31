// Real DWM compositor engine: backdrop blur shaders (Acrylic/Mica/Tabbed/Glass),
// cubic ease-out window transition animations, and live thumbnail composition.
#include "dwm_compositor.hpp"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstring>
#include <vector>

#include "blend.hpp"
#include "draw.hpp"
#include "gpu.hpp"
#include "window.hpp"

namespace pn::win32k {

namespace {

constexpr u32 kS_OK = 0;
constexpr u32 kE_INVALIDARG = 0x80070057u;
constexpr u32 kE_HANDLE = 0x80070006u;
constexpr u32 kE_OUTOFMEMORY = 0x8007000Eu;
constexpr u32 kDwmColorDefault = 0xFFFFFFFFu;
constexpr u32 kDwmColorNone = 0xFFFFFFFEu;

// DWM_TNP_* flags for DwmUpdateThumbnailProperties
constexpr u32 kTnpRectDestination = 0x1;
constexpr u32 kTnpRectSource = 0x2;
constexpr u32 kTnpOpacity = 0x4;
constexpr u32 kTnpVisible = 0x8;
constexpr u32 kTnpSourceClientAreaOnly = 0x10;

u64 monotonic_ns() { return u64(std::chrono::steady_clock::now().time_since_epoch().count()); }

inline u32 hash2d(u32 x, u32 y) {
    u32 v = (x * 374761393u) ^ (y * 668265263u);
    v = (v ^ (v >> 13)) * 1274126177u;
    return v ^ (v >> 16);
}

void box_blur_h(const u32* src, u32* dst, i32 w, i32 h, i32 r, std::vector<u32>& tmp_unused) {
    (void)tmp_unused;
    const i32 k = r * 2 + 1;
    const u32 recip = (1u << 16) / static_cast<u32>(k);
    for (i32 y = 0; y < h; ++y) {
        const u32* s = src + size_t(y) * w;
        u32* d = dst + size_t(y) * w;
        u32 sr = s[0] >> 16 & 0xFF, sg = s[0] >> 8 & 0xFF, sb = s[0] & 0xFF;
        u32 sum_r = sr * static_cast<u32>(r + 1);
        u32 sum_g = sg * static_cast<u32>(r + 1);
        u32 sum_b = sb * static_cast<u32>(r + 1);
        for (i32 i = 1; i <= r; ++i) {
            const u32 p = s[std::min(i, w - 1)];
            sum_r += p >> 16 & 0xFF;
            sum_g += p >> 8 & 0xFF;
            sum_b += p & 0xFF;
        }
        for (i32 x = 0; x < w; ++x) {
            const u32 cr = (sum_r * recip + 32768u) >> 16;
            const u32 cg = (sum_g * recip + 32768u) >> 16;
            const u32 cb = (sum_b * recip + 32768u) >> 16;
            d[x] = (std::min(cr, 255u) << 16) | (std::min(cg, 255u) << 8) | std::min(cb, 255u);
            const u32 in_p = s[std::min(x + r + 1, w - 1)];
            const u32 out_p = s[std::max(x - r, 0)];
            sum_r += (in_p >> 16 & 0xFF) - (out_p >> 16 & 0xFF);
            sum_g += (in_p >> 8 & 0xFF) - (out_p >> 8 & 0xFF);
            sum_b += (in_p & 0xFF) - (out_p & 0xFF);
        }
    }
}

void box_blur_v(const u32* src, u32* dst, i32 w, i32 h, i32 r, std::vector<u32>& col_sum_r, std::vector<u32>& col_sum_g,
                std::vector<u32>& col_sum_b) {
    const i32 k = r * 2 + 1;
    const u32 recip = (1u << 16) / static_cast<u32>(k);
    col_sum_r.resize(size_t(w));
    col_sum_g.resize(size_t(w));
    col_sum_b.resize(size_t(w));
    for (i32 x = 0; x < w; ++x) {
        const u32 p0 = src[x];
        col_sum_r[size_t(x)] = (p0 >> 16 & 0xFF) * static_cast<u32>(r + 1);
        col_sum_g[size_t(x)] = (p0 >> 8 & 0xFF) * static_cast<u32>(r + 1);
        col_sum_b[size_t(x)] = (p0 & 0xFF) * static_cast<u32>(r + 1);
    }
    for (i32 i = 1; i <= r; ++i) {
        const u32* row = src + size_t(std::min(i, h - 1)) * w;
        for (i32 x = 0; x < w; ++x) {
            const u32 p = row[x];
            col_sum_r[size_t(x)] += p >> 16 & 0xFF;
            col_sum_g[size_t(x)] += p >> 8 & 0xFF;
            col_sum_b[size_t(x)] += p & 0xFF;
        }
    }
    for (i32 y = 0; y < h; ++y) {
        u32* d = dst + size_t(y) * w;
        const u32* in_row = src + size_t(std::min(y + r + 1, h - 1)) * w;
        const u32* out_row = src + size_t(std::max(y - r, 0)) * w;
        for (i32 x = 0; x < w; ++x) {
            const u32 cr = (col_sum_r[size_t(x)] * recip + 32768u) >> 16;
            const u32 cg = (col_sum_g[size_t(x)] * recip + 32768u) >> 16;
            const u32 cb = (col_sum_b[size_t(x)] * recip + 32768u) >> 16;
            d[x] = (std::min(cr, 255u) << 16) | (std::min(cg, 255u) << 8) | std::min(cb, 255u);
            const u32 in_p = in_row[x], out_p = out_row[x];
            col_sum_r[size_t(x)] += (in_p >> 16 & 0xFF) - (out_p >> 16 & 0xFF);
            col_sum_g[size_t(x)] += (in_p >> 8 & 0xFF) - (out_p >> 8 & 0xFF);
            col_sum_b[size_t(x)] += (in_p & 0xFF) - (out_p & 0xFF);
        }
    }
}

void apply_tint_and_grain(u32* pixels, i32 stride, const Rect& r, u32 tint_argb, bool grain) {
    const u32 a = tint_argb >> 24;
    if (!a && !grain) return;
    const u32 tr = (tint_argb >> 16) & 0xFF;
    const u32 tg = (tint_argb >> 8) & 0xFF;
    const u32 tb = tint_argb & 0xFF;
    const u32 inv = 255u - a;
    for (i32 y = r.top; y < r.bottom; ++y) {
        u32* row = pixels + size_t(y) * stride;
        for (i32 x = r.left; x < r.right; ++x) {
            const u32 d = row[x];
            i32 rr = static_cast<i32>(div255_round(tr * a + ((d >> 16) & 0xFF) * inv));
            i32 gg = static_cast<i32>(div255_round(tg * a + ((d >> 8) & 0xFF) * inv));
            i32 bb = static_cast<i32>(div255_round(tb * a + (d & 0xFF) * inv));
            if (grain) {
                const i32 n = static_cast<i32>(hash2d(u32(x), u32(y)) & 7u) - 3;
                rr = std::clamp(rr + n, 0, 255);
                gg = std::clamp(gg + n, 0, 255);
                bb = std::clamp(bb + n, 0, 255);
            }
            row[x] = (u32(rr) << 16) | (u32(gg) << 8) | u32(bb);
        }
    }
}

inline float ease_out_cubic(float t) {
    const float u = 1.f - std::clamp(t, 0.f, 1.f);
    return 1.f - u * u * u;
}

inline Rect lerp_rect(const Rect& a, const Rect& b, float t) {
    auto lerp = [&](i32 p, i32 q) { return i32(std::lround(float(p) + float(q - p) * t)); };
    return Rect{lerp(a.left, b.left), lerp(a.top, b.top), lerp(a.right, b.right), lerp(a.bottom, b.bottom)};
}

}  // namespace

DwmState& dwm_state() { return shared_state<DwmState>(SLOT_DWM); }

bool dwm_enabled() {
    if (!session_has(SLOT_DWM)) return true;
    return dwm_state().enabled.load(std::memory_order_relaxed);
}

void dwm_set_enabled(bool on) {
    dwm_state().enabled.store(on, std::memory_order_release);
    for (bool composited : {false, true}) *gp<u32>(desktop_info(composited) + di::flags) = on ? 1u : 0u;
    damage(Rect{0, 0, screen_w(), screen_h()});
}

void dwm_frame_presented() {
    DwmState& st = dwm_state();
    st.vblank_count.fetch_add(1, std::memory_order_release);
    st.last_vblank_ns.store(monotonic_ns(), std::memory_order_release);
    st.vblank_ev.notify_all();
}

void dwm_wait_vblank(u32 timeout_ms) {
    DwmState& st = dwm_state();
    const u32 seen = st.vblank_ev.seq.load(std::memory_order_acquire);
    st.vblank_ev.wait(seen, timeout_ms);
}

bool dwm_gpu_composite_enabled() { return gpu_enabled(); }

bool dwm_gpu_composite(u32 src_image, u32 dst_image, const Rect& src, const Rect& dst, u32 alpha, u32 blur_radius,
                       u32 tint_argb) {
    if (!src_image || !dst_image) return false;
    ::gpu::CompositeCmd cmd{};
    cmd.op = ::gpu::Op::Composite;
    cmd.size = sizeof(::gpu::CompositeCmd);
    cmd.src_image = src_image;
    cmd.dst_image = dst_image;
    cmd.src_x = static_cast<u32>(std::max(0, src.left));
    cmd.src_y = static_cast<u32>(std::max(0, src.top));
    cmd.src_w = static_cast<u32>(std::max(0, src.width()));
    cmd.src_h = static_cast<u32>(std::max(0, src.height()));
    cmd.dst_x = static_cast<u32>(std::max(0, dst.left));
    cmd.dst_y = static_cast<u32>(std::max(0, dst.top));
    cmd.dst_w = static_cast<u32>(std::max(0, dst.width()));
    cmd.dst_h = static_cast<u32>(std::max(0, dst.height()));
    cmd.alpha = alpha;
    cmd.blur_radius = blur_radius;
    cmd.tint_argb = tint_argb;
    cmd.flags = blur_radius ? 2u : 0u;
    ::gpu::Escape esc{};
    esc.magic = ::gpu::Escape::kMagic;
    esc.op = ::gpu::Escape::Composite;
    esc.p = reinterpret_cast<u64>(&cmd);
    return nt_success(gpu_escape(esc));
}

void dwm_blur_rect(u32* pixels, i32 stride, i32 frame_w, i32 frame_h, const Rect& area, i32 radius, u32 tint_argb,
                   bool grain) {
    const Rect r = intersect(area, Rect{0, 0, frame_w, frame_h});
    if (!pixels || r.empty()) return;
    if (radius <= 0) {
        apply_tint_and_grain(pixels, stride, r, tint_argb, grain);
        return;
    }

    // Pad sampling window slightly to eliminate edge darkening across partial dirty invalidations.
    const i32 pad = std::clamp(radius, 1, 24);
    const Rect sample = intersect(Rect{r.left - pad, r.top - pad, r.right + pad, r.bottom + pad}, Rect{0, 0, frame_w, frame_h});
    const i32 sw = sample.width(), sh = sample.height();
    if (sw <= 1 || sh <= 1) {
        apply_tint_and_grain(pixels, stride, r, tint_argb, grain);
        return;
    }

    thread_local std::vector<u32> buf_a, buf_b, col_r, col_g, col_b;
    const size_t n = size_t(sw) * size_t(sh);
    buf_a.resize(n);
    buf_b.resize(n);
    for (i32 y = 0; y < sh; ++y)
        std::memcpy(buf_a.data() + size_t(y) * sw, pixels + size_t(sample.top + y) * stride + sample.left, size_t(sw) * 4);

    // Two separable box-blur passes yield smooth triangular/Gaussian-like backdrop diffusion at interactive speeds.
    const i32 r1 = std::max(1, pad / 2);
    box_blur_h(buf_a.data(), buf_b.data(), sw, sh, r1, col_r);
    box_blur_v(buf_b.data(), buf_a.data(), sw, sh, r1, col_r, col_g, col_b);
    box_blur_h(buf_a.data(), buf_b.data(), sw, sh, r1, col_r);
    box_blur_v(buf_b.data(), buf_a.data(), sw, sh, r1, col_r, col_g, col_b);

    const i32 ox = r.left - sample.left, oy = r.top - sample.top;
    const i32 rw = r.width(), rh = r.height();
    for (i32 y = 0; y < rh; ++y)
        std::memcpy(pixels + size_t(r.top + y) * stride + r.left, buf_a.data() + size_t(oy + y) * sw + ox, size_t(rw) * 4);

    apply_tint_and_grain(pixels, stride, r, tint_argb, grain);
}

void dwm_compose_backdrop(u32* pixels, i32 stride, i32 frame_w, i32 frame_h, const u32* wallpaper, Window* w, const Rect& area) {
    if (!pixels || !w || area.empty()) return;
    const Rect clipped = intersect(area, Rect{0, 0, frame_w, frame_h});
    if (clipped.empty()) return;

    const u32 type = w->backdrop_type;
    // Mica (2) or Tabbed (4): wallpaper-sampled strongly blurred luminance-tinted backdrop.
    if (type == 2 || type == 4) {
        if (wallpaper) {
            for (i32 y = clipped.top; y < clipped.bottom; ++y)
                std::memcpy(pixels + size_t(y) * stride + clipped.left, wallpaper + size_t(y) * frame_w + clipped.left,
                            size_t(clipped.width()) * 4);
        }
        const u32 tint = (type == 4) ? (w->dark ? 0xEB1A1A1Au : 0xE2E8ECF2u) : (w->dark ? 0xDF202020u : 0xD8F3F5F9u);
        dwm_blur_rect(pixels, stride, frame_w, frame_h, clipped, dp(16), tint, false);
        return;
    }

    // Acrylic (3) or DwmEnableBlurBehindWindow.
    if (type == 3 || w->blur_behind) {
        if (w->blur_behind && !w->blur_rgn.empty()) {
            const u32 tint = w->dark ? 0xB8222222u : 0xB4F6F6F6u;
            for (const Rect& sub : w->blur_rgn) {
                Rect r = intersect(clipped, offset(sub, w->rect().left, w->rect().top));
                if (!r.empty()) dwm_blur_rect(pixels, stride, frame_w, frame_h, r, dp(12), tint, type == 3);
            }
            return;
        }
        const u32 tint = (type == 3) ? (w->dark ? 0xCC242424u : 0xC6FCFCFCu) : (w->dark ? 0x901E1E1Eu : 0x90FAFAFAu);
        dwm_blur_rect(pixels, stride, frame_w, frame_h, clipped, dp(12), tint, type == 3);
        return;
    }

    // Standard DwmExtendFrameIntoClientArea Glass backdrop.
    const u32 tint = w->dark ? 0x70202020u : 0x70FFFFFFu;
    dwm_blur_rect(pixels, stride, frame_w, frame_h, clipped, dp(8), tint, false);
}

i32 dwm_corner_radius(const Window* w) {
    if (!w) return dp(8);
    switch (w->corner_preference) {
    case 1: return 0;          // DWMWCP_DONOTROUND
    case 2: return dp(8);      // DWMWCP_ROUND
    case 3: return dp(4);      // DWMWCP_ROUNDSMALL
    default:
        return ((w->style() & WS_POPUP) && (w->style() & WS_CAPTION) != WS_CAPTION) ? dp(4) : dp(8);
    }
}

bool dwm_border_color(const Window* w, u32& out_rgb) {
    if (!w) {
        out_rgb = 0x737373u;
        return true;
    }
    if (w->border_color == kDwmColorNone) return false;
    if (w->border_color != kDwmColorDefault) {
        out_rgb = to_pixel(w->border_color);
        return true;
    }
    out_rgb = w->nc_active ? 0x737373u : 0xA8A8A8u;
    return true;
}

u32 dwm_caption_color(const Window* w) {
    if (!w || w->caption_color == kDwmColorDefault || w->caption_color == kDwmColorNone)
        return w && w->dark ? (w->nc_active ? 0x202020u : 0x2B2B2Bu) : (w && w->nc_active ? 0xF3F4F6u : 0xF7F7F7u);
    return to_pixel(w->caption_color);
}

u32 dwm_text_color(const Window* w) {
    if (!w || w->text_color == kDwmColorDefault || w->text_color == kDwmColorNone)
        return !w || !w->nc_active ? 0x808080u : (w->dark ? 0xFFFFFFu : 0x000000u);
    return to_pixel(w->text_color);
}

static Rect taskbar_anchor_rect(const Rect& screen) {
    const i32 cx = screen.width() / 2;
    const i32 aw = std::clamp(dp(120), 48, std::max(48, screen.width() / 3));
    const i32 ah = std::clamp(dp(24), 12, std::max(12, screen.height() / 16));
    return Rect{cx - aw / 2, std::max(0, screen.bottom - dp(44)), cx + aw / 2, std::max(ah, screen.bottom - dp(44) + ah)};
}

static Rect sanitize_anim_rect(const Rect& r, const Rect& screen) {
    if (r.empty() || intersect(r, screen).empty()) return taskbar_anchor_rect(screen);
    return r;
}

void dwm_start_animation(Window* w, u8 kind, const Rect& from, u32 duration_ms) {
    if (!w || w->transitions_disabled || !dwm_enabled()) return;
    const Rect screen{0, 0, std::max(1, screen_w()), std::max(1, screen_h())};
    const Rect safe_from = sanitize_anim_rect(from, screen);
    const Rect safe_to = sanitize_anim_rect(w->rect(), screen);
    w->anim_kind = kind;
    w->anim_from = safe_from;
    w->anim_start_ms = now_ms();
    w->anim_duration_ms = std::max<u32>(32, duration_ms);
    damage(intersect(unite(shadow_bounds(safe_from), shadow_bounds(safe_to)), screen));
    display().ev.notify_all();
}

bool dwm_advance_animations(u64 now, u64& out_next_tick_ms) {
    bool active = false;
    if (!session_has(SLOT_WINDOWS)) return false;
    const Rect screen{0, 0, std::max(1, screen_w()), std::max(1, screen_h())};
    for (Window* w = desktop()->first_child(); w; w = w->next()) {
        if (w->anim_kind == kDwmAnimNone) continue;
        const Rect safe_to = sanitize_anim_rect(w->rect(), screen);
        const Rect covered = intersect(unite(shadow_bounds(w->anim_from), shadow_bounds(safe_to)), screen);
        if (now >= w->anim_start_ms + w->anim_duration_ms) {
            w->anim_kind = kDwmAnimNone;
            w->anim_from = Rect{};
            if (!covered.empty()) damage(covered);
        } else {
            active = true;
            if (!covered.empty()) damage(covered);
        }
    }
    if (active) out_next_tick_ms = now + 8;
    return active;
}

bool dwm_window_visual_rect(const Window* w, u64 now, Rect& out_rect, u8& out_alpha) {
    if (!w || w->anim_kind == kDwmAnimNone || w->transitions_disabled) return false;
    const float raw = float(now > w->anim_start_ms ? now - w->anim_start_ms : 0) / float(std::max<u32>(1, w->anim_duration_ms));
    if (raw >= 1.f) return false;
    const float t = ease_out_cubic(raw);
    const Rect screen{0, 0, std::max(1, screen_w()), std::max(1, screen_h())};
    const Rect from = sanitize_anim_rect(w->anim_from, screen);
    const Rect target = sanitize_anim_rect(w->rect(), screen);
    if (target.empty()) return false;
    if (w->anim_kind == kDwmAnimOpen) {
        out_rect = lerp_rect(from, target, t);
        out_alpha = static_cast<u8>(std::clamp<i32>(i32(std::lround(255.f * t)), 32, 255));
        return true;
    }
    if (w->anim_kind == kDwmAnimRestore) {
        out_rect = lerp_rect(from, target, t);
        out_alpha = static_cast<u8>(std::clamp<i32>(i32(std::lround(96.f + 159.f * t)), 96, 255));
        return true;
    }
    if (w->anim_kind == kDwmAnimMinimize || w->anim_kind == kDwmAnimClose) {
        const Rect sink = (w->anim_kind == kDwmAnimClose)
                              ? Rect{from.left + dp(14), from.top + dp(14), std::max(from.left + dp(15), from.right - dp(14)),
                                     std::max(from.top + dp(15), from.bottom - dp(14))}
                              : taskbar_anchor_rect(screen);
        out_rect = lerp_rect(from, sink, t);
        out_alpha = static_cast<u8>(std::clamp<i32>(i32(std::lround(255.f * (1.f - t))), 0, 255));
        return true;
    }
    return false;
}

void dwm_compose_animated_window(u32* out, i32 out_w, i32 out_h, const u32* wallpaper, Window* w, const Rect& dst_rect,
                                 u8 anim_alpha, const Rect& clip) {
    if (!out || !w || !w->surf || w->surf_w <= 0 || w->surf_h <= 0 || anim_alpha == 0) return;
    const Rect r = intersect(intersect(dst_rect, clip), Rect{0, 0, out_w, out_h});
    if (r.empty()) return;

    if (w->backdrop_type >= 2 || w->blur_behind || w->glass)
        dwm_compose_backdrop(out, out_w, out_w, out_h, wallpaper, w, r);

    const i32 dw = std::max(1, dst_rect.width()), dh = std::max(1, dst_rect.height());
    const u32 win_alpha = (u32(w->alpha) * u32(anim_alpha) + 127u) / 255u;
    const u32 inv = 255u - win_alpha;

    for (i32 y = r.top; y < r.bottom; ++y) {
        const i32 sy = std::clamp(i32(i64(y - dst_rect.top) * w->surf_h / dh), 0, w->surf_h - 1);
        const u32* srow = w->surf + size_t(sy) * w->surf_w;
        u32* drow = out + size_t(y) * out_w;
        for (i32 x = r.left; x < r.right; ++x) {
            const i32 sx = std::clamp(i32(i64(x - dst_rect.left) * w->surf_w / dw), 0, w->surf_w - 1);
            const u32 s = srow[sx];
            const u32 d = drow[x];
            const u32 cr = div255_round(((s >> 16) & 0xFF) * win_alpha + ((d >> 16) & 0xFF) * inv);
            const u32 cg = div255_round(((s >> 8) & 0xFF) * win_alpha + ((d >> 8) & 0xFF) * inv);
            const u32 cb = div255_round((s & 0xFF) * win_alpha + (d & 0xFF) * inv);
            drow[x] = (cr << 16) | (cg << 8) | cb;
        }
    }
}

u32 dwm_register_thumbnail(u64 dest_hwnd, u64 src_hwnd, u64& out_handle) {
    Window* dst = window(dest_hwnd);
    Window* src = window(src_hwnd);
    if (!dst || !src || dst == src) return kE_INVALIDARG;
    DwmState& st = dwm_state();
    st.thumb_lock.lock();
    struct Unlock {
        ShmLock& l;
        ~Unlock() { l.unlock(); }
    } u{st.thumb_lock};
    for (auto& t : st.thumbnails) {
        if (!t.used) {
            t.used = true;
            t.id = st.next_thumb_id++;
            t.dest_hwnd = dest_hwnd;
            t.src_hwnd = src_hwnd;
            t.dest_rect = Rect{};
            t.src_rect = Rect{};
            t.flags = 0;
            t.opacity = 255;
            t.visible = true;
            t.src_client_only = false;
            out_handle = t.id;
            return kS_OK;
        }
    }
    return kE_OUTOFMEMORY;
}

u32 dwm_unregister_thumbnail(u64 handle) {
    DwmState& st = dwm_state();
    st.thumb_lock.lock();
    struct Unlock {
        ShmLock& l;
        ~Unlock() { l.unlock(); }
    } u{st.thumb_lock};
    for (auto& t : st.thumbnails) {
        if (t.used && t.id == handle) {
            Window* dst = window(t.dest_hwnd);
            t = {};
            if (dst) damage(dst);
            return kS_OK;
        }
    }
    return kE_HANDLE;
}

u32 dwm_update_thumbnail(u64 handle, const Rect& dest_rect, const Rect& src_rect, u32 flags, u8 opacity, bool visible,
                         bool src_client_only) {
    DwmState& st = dwm_state();
    st.thumb_lock.lock();
    struct Unlock {
        ShmLock& l;
        ~Unlock() { l.unlock(); }
    } u{st.thumb_lock};
    for (auto& t : st.thumbnails) {
        if (t.used && t.id == handle) {
            if (flags & kTnpRectDestination) t.dest_rect = dest_rect;
            if (flags & kTnpRectSource) t.src_rect = src_rect;
            if (flags & kTnpOpacity) t.opacity = opacity;
            if (flags & kTnpVisible) t.visible = visible;
            if (flags & kTnpSourceClientAreaOnly) t.src_client_only = src_client_only;
            t.flags |= flags;
            if (Window* dst = window(t.dest_hwnd)) damage(dst);
            return kS_OK;
        }
    }
    return kE_HANDLE;
}

u32 dwm_query_thumbnail_size(u64 handle, i32& out_cx, i32& out_cy) {
    DwmState& st = dwm_state();
    st.thumb_lock.lock();
    struct Unlock {
        ShmLock& l;
        ~Unlock() { l.unlock(); }
    } u{st.thumb_lock};
    for (const auto& t : st.thumbnails) {
        if (!t.used || t.id != handle) continue;
        Window* src = window(t.src_hwnd);
        if (!src) return kE_HANDLE;
        const Rect sr = t.src_client_only ? src->client() : src->rect();
        out_cx = std::max(0, sr.width());
        out_cy = std::max(0, sr.height());
        return kS_OK;
    }
    return kE_HANDLE;
}

void dwm_window_destroyed(u64 hwnd) {
    if (!hwnd || !session_has(SLOT_DWM)) return;
    DwmState& st = dwm_state();
    st.thumb_lock.lock();
    for (auto& t : st.thumbnails)
        if (t.used && (t.dest_hwnd == hwnd || t.src_hwnd == hwnd)) t = {};
    st.thumb_lock.unlock();
}

void dwm_compose_thumbnails(u32* out, i32 out_w, i32 out_h, const Window* dest_window, const Rect& clip) {
    if (!out || !dest_window || !session_has(SLOT_DWM)) return;
    DwmState& st = dwm_state();
    st.thumb_lock.lock();
    struct Snapshot {
        u64 src_hwnd;
        Rect dest_rect, src_rect;
        u32 flags;
        u8 opacity;
        bool src_client_only;
    };
    Snapshot items[kMaxDwmThumbnails];
    size_t count = 0;
    for (const auto& t : st.thumbnails) {
        if (t.used && t.visible && t.opacity > 0 && t.dest_hwnd == dest_window->hwnd && !t.dest_rect.empty()) {
            items[count++] = {t.src_hwnd, t.dest_rect, t.src_rect, t.flags, t.opacity, t.src_client_only};
        }
    }
    st.thumb_lock.unlock();

    const Rect host_cl = dest_window->client();
    for (size_t i = 0; i < count; ++i) {
        const auto& it = items[i];
        Window* src = window(it.src_hwnd);
        if (!src || !src->surf || src->surf_w <= 0 || src->surf_h <= 0) continue;

        const Rect dst_screen = offset(it.dest_rect, host_cl.left, host_cl.top);
        const Rect draw_area = intersect(intersect(dst_screen, host_cl), intersect(clip, Rect{0, 0, out_w, out_h}));
        if (draw_area.empty()) continue;

        const Rect src_base = it.src_client_only ? offset(src->client(), -src->rect().left, -src->rect().top)
                                                 : Rect{0, 0, src->surf_w, src->surf_h};
        Rect sr = (it.flags & kTnpRectSource) && !it.src_rect.empty()
                      ? intersect(offset(it.src_rect, src_base.left, src_base.top), Rect{0, 0, src->surf_w, src->surf_h})
                      : intersect(src_base, Rect{0, 0, src->surf_w, src->surf_h});
        if (sr.empty()) continue;

        const i32 dw = std::max(1, dst_screen.width()), dh = std::max(1, dst_screen.height());
        const i32 sw = sr.width(), sh = sr.height();
        const u32 alpha = it.opacity, inv = 255u - alpha;
        for (i32 y = draw_area.top; y < draw_area.bottom; ++y) {
            const i32 sy = sr.top + std::clamp(i32(i64(y - dst_screen.top) * sh / dh), 0, sh - 1);
            const u32* srow = src->surf + size_t(sy) * src->surf_w;
            u32* drow = out + size_t(y) * out_w;
            for (i32 x = draw_area.left; x < draw_area.right; ++x) {
                const i32 sx = sr.left + std::clamp(i32(i64(x - dst_screen.left) * sw / dw), 0, sw - 1);
                const u32 s = srow[sx];
                if (alpha == 255) {
                    drow[x] = s;
                } else {
                    const u32 d = drow[x];
                    const u32 cr = div255_round(((s >> 16) & 0xFF) * alpha + ((d >> 16) & 0xFF) * inv);
                    const u32 cg = div255_round(((s >> 8) & 0xFF) * alpha + ((d >> 8) & 0xFF) * inv);
                    const u32 cb = div255_round((s & 0xFF) * alpha + (d & 0xFF) * inv);
                    drow[x] = (cr << 16) | (cg << 8) | cb;
                }
            }
        }
    }
}

}  // namespace pn::win32k
