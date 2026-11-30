# CoverPhoto Mask

Shows a photo you pick as a full-screen overlay that stays on top of
everything — while taps pass straight through it, so you can keep using
the phone underneath.

Package: `com.crazyboss.coverphotomask` — version 2.8 (versionCode 11).
100% offline. No internet. No account.

## What it does

- Pick a photo, tap **SHOW COVER** — it covers the whole screen.
  The overlay is non-touchable and non-focusable: taps go to the app
  underneath, not to the cover.
- **Opacity 10–100%** — from almost see-through to fully opaque.
- Controls live in a **foreground-service notification** (tap it to
  remove the cover).
- Ways to turn the cover OFF: notification tap, **shake ×3**,
  **power button ×3** (screen on/off), auto-off timer, or HIDE in the app.
  Shake-OFF and power-OFF are toggles, ON by default.
- **Auto-off timer** up to 720 minutes, with presets.
- **Swipe trigger (fully customisable, v2.7+):** an invisible zone you
  swipe to toggle the cover. Set its width/height (10–400dp since v2.8),
  position (corners, side edges, bottom centre, plus X/Y offsets),
  direction (up/down/left/right), minimum distance and max time.
  Works system-wide, in any app. "Show zone outline" draws a red box
  while you adjust it. Shake ×3 also turns the cover ON.
- Master switch to enable/disable the whole app.

## Permissions

Draw over other apps, foreground service, notifications, vibrate.
The accessibility service only displays the photo overlay — it does
not read screen content or typing.

## Build

`build.sh` — aapt2 + javac + d8 + zipalign + apksigner, no Gradle.
Signing needs `COVERPHOTO_STORE_PASSWORD` / `COVERPHOTO_KEY_PASSWORD` /
`COVERPHOTO_KEY_ALIAS` in the environment (or a local `KEYSTORE_NOTE.txt`
beside `build.sh`). Keystores and passwords are never committed.
Launcher icons are `app/src/main/res/mipmap-*/icon.png` (binary PNGs —
add them locally before building if your checkout does not have them).
APK: `CoverPhotoMask-v2.8.apk` (versioned filename, never overwritten).
Note: v2.3 changed the signing key — uninstall v2.2 or older first
(saved photo/settings are lost); v2.3+ installs in place over each other.
