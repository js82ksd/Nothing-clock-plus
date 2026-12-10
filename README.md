<div align="center">
 
# Nothing OS++
 
**Customize and extend Nothing OS**
 
An Xposed module for LSPosed / Vector
 
[![Build](https://github.com/js82ksd/Nothing-clock-plus/actions/workflows/build.yml/badge.svg)](https://github.com/js82ksd/Nothing-clock-plus/actions/workflows/build.yml)
![Status](https://img.shields.io/badge/status-beta-D71921)
![Nothing OS](https://img.shields.io/badge/Nothing%20OS-4.1-000000)
![Android](https://img.shields.io/badge/Android-10%2B-3DDC84)
![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white)
 
</div>
 
---
 
> [!WARNING]
> This module is in **beta** and is not affiliated with Nothing Technology Limited. Use at your own risk.
 
## About
 
**Nothing OS++** is an app and Xposed module for customizing Nothing OS and adding features the system doesn't have. The app is organized into sections: pick one on the home screen and tweak it. The home screen lists all sections; **Lock screen** is available now and the rest are on the way. **More features are coming soon!**
 
## Features
 
### Lock screen
 
Custom colors, styles and effects for the lock screen clock.
 
- 🎨 **Any color:** **R, G, B** sliders, **HEX code** input and a ready-made palette
- 🔴 **Custom clock styles:** Dots, Pixels, Segments, Thin, Bold. Drawn by the module itself and fit any clock area
- ✨ **Effects:** gradient, outline, glow and opacity for custom styles and the stock clock, plus font switching for the stock clock
- 🌙 **Custom clock on AOD** (Always-On Display), optional
- 👀 **Live preview** of the selected style and effects right in the app
- 🕐 Works with the stock Nothing OS styles: dot, segment, graphic and others
- 📱 Colors the status bar clock
- ↩️ Restore the default look with one tap
- 🔄 SystemUI restart button (requires root)
 
### Coming soon
 
New features and sections will be added in future updates. The app already lists them on the home screen, marked *Soon*:
 
| Section | Status |
|---|---|
| **Lock screen** | ✅ Available |
| **Home screen** | 🔜 Soon |
| **App drawer** (the one that opens from the bottom) | 🔜 Soon |
| **Control panel & notifications** | 🔜 Soon |
| **Other** | 🔜 Soon |
| **Settings** | 🔜 Soon |
 
Watch the [Releases](https://github.com/js82ksd/Nothing-clock-plus/releases) page to stay up to date.
 
## Requirements
 
| What you need | Details |
|---|---|
| Phone | A Nothing phone running **Nothing OS 4.1** (other versions are untested, class names may differ) |
| Root | Magisk, KernelSU or similar |
| Framework | **LSPosed** or **Vector** (an LSPosed fork) |
 
## Installation
 
1. Download `app-debug.apk` from the [Releases](https://github.com/js82ksd/Nothing-clock-plus/releases) page (the latest release marked *Pre-release*).
2. Install the APK.
3. Grant root access **manually** in your root manager (Magisk, KernelSU, etc.): open the list of apps with superuser access, find *Nothing OS++* and allow it. The prompt may not appear on its own. Root is only needed for the Restart SystemUI button.
4. Open **LSPosed / Vector → Modules**, enable *Nothing OS++* and select the **System UI** scope.
 
## Usage
 
1. Open the *Nothing OS++* app and tap **Lock screen** on the home screen (use the ← button to go back).
2. Pick a color with the sliders, a HEX code or the palette.
3. Choose a **clock style**: "Standard" keeps the stock Nothing OS clock, the others are drawn by the module.
4. Optionally add effects and enable **Custom style on AOD**.
5. Tap **Apply**.
6. Tap **Restart SystemUI** (requires root), or lock and unlock the screen.
 
> [!NOTE]
> The color and settings are read from the module's preferences at most once per second. The new look takes effect when the clock is redrawn or appears on screen.
 
### Clock styles
 
| Style | Description |
|---|---|
| Standard | The stock Nothing OS clock; only the color and effects change |
| Dots | Digits made of round dots (5×7 matrix) |
| Pixels | Same as Dots, but with square pixels |
| Segments | Classic seven-segment digits |
| Thin | A thin system font |
| Bold | A bold system font |
 
Custom styles choose their layout automatically: a single line (`12:34`) for a wide area and a stacked layout (hours above minutes) for a tall one.
 
## How it works (Lock screen)
 
The lock screen clock in Nothing OS is drawn by SystemUI using its own views (`com.nothing.systemui.shared.clocks.view.*`) rather than a regular `TextView`, so `setTextColor` has no effect.
 
The module hooks SystemUI and:
 
1. Finds the clock view and intercepts `drawClock` / `onDraw`.
2. For the **stock** clock, temporarily swaps `Paint` parameters while drawing: color (`Paint.setColor`), gradient, outline, shadow, font and opacity.
3. For styles whose digits are pre-rendered images (`Bitmap`), applies a `PorterDuffColorFilter` color filter (`SRC_IN` mode).
4. For **custom** styles, draws the clock itself on a `Canvas` and skips the original code. Any error falls back to the stock clock, and after three consecutive errors the custom style is disabled until SystemUI restarts.
5. After `refreshColor`, `onThemeChanged` and similar methods, recolors nested text views.
 
Settings are passed from the app to SystemUI via `XSharedPreferences` (supported by LSPosed / Vector). The same style code draws both the in-app preview and the lock screen clock.
 
## Troubleshooting
 
Check the logs (from a PC with adb):
 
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
| `draw hook active in <class>, paints=N` | the draw hook is working, N `Paint` objects found |
| `intercepted Paint.setColor ... / setColorFilter ... / setTypeface ...` | stock clock parameters are being overridden successfully |
| `custom style <id> drawn in <class>` | a custom style drew the clock |
| `custom style failed (N)` | an error in a custom style; the stock clock was kept for that frame |
 
**If the color doesn't change:**
 
- Make sure the module is enabled in LSPosed / Vector and the **System UI** scope is selected.
- Restart SystemUI or reboot your phone after installing a new version.
- If the "Restart SystemUI" button does nothing, make sure root was granted to the app manually (see "Installation", step 3).
- If there are no `draw hook active` lines for a particular style, open an [issue](https://github.com/js82ksd/Nothing-clock-plus/issues) and attach the log lines containing `ClockColor`.
 
**If a custom style doesn't show up:** make sure the style isn't set to "Standard" and that you tapped "Apply", then restart SystemUI. If the log contains `custom style failed`, include that line in your issue.
 
## Limitations (Lock screen)
 
- Internal Nothing OS class names may change with system updates, in which case some styles will need to be updated.
- The color isn't applied instantly; it takes effect once the clock is redrawn.
- Some stock styles may not color every element (for example, the date or weather).
- Effects on the stock clock depend on how a particular style draws its digits. If the digits are pre-rendered images, gradient, outline and font won't work, and only color and opacity will apply. A gradient disables the color filter, so it's best not to enable it for such styles.
- The font only changes for the stock clock; for custom styles, the digit shapes are defined by the style.
- Custom styles replace the entire lock screen clock. The date and weather stay stock.
- On AOD, custom styles are drawn without glow. Since the display is always on, darker colors and moderate opacity are recommended. This mode is experimental.
 
## Building from source
 
```bash
git clone https://github.com/js82ksd/Nothing-clock-plus.git
cd Nothing-clock-plus
./gradlew assembleDebug
```
 
The APK will appear in `app/build/outputs/apk/debug/`. Builds also run automatically via GitHub Actions.
 
## Adding your own clock style
 
A style is a single class implementing `ClockStyle` (`app/src/main/java/com/example/clockcolor/ClockStyle.kt`): its `draw` method receives a `Canvas`, the area size, the time and appearance parameters (`Look`). Add an instance to the `ClockStyles.all` list and the style will appear in the app and the preview automatically.
 
## License
 
See the [LICENSE](LICENSE) file for details.
 
 
