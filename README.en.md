<div align="center">

# Nothing clock+

**Custom colors, styles and effects for the lock screen clock on Nothing OS**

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

- 🎨 **Any color:** **R, G, B** sliders, a **HEX code** field and a ready-made palette
- 🔴 **Custom clock styles:** Dots, Pixels, Segments, Thin, Bold. Drawn by the module itself and fitted to any clock area
- ✨ **Effects:** gradient, outline, glow and opacity for custom styles and stock clocks, font change for stock clocks
- 🌙 **Custom clock on AOD** (always-on display), optional
- 👀 **Live preview** of the selected style and effects in the app
- 🕐 Works with the stock Nothing OS clock styles: dot, segment, graphic and more
- 📱 Also recolors the clock in the status bar
- ↩️ Back to the default look with one button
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
3. Choose a **clock style**: "Standard" keeps the stock Nothing OS clock, the others are drawn by the module.
4. Optionally add effects and turn on **Custom style on AOD**.
5. Tap **Apply**.
6. Tap **Restart SystemUI** (root required), or lock and unlock the screen.

> [!NOTE]
> Color and settings are read from the module settings at most once per second. A new look takes effect when the clock is redrawn or appears on screen.

### Clock styles

| Style | Description |
|---|---|
| Standard | Stock Nothing OS clock; only color and effects change |
| Dots | Digits made of round dots (5×7 matrix) |
| Pixels | Same, with square pixels |
| Segments | Classic seven-segment digits |
| Thin | Thin system font |
| Bold | Bold system font |

Custom styles choose their own layout: a single row (`12:34`) for a wide area and stacked (hours above minutes) for a tall one.

## How it works

Nothing OS draws its lock screen clocks with custom views in SystemUI (`com.nothing.systemui.shared.clocks.view.*`) rather than a plain `TextView`, so `setTextColor` has no effect.

The module hooks SystemUI and:

1. Finds the clock views and intercepts `drawClock` / `onDraw`.
2. For **stock** clocks, overrides `Paint` properties while it draws: color (`Paint.setColor`), gradient, outline, shadow, font and opacity.
3. For faces that render digits from ready-made bitmaps (`Bitmap`), applies a `PorterDuffColorFilter` (`SRC_IN` mode).
4. For **custom** styles, draws the clock itself on the `Canvas` and skips the original code. Any error falls back to the stock clock, and after three errors in a row the custom style turns itself off until SystemUI restarts.
5. Recolors nested text views after `refreshColor`, `onThemeChanged` and similar methods.

Settings are passed from the app to SystemUI through `XSharedPreferences` (supported by LSPosed / Vector). The same style code draws both the preview in the app and the clock on the lock screen.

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
| `intercepted Paint.setColor ... / setColorFilter ... / setTypeface ...` | stock clock properties are being overridden successfully |
| `custom style <id> drawn in <class>` | a custom style drew the clock |
| `custom style failed (N)` | an error in a custom style; the stock clock was left for that frame |

**If the color doesn't change:**

- Make sure the module is enabled in LSPosed / Vector and the **System UI** scope is selected.
- Restart SystemUI or reboot the phone after installing a new version.
- If the "Restart SystemUI" button does nothing, check that root was granted to the app manually (see Installation, step 3).
- If a clock style has no `draw hook active` lines, open an [issue](https://github.com/js82ksd/Nothing-clock-plus/issues) and attach a log with the `ClockColor` lines.

**If a custom style doesn't show up:** make sure something other than "Standard" is selected and Apply was tapped, then restart SystemUI. If the log has `custom style failed`, include that line in an issue.

## Limitations

- Internal Nothing OS class names may change with system updates, and some styles may then need rework.
- The color is not applied instantly; the clock has to be redrawn first.
- Some stock styles may not recolor every element (for example the date or weather).
- Effects on stock clocks depend on how each style draws its digits. If digits are drawn from ready-made bitmaps, gradient, outline and font will have no effect, leaving color and opacity. Gradient disables the color filter, so it is best left off for such styles.
- Font changes apply to stock clocks only; custom styles define their own digit shapes.
- Custom styles replace the whole lock screen clock. The date and weather stay stock.
- On AOD, a custom style is drawn without glow. The display is always on, so darker colors and moderate opacity are better. This mode is experimental.

## Building from source

```bash
git clone https://github.com/js82ksd/Nothing-clock-plus.git
cd Nothing-clock-plus
./gradlew assembleDebug
```

The APK appears in `app/build/outputs/apk/debug/`. Builds also run automatically through GitHub Actions.

## Adding your own style

A style is a single class implementing `ClockStyle` (`app/src/main/java/com/example/clockcolor/ClockStyle.kt`): its `draw` method receives a `Canvas`, the area size, the time and the look parameters (`Look`). Add an instance to the `ClockStyles.all` list and the style appears in the app and in the preview automatically.

## License

See the [LICENSE](LICENSE) file.
