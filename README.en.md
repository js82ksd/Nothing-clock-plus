<div align="center">

# Nothing clock+

**Change the clock color on the Nothing OS lock screen**

Xposed module for LSPosed / Vector

[![Build](https://github.com/js82ksd/Nothing-clock-plus/actions/workflows/build.yml/badge.svg)](https://github.com/js82ksd/Nothing-clock-plus/actions/workflows/build.yml)
![Status](https://img.shields.io/badge/status-beta-D71921)
![Nothing OS](https://img.shields.io/badge/Nothing%20OS-4.1-000000)
![Android](https://img.shields.io/badge/Android-10%2B-3DDC84)
![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white)

**English** · [Русский](README.md)

</div>

---

> [!WARNING]
> The module is in **beta** and is not affiliated with Nothing Technology Limited. Use at your own risk.

## Features

- 🎨 Any color: **R, G, B** sliders, **HEX** input, and a preset palette
- 👀 Dot clock preview in the selected color
- 🕐 Works with different Nothing OS clock styles: dot, segment, graphic, and others
- 📱 Colors the clock in the status bar
- ↩️ One-button reset to the default color
- ✨ Effects (experimental): gradient, outline, glow, transparency, and font change
- 🔄 SystemUI restart button (root required)

## Effects

Effects are grouped in the **Effects** section under the palette. Each one can be toggled independently.

- **Gradient** — second color from the palette and direction (→, ↓, ↘)
- **Outline** — hollow digits, thickness 1–8
- **Glow** — radius 2–40
- **Transparency** — 10–100%
- **Font** — default, thin, light, condensed, mono, serif

The preview shows gradient, outline, glow, and transparency. The font is not visible in it because the preview is drawn with dots.

- **Apply** saves the color and all effects at once.
- **Reset** returns the color and all effects to their defaults.

> [!NOTE]
> Effects are experimental, and their appearance depends on how a particular clock style draws digits. The status bar clock is not affected by effects—only by color.

## Requirements

| Requirement | Details |
|---|---|
| Phone | Nothing with **Nothing OS 4.1** (not tested on other versions; class names may differ) |
| Root | Magisk, KernelSU, or similar |
| Framework | **LSPosed** or **Vector** (LSPosed fork) |

## Installation

1. Download `app-debug.apk` from the [Releases](https://github.com/js82ksd/Nothing-clock-plus/releases) page (the latest release marked *Pre-release*).
2. Install the APK.
3. Grant root permissions **manually** in your root manager (Magisk, KernelSU, etc.): open the list of apps with superuser access, find *Nothing clock+*, and allow access. The prompt may not appear automatically. Root is only needed for the SystemUI restart button.
4. Open **LSPosed / Vector → Modules**, enable *Nothing clock+*, and select the **System UI** scope.

## Usage

1. Open the *Nothing clock+* app.
2. Choose a color using the sliders, HEX code, or palette.
3. Configure effects in the **Effects** section if needed.
4. Tap **Apply**.
5. Tap **Restart SystemUI** (root required) or lock and unlock the screen.

> [!NOTE]
> The color is read from the module settings no more than once per second. The new color takes effect when the clock redraws or appears on screen.

## How it works

The lock screen clock in Nothing OS is drawn by SystemUI using custom views (`com.nothing.systemui.shared.clocks.view.*`), not a regular `TextView`, so `setTextColor` does not help.

The module hooks SystemUI and:

1. Finds the clock view and intercepts `drawClock` / `onDraw`.
2. During drawing, replaces the clock `Paint` color (`Paint.setColor`).
3. For styles where digits are drawn as ready-made images (`Bitmap`), applies a `PorterDuffColorFilter` (`SRC_IN` mode).
4. After `refreshColor`, `onThemeChanged`, and similar methods, recolors nested text views.
5. When effects are enabled, additionally configures `Paint`:
   - `setShader` — gradient;
   - `STROKE` style — outline;
   - `setShadowLayer` — glow;
   - `setTypeface` — font;
   - `setAlpha` — transparency.

Each effect can be toggled independently, and reset restores the original parameters. When gradient is enabled, the color filter is disabled; otherwise the filter would recolor everything into one color.

Settings are passed from the app to SystemUI via `XSharedPreferences` (LSPosed / Vector supported).

## Troubleshooting

Check the logs (on a PC with adb):

```bash
# Windows
adb logcat | findstr ClockColor

# Linux / macOS
adb logcat | grep ClockColor
