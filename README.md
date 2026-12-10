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
> Nothing OS++ is beta software and is not affiliated with Nothing Technology Limited. Use it at your own risk. Create a backup before making system-level changes.

## About

**Nothing OS++** is an Android app and Xposed module for customizing parts of Nothing OS. It combines a settings-style interface with system modifications applied through LSPosed or Vector.

The app currently focuses on the lock screen clock and selected launcher options. Other settings sections are visible in the interface but are still under development.

## Features

### Lock screen clock

- Change the clock color using RGB sliders, a HEX value or the color palette.
- Use a time-based color mode.
- Choose from the built-in clock styles: **Default**, **Dots**, **Pixels**, **Segments**, **Analog**, **Binary**, **Thin** and **Bold**.
- Customize gradient color and direction.
- Enable an outline and adjust its width.
- Enable glow and adjust its radius.
- Adjust clock opacity.
- Select a font for the stock clock.
- Optionally apply the custom clock style to Always-On Display (AOD).
- Preview changes in the app before applying them.

**Default** keeps the stock Nothing OS clock design. The other styles are drawn by the module. No external clock images are used.

### Home screen and app drawer

The currently implemented launcher options include:

- Hide or show app labels.
- Hide or show the search bar.
- Adjust icon size.
- Change the app drawer column count.

Some additional launcher options are listed in the app as planned features and are not active yet.

### Settings-style app interface

- A home screen with the available settings sections.
- A device information card showing the device model, Android version, root binary detection and module preference availability.
- A slide-out menu with quick tools.
- Export and import settings as a JSON backup.
- Reset module settings.
- Restart SystemUI or the launcher (root access required).

The module status shown in the app indicates whether its preferences can be accessed. Confirm that the module is enabled and correctly scoped in LSPosed / Vector Manager.

## Sections

| Section | Status | Available functionality |
|---|---|---|
| **Lock screen** | Available | Clock styles, colors and effects |
| **Home screen** | Partial | Hide labels/search and adjust icon size |
| **App drawer** | Partial | Hide labels/search, adjust icon size and columns |
| **Control panel & notifications** | Planned | Not implemented yet |
| **Other** | Planned | Not implemented yet |
| **Settings** | Planned | Not implemented yet |

## Requirements

- A compatible Nothing or CMF phone.
- Android 10 or newer.
- Root access through Magisk, KernelSU or a compatible root solution.
- LSPosed or Vector.

Compatibility depends on Nothing OS version and internal system classes. A system update may change those classes and require module updates.

## Installation

1. Download the latest APK from [GitHub Releases](https://github.com/js82ksd/Nothing-clock-plus/releases).
2. Install the APK.
3. Open your root manager and grant root access to **Nothing OS++**. The permission prompt may not appear automatically. Root is needed for the in-app SystemUI and launcher restart actions.
4. Open **LSPosed / Vector → Modules** and enable **Nothing OS++**.
5. Set the module scope:
   - **System UI** for lock screen clock customization.
   - **Nothing Launcher** for home screen and app drawer options.
6. Open Nothing OS++ and configure the available sections.

> [!NOTE]
> If you only want to customize the lock screen clock, the System UI scope is sufficient. Enable the Nothing Launcher scope only when using the launcher options.

## Usage

### Apply lock screen changes

1. Open **Nothing OS++ → Lock screen**.
2. Choose a clock style and adjust its color or effects.
3. Tap **Apply**.
4. Restart SystemUI from the app (root required), or lock and unlock the phone to let the clock redraw.

### Apply launcher changes

1. Open **Home screen** or **App drawer**.
2. Change the available options.
3. Use **Restart launcher** to apply changes immediately (root required), or restart the launcher manually.

### Back up settings

Open the menu, expand **Tools**, and use **Export settings** or **Import settings**. Backups are stored as JSON files.

## Troubleshooting

Use ADB to inspect module logs:

```bash
# Windows
adb logcat | findstr ClockColor

# Linux / macOS
adb logcat | grep ClockColor
```

If changes do not appear:

- Confirm that Nothing OS++ is enabled in LSPosed / Vector.
- Check that the correct scope is selected (**System UI** for the clock, **Nothing Launcher** for launcher options).
- Apply the settings again and restart the affected process or reboot the phone.
- For restart actions, confirm that root access has been granted to Nothing OS++.
- When reporting a problem, include relevant `ClockColor` log lines, your device model and Nothing OS version.

## Limitations

- This project is in beta. Features and compatibility may change.
- Internal Nothing OS and Nothing Launcher class names can change after system updates.
- Clock changes take effect when the clock is redrawn; they may not appear instantly.
- Some stock clock elements may not respond to every color or effect option.
- Font selection applies to the stock clock. Custom clock styles use their own drawing shapes.
- Custom clock styles replace the clock display; date and weather elements remain controlled by the system.
- AOD customization is experimental. Glow is not used for custom styles on AOD.
- Sections marked as planned are interface placeholders and are not functional yet.

## Building from source

```bash
git clone https://github.com/js82ksd/Nothing-clock-plus.git
cd Nothing-clock-plus
./gradlew assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/`. GitHub Actions also builds the APK automatically.

## License

See the [LICENSE](LICENSE) file for license details.
