#!/usr/bin/env bash
# Builds the PocketNT Android app with Gradle and NDK native libraries.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"

# Build kernel and native drivers/tools via cmake + ndk
"$ROOT/scripts/build_kernel.sh"
if command -v zig >/dev/null; then
  "$ROOT/scripts/build_shell.sh"
  "$ROOT/scripts/build_driver.sh"
else
  echo "[apk] zig is not installed: shell and graphics drivers left out unless built" >&2
fi

# Prepare jniLibs and assets in app/src/main/
JNILIBS="$ROOT/app/src/main/jniLibs/arm64-v8a"
ASSETS="$ROOT/app/src/main/assets"
mkdir -p "$JNILIBS" "$ASSETS"

# Copy kernel binaries as .so for Android package loading
cp "$ROOT/build/android/pocketnt" "$JNILIBS/libpocketnt.so"
cp "$ROOT/build/android/pntgpu" "$JNILIBS/libpntgpu.so"
cp "$ROOT/build/android/pntsound" "$JNILIBS/libpntsound.so"
cp "$ROOT/build/android/pntsetup" "$JNILIBS/libpntsetup.so"
[[ -f "$ROOT/build/android/pntvk" ]] && cp "$ROOT/build/android/pntvk" "$JNILIBS/libpntvk.so"
[[ -f "$ROOT/build/android/pntgl" ]] && cp "$ROOT/build/android/pntgl" "$JNILIBS/libpntgl.so"
[[ -f "$ROOT/build/android/libpntjni.so" ]] && cp "$ROOT/build/android/libpntjni.so" "$JNILIBS/libpntjni.so"

# Strip debug symbols if llvm-strip is available
NDK="${ANDROID_NDK_HOME:-$(ls -d "$SDK"/ndk/* 2>/dev/null | sort -V | tail -1)}"
STRIP="$(ls "$NDK"/toolchains/llvm/prebuilt/*/bin/llvm-strip 2>/dev/null | head -1 || true)"
[[ -n "$STRIP" ]] && "$STRIP" --strip-debug "$JNILIBS"/*.so

# Copy guest DLLs and shell to assets
for f in pntshell.exe pnt{d3d,audio,sxs,ui,gl,vk,winrt}{,64,32}.dll; do
  [[ -f "$ROOT/build/guest/$f" ]] && cp "$ROOT/build/guest/$f" "$ASSETS/"
done

# Run Gradle build
cd "$ROOT"
if [[ -n "${POCKETNT_RELEASE:-}" ]]; then
  ./gradlew assembleRelease
  APK_SRC="$ROOT/app/build/outputs/apk/release/app-release-unsigned.apk"
else
  ./gradlew assembleDebug
  APK_SRC="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
fi

OUT="$ROOT/build-apk"
mkdir -p "$OUT"
if [[ -f "$APK_SRC" ]]; then
  cp "$APK_SRC" "$OUT/PocketNT.apk"
else
  FOUND_APK="$(find "$ROOT/app/build/outputs/apk" -name '*.apk' | head -1)"
  [[ -n "$FOUND_APK" ]] && cp "$FOUND_APK" "$OUT/PocketNT.apk"
fi

echo "[apk] $OUT/PocketNT.apk"
