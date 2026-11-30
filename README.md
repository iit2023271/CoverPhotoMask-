# CoverPhoto Mask 🖼️

![Version](https://img.shields.io/badge/version-2.8-blue)
![Platform](https://img.shields.io/badge/platform-Android-green)
![Min SDK](https://img.shields.io/badge/min%20SDK-26-orange)
![Offline](https://img.shields.io/badge/internet-none-critical)
![License](https://img.shields.io/badge/license-MIT-lightgrey)

> Put any photo over your whole screen — and keep using the phone underneath it. The cover is non-touchable and non-focusable, so every tap passes straight through to the apps below, at any opacity, even 100%. No account, no internet, no ads.

Sometimes you want a chosen photo to be what the screen *shows* while other apps — or your own automation — keep working underneath. A normal overlay blocks the touches; a wallpaper only sits behind the home screen. CoverPhoto Mask was built for the gap in between: **a full-screen photo mask that looks solid but lets every tap through.**

## ✨ Features

### 🖼️ A photo that covers everything — but blocks nothing
- Pick any photo and tap **SHOW COVER** — it fills the whole screen, on top of every app
- The overlay window is `FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE`: taps, scrolls and gestures land on the app underneath, never on the cover
- **Opacity 10–100%** — from almost see-through to completely solid, set with a slider in the app
- With the optional accessibility service enabled, touch pass-through works at **any** opacity, including 100% (Android normally blocks pass-through above 80% for plain app overlays — see [Permissions](#-permissions--why-each-one))
- Without it, a regular app overlay is used as a fallback

### 🎛️ Controls that live in a notification
- While the cover is on, its controls live in a **foreground-service notification** — tap it to remove the cover, no need to open the app
- A **master switch** in the app enables or disables the whole thing (cover, swipe trigger and shake listener all go away when off)

### 🚪 Five ways to turn the cover OFF
| Method | How |
|---|---|
| **Notification tap** | Tap the cover's foreground-service notification |
| **Shake ×3** | Three hard shakes in ~2.5 s (toggleable, ON by default) |
| **Power button ×3** | Screen off/on three times (toggleable, ON by default) |
| **Auto-off timer** | Up to **720 minutes** (12 hours), with presets |
| **HIDE COVER** | The button in the app |

**Shake ×3 also turns the cover ON** — the same gesture toggles it, with a 3-second cooldown after a shake-OFF so the same shakes can't immediately turn it back on.

### 👆 Invisible swipe trigger (fully customisable)
An invisible zone anywhere on the screen that toggles the cover when you swipe through it — works system-wide, in any app:
- **Size** — width and height, **10–400dp** (v2.8)
- **Position** — corner / side-edge / bottom-centre presets, plus custom X/Y offsets
- **Direction** — up / down / left / right
- **Minimum distance** — 20–200dp
- **Max time** — 1–10 seconds
- **"Show zone outline"** toggle draws a red box around the zone while you adjust it, then hides it again
- A "Last corner touch" status line in the app shows whether your swipes are being seen

Bottom presets sit ~30dp off the bottom edge on purpose, so Android's Home gesture doesn't swallow the swipe (fixed in v2.6).

### 🔒 Privacy
- **100% offline.** The app has no `INTERNET` permission, no accounts, no analytics, no ads
- The accessibility service **only displays the photo overlay** — it is configured with `canRetrieveWindowContent="false"` and `canPerformGestures="false"`, and does not read your screen content or your typing
- Your photo and settings never leave the device

## 📸 Screenshots

> Walkthrough frames recreated in the app's v2.8 style (not photographs of a real phone screen). Real device captures will replace them when available.

| | |
|---|---|
| <img src="assets/screenshots/01-title.png" width="270"><br>Title | <img src="assets/screenshots/02-main.png" width="270"><br>Main screen |
| <img src="assets/screenshots/03-cover.png" width="270"><br>Cover on, taps pass through | <img src="assets/screenshots/04-opacity.png" width="270"><br>Opacity 10–100% |
| <img src="assets/screenshots/05-swipe-settings.png" width="270"><br>Swipe trigger settings | <img src="assets/screenshots/06-notification.png" width="270"><br>Notification controls |
| <img src="assets/screenshots/07-emergency-off.png" width="270"><br>Emergency OFF (shake / power) | <img src="assets/screenshots/08-end.png" width="270"><br>End card |

## 🎬 Demo video

https://github.com/user-attachments/assets/b7e5da7a-03bb-4a09-bba7-99e729d2a9d9

Picking a photo, SHOW COVER, the opacity slider, the swipe-trigger settings, the notification controls, and the shake/power emergency-off — about 91 seconds. The video is a recreated walkthrough, not a phone screen recording. Also attached to the [v2.8 release](https://github.com/iit2023271/CoverPhotoMask-/releases/tag/v2.8) if you want to download it.

## 📥 Installation

1. Go to [**Releases**](https://github.com/iit2023271/CoverPhotoMask-/releases) and download the latest APK (`CoverPhotoMask-v2.8.apk`)
2. Open it on your phone and allow "Install unknown apps" if asked
3. In the app, grant **Draw over other apps** and **notifications** when prompted — the cover can't draw or be controlled without them
4. (Recommended) Enable the **CoverPhoto Mask (touch pass-through)** accessibility service in Android Settings → Accessibility — this is what makes taps pass through even at 100% opacity

**Requirements:** Android 8.0+ (API 26+).

> ⚠️ **Upgrading from v2.2 or older:** v2.3 changed the signing key (the old key's password was never recorded). Uninstall v2.2 or older first — your saved photo and settings will be lost — then install the latest release. v2.3 and newer install in place over each other. Installing an **older** APK over a newer installed version fails — Android blocks downgrades and the installer reports "package invalid". Always use the latest release.

## 🚀 Usage

1. Open the app → pick a photo
2. Set the **opacity** (10–100%) and, if you want one, the **auto-off timer**
3. Tap **SHOW COVER** — the photo now covers the screen; keep tapping and scrolling as normal underneath
4. To remove it: tap the **notification**, **shake ×3**, press **power ×3**, wait for the timer, or open the app and tap **HIDE COVER**
5. Optional: set up the **swipe trigger** (size, position, direction) so a quick swipe in your zone toggles the cover from any app — turn on "Show zone outline" while adjusting, off when done
6. Use the **master switch** to disable everything (cover, swipe zone, shake listener) in one tap

> ⚠️ **Honest status:** v2.8 is built, signed and verified on the build machine, but its **on-phone test is still pending**. If a swipe doesn't toggle, check the "Last corner touch" line in the app first — it tells you whether the zone is seeing your finger at all.

## 🔐 Permissions — why each one

| Permission | Why |
|---|---|
| `SYSTEM_ALERT_WINDOW` | Draw the cover photo over other apps (fallback overlay) |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` | Keep the cover service and the gesture-listener service running reliably, with their notifications |
| `POST_NOTIFICATIONS` | Show the cover controls notification — your always-available OFF switch |
| `VIBRATE` | Feedback buzz when the swipe zone registers a touch |
| Accessibility service (optional, user-enabled) | Display the cover as a *trusted* overlay so touches pass through at any opacity, even 100%. It cannot read screen content or perform gestures — both are disabled in its config |

There is deliberately **no** `INTERNET` permission.

## 🛠️ Building from source

No Gradle, no libraries, no dependencies — plain `aapt2` + `javac` + `d8` + `zipalign` + `apksigner` (v2 signing).

**Requirements:** JDK 17, Android SDK 34 (`platforms/android-34`, `build-tools/34.0.0`).

```sh
git clone https://github.com/iit2023271/CoverPhotoMask-.git
cd CoverPhotoMask-
./build.sh
```

`build.sh` signs the APK only if it finds a signing keystore and its passwords. It reads `COVERPHOTO_STORE_PASSWORD` / `COVERPHOTO_KEY_PASSWORD` / `COVERPHOTO_KEY_ALIAS` from the environment, or from a `KEYSTORE_NOTE.txt` next to the script; the keystore path defaults to the original builder's and can be overridden with `COVERPHOTO_KEYSTORE`. Without them, it leaves an unsigned aligned APK at `build/aligned.apk` and tells you so — an unsigned APK cannot be installed on a phone.

> ℹ️ Launcher icons are `app/src/main/res/mipmap-*/icon.png` (binary PNGs). If your checkout doesn't have them, add your own PNG icons there before building.

**Signing with your own key (first-time setup, once):**

```sh
keytool -genkeypair -v -keystore cover-photo-mask.keystore -alias myalias -keyalg RSA -keysize 2048 -validity 10000
```

Then create `KEYSTORE_NOTE.txt` next to `build.sh` (**never committed** — keystore files and this note are gitignored):

```
COVERPHOTO_STORE_PASSWORD=<your store password>
COVERPHOTO_KEY_PASSWORD=<your key password>
COVERPHOTO_KEY_ALIAS=myalias
```

Re-run `./build.sh` and it produces a signed `build/CoverPhotoMask-v2.8.apk` you can install. Note: an APK signed with your key will not install over a release signed with a different key — uninstall the other one first.

## 📜 Version history

| Version | Highlights |
|---|---|
| **2.8** | Swipe zone width/height minimum lowered 50dp → 10dp (range 10–400dp) |
| **2.7** | Fully customisable swipe trigger: zone size, position presets + X/Y offsets, direction, min distance, max time; "Show zone outline" toggle |
| **2.6** | Swipe fix: corner zones raised ~30dp off the bottom edge so the Home gesture no longer swallows the swipe; vibration + toast on touch-down; "Last corner touch" status line |
| **2.5** | Swipe zones fully invisible, Assistant-style corner swipe |
| **2.3** | New signing key (old v2.2 password was never recorded) — uninstall v2.2 or older first |
| **2.0** | Clean rebuild after v1.x bugs — the v1 line was scrapped and rewritten rather than patched |

Full details in [CHANGELOG.md](CHANGELOG.md). **Download the latest release** — v2.8, with `CoverPhotoMask-v2.8.apk` attached.

## ❓ FAQ

**How can taps pass through a photo that's covering the screen?**
The cover window is created with `FLAG_NOT_TOUCHABLE` and `FLAG_NOT_FOCUSABLE`, so Android delivers every touch to the window underneath. With the accessibility service enabled, the cover is a trusted overlay and this works at any opacity; as a plain app overlay, Android 12+ only lets touches through up to 80% opacity.

**Why does it ask for an accessibility service? Is it spying?**
No. The service exists for one reason: trusted overlays keep touch pass-through at 100% opacity. Its config disables reading window content and performing gestures, and it does not read your screen or typing. The app also works without it (fallback overlay, pass-through up to 80%).

**The cover is on and I can't get it off. Help?**
Tap its notification, shake the phone 3 times, or press the power button 3 times. Worst case, the auto-off timer (max 720 min) removes it, and force-stopping the app always works.

**Does it work without internet?**
Yes — it has no internet permission at all and works fully offline.

**Why did an old APK say "package invalid"?**
Android blocks installing an older version over a newer one. Use the latest release. (And if you're coming from v2.2 or older, uninstall first — the signing key changed in v2.3.)

## 🤝 Contributing

Issues and pull requests are welcome. Two ground rules: keep the app **fully offline** and **framework-only** (no new libraries without discussion).

## 📄 License

MIT — see [LICENSE](LICENSE). Copyright © 2026 Saladi Vishnu Vardhan (Crazyboss).
