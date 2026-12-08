<div align="center">

# Nothing clock+

**Change the lock screen clock color on Nothing OS**

An Xposed module for LSPosed / Vector

[![Build](https://github.com/js82ksd/Nothing-clock-plus/actions/workflows/build.yml/badge.svg)](https://github.com/js82ksd/Nothing-clock-plus/actions/workflows/build.yml)
![Status](https://img.shields.io/badge/status-beta-D71921)
![Nothing OS](https://img.shields.io/badge/Nothing%20OS-4.1-000000)
![Android](https://img.shields.io/badge/Android-10%2B-3DDC84)
![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white)

[Русский](README.md) · **English**

</div>

---

> [!WARNING]
> This module is in **beta** and is not affiliated with Nothing Technology Limited. Use at your own risk.

## Features

- 🎨 Any color: **R, G, B** sliders, a **HEX code** field and a ready-made palette
- 👀 Live preview with a dot-matrix clock in the selected color
- 🕐 Works with the different Nothing OS clock styles: dot, segment, graphic and more
- 📱 Also recolors the clock in the status bar
- ↩️ Back to the default color with one button
- 🔄 SystemUI restart button (root required)

## Requirements

| What you need | Details |
|---|---|
| Phone | Nothing phone running **Nothing OS 4.1** (not tested on other versions; class names may differ) |
| Root | Magisk, KernelSU or similar |
| Framework | **LSPosed** or **Vector** (an LSPosed fork) |

## Installation

1. Download `app-debug.apk` from the [Releases](https://github.com/js82ksd/Nothing-clock-plus/releases) page (the latest release marked *Pre-release*).
2. Install the APK.
3. Grant root access **manually** in your root manager (Magisk, KernelSU, etc.): open the superuser app list, find *Nothing clock+* and allow access. The prompt may not appear on its own. Root is only needed for the SystemUI restart button.
4. Open **LSPosed / Vector → Modules**, enable *Nothing clock+* and select the **System UI** scope.

## Usage

1. Open the *Nothing clock+* app.
2. Pick a color with the sliders, a HEX code or the palette.
3. Tap **Apply**.
4. Tap **Restart SystemUI** (root required), or lock and unlock the screen.

> [!NOTE]
> The color is read from the module settings at most once per second. A new color takes effect when the clock is redrawn or appears on screen.

## How it works

Nothing OS draws its lock screen clocks with custom views in SystemUI (`com.nothing.systemui.shared.clocks.view.*`) rather than a plain `TextView`, so `setTextColor` has no effect.

The module hooks SystemUI and:

1. Finds the clock views and intercepts `drawClock` / `onDraw`.
2. Overrides the clock's `Paint` color while it draws (`Paint.setColor`).
3. For faces that render digits from ready-made bitmaps (`Bitmap`), applies a `PorterDuffColorFilter` (`SRC_IN` mode).
4. Recolors nested text views after `refreshColor`, `onThemeChanged` and similar methods.

Settings are passed from the app to SystemUI through `XSharedPreferences` (supported by LSPosed / Vector).

## Troubleshooting

Check the logs (on a PC with adb):

```bash
# Windows
adb logcat | findstr ClockColor

# Linux / macOS
adb logcat | grep ClockColor
```

| Log line | Meaning |
|---|---|
| `loaded in SystemUI` | the module has loaded into SystemUI |
| `clock view <class>` | a clock view was found |
| `draw hook active in <class>, paints=N` | the draw hook works and N `Paint` objects were found |
| `intercepted Paint.setColor ... / setColorFilter ...` | the color is being overridden successfully |

**If the color doesn't change:**

- Make sure the module is enabled in LSPosed / Vector and the **System UI** scope is selected.
- Restart SystemUI or reboot the phone after installing a new version.
- If the "Restart SystemUI" button does nothing, check that root was granted to the app manually (see Installation, step 3).
- If a clock style has no `draw hook active` lines, open an [issue](https://github.com/js82ksd/Nothing-clock-plus/issues) and attach a log with the `ClockColor` lines.

## Limitations

- Internal Nothing OS class names may change with system updates, and some styles may then need rework.
- The color is not applied instantly; the clock has to be redrawn first.
- Some styles may not recolor every element (for example the date or weather).

## Building from source

```bash
git clone https://github.com/js82ksd/Nothing-clock-plus.git
cd Nothing-clock-plus
./gradlew assembleDebug
```

The APK appears in `app/build/outputs/apk/debug/`. Builds also run automatically through GitHub Actions.

## License

See the [LICENSE](LICENSE) file.
