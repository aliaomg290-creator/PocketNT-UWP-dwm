// Real DWM (Desktop Window Manager) compositor engine:
// - Session-shared DwmState (composition toggle, colorization, VBlank sync, live thumbnails)
// - Acrylic / Mica / Tabbed / Glass backdrop blur & grain shaders (NEON-accelerated)
// - Per-window DWM attributes (rounded corners, custom border/caption/text colors, cloaking)
// - Smooth cubic ease-out window open/close/minimize/restore animations
// - Live DwmRegisterThumbnail scaled & alpha-blended composition
#pragma once
#include <atomic>

#include "../nt.hpp"
#include "gdi.hpp"
#include "session.hpp"

namespace pn::win32k {

struct Window;

enum DwmAnimKind : u8 {
    kDwmAnimNone = 0,
    kDwmAnimOpen = 1,
    kDwmAnimClose = 2,
    kDwmAnimMinimize = 3,
    kDwmAnimRestore = 4,
};

struct DwmThumbnail {
    bool used = false;
    u64 id = 0;
    u64 dest_hwnd = 0;
    u64 src_hwnd = 0;
    Rect dest_rect{};
    Rect src_rect{};
    u32 flags = 0;
    u8 opacity = 255;
    bool visible = false;
    bool src_client_only = false;
};

constexpr size_t kMaxDwmThumbnails = 64;

struct DwmState {
    std::atomic<bool> enabled{true};
    std::atomic<u32> colorization_color{0xC40078D4u};  // AARRGGBB (Windows Accent Blue)
    std::atomic<u32> opaque_blend{0};
    std::atomic<u64> vblank_count{0};
    std::atomic<u64> last_vblank_ns{0};
    ShmEvent vblank_ev;
    ShmLock thumb_lock;
    u64 next_thumb_id = 0xD0000001ull;
    DwmThumbnail thumbnails[kMaxDwmThumbnails]{};
};

DwmState& dwm_state();
bool dwm_enabled();
void dwm_set_enabled(bool on);

// VBlank tracking for DwmFlush and DwmGetCompositionTimingInfo.
void dwm_frame_presented();
void dwm_wait_vblank(u32 timeout_ms = 20);

// Hardware GPU composition hook (routes through pntgpu Vulkan Op::Composite when active).
bool dwm_gpu_composite_enabled();
bool dwm_gpu_composite(u32 src_image, u32 dst_image, const Rect& src, const Rect& dst, u32 alpha, u32 blur_radius, u32 tint_argb);

// Separable box blur + alpha tint + optional Acrylic grain.
void dwm_blur_rect(u32* pixels, i32 stride, i32 frame_w, i32 frame_h, const Rect& area, i32 radius, u32 tint_argb, bool grain);

// Renders backdrop material behind `area` for `w` into `pixels`.
// `wallpaper` may be null (for isolated single-window views), in which case Mica falls back to frame blur.
void dwm_compose_backdrop(u32* pixels, i32 stride, i32 frame_w, i32 frame_h, const u32* wallpaper, Window* w, const Rect& area);

// Effective DWM visual properties respecting DwmSetWindowAttribute overrides.
i32 dwm_corner_radius(const Window* w);
bool dwm_border_color(const Window* w, u32& out_rgb);
u32 dwm_caption_color(const Window* w);
u32 dwm_text_color(const Window* w);

// Window transition animations.
void dwm_start_animation(Window* w, u8 kind, const Rect& from, u32 duration_ms = 160);
bool dwm_advance_animations(u64 now_ms, u64& out_next_tick_ms);
bool dwm_window_visual_rect(const Window* w, u64 now_ms, Rect& out_rect, u8& out_alpha);
void dwm_compose_animated_window(u32* out, i32 out_w, i32 out_h, const u32* wallpaper, Window* w, const Rect& dst_rect,
                                 u8 anim_alpha, const Rect& clip);

// Live thumbnail management (DwmRegisterThumbnail / Update / Unregister / QuerySize).
u32 dwm_register_thumbnail(u64 dest_hwnd, u64 src_hwnd, u64& out_handle);
u32 dwm_unregister_thumbnail(u64 handle);
u32 dwm_update_thumbnail(u64 handle, const Rect& dest_rect, const Rect& src_rect, u32 flags, u8 opacity, bool visible,
                         bool src_client_only);
u32 dwm_query_thumbnail_size(u64 handle, i32& out_cx, i32& out_cy);
void dwm_window_destroyed(u64 hwnd);
void dwm_compose_thumbnails(u32* out, i32 out_w, i32 out_h, const Window* dest_window, const Rect& clip);

}  // namespace pn::win32k
