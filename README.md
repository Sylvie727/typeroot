# TypeRoot

> **Archived — merged into [RootBox](https://github.com/Sylvie727/rootbox)**
>
> TypeRoot is now built directly into **RootBox v2.0.0+** under the **Customization** tab, alongside a systemless boot animation changer, display controls, root file explorer, and the rest of the toolbox.
>
> Grab the latest release here: **[Sylvie727/rootbox Releases](https://github.com/Sylvie727/rootbox/releases)**
>
> This standalone repository is archived for reference and no longer maintained.

A clean, offline-first **systemless font changer for rooted Android devices** (Android 8.0–16) supporting **Magisk**, **KernelSU / KernelSU Next**, and **APatch**.

Import any `.ttf` or `.otf` font file, preview it live across specimens and phone UI mockups, and apply it systemlessly without touching `/system` directly.

## Features

- **Import `.ttf` & `.otf` via Android's document picker** (no broad storage permission, no internet permission).
- **Binary font validation** — checks OpenType/TrueType SFNT headers, required tables (`head`, `name`, `cmap`), rejects `.woff`/`.woff2`/`.ttc` and files over 40 MB, verifies via Android's native `Typeface` loader, and detects variable fonts (`fvar`).
- **Live font preview** — switch between typography specimen (custom text, size slider, italic/bold preview) and mock Phone UI (lock screen clock, notification card, Settings row).
- **Quick & Weight Slot modes** — apply one font across all weights or assign separate `.ttf`/`.otf` files for Regular, Medium, Bold, Light, Italic, Bold Italic, and Monospace.
- **Automatic OEM target detection** — discovers fonts present on your device across `/system/fonts` and `/product/fonts`, covering AOSP Roboto plus OEM families (Google Sans, MiSans, One UI Sans, OnePlus/ColorOS Sans). Emoji and CJK fallback fonts are always preserved.
- **Two apply options**:
  - **Direct Systemless Install**: atomically installs `/data/adb/modules/typeroot_font/` with `0755`/`0644` permissions, `u:object_r:system_file:s0` SELinux context, automatic `fonts.xml` metadata snapshot, and `service.sh` boot confirmation.
  - **Export Flashable Module ZIP**: generates a standard Magisk / KernelSU / APatch flashable `.zip` you can inspect or flash manually.
- **Safe backup & one-tap restore** — enable/disable toggle, stock restore button, reboot prompt, and recovery guidance.

## How to Use

1. Install the latest APK from **Releases** (or build from source).
2. Grant root access when prompted by Magisk, KernelSU, or APatch.
3. On the **Fonts** tab, tap **Import .ttf / .otf** and pick your font file.
4. Preview it live, then open the **Apply** tab to pick **Quick** or **Weight Slots** and target scope.
5. Tap **Apply Systemlessly** (or **Export Flashable Module ZIP**) and **Reboot**.

## Safety & Bootloop Recovery

TypeRoot **never writes directly to `/system` or `/product`**. Everything lives inside `/data/adb/modules/typeroot_font/`, with a reference copy of your original `/system/etc/fonts.xml` stored at `/data/adb/typeroot/fonts.xml.bak`.

- **Temporary revert**: Open **Backup** → toggle **Enable Module** off → reboot.
- **Full restore**: Open **Backup** → **Restore Stock System Fonts** → reboot.
- **Emergency recovery**: Boot into Android Safe Mode (Magisk/KernelSU automatically disables modules) or remove `/data/adb/modules/typeroot_font` from custom recovery.

## Building

GitHub Actions automatically runs JVM unit tests, builds `TypeRoot-v<version>.apk`, verifies its signature with `apksigner`, and attaches it to Releases on version tags (`v*`).

To build locally with JDK 17+, Android SDK platform 35, and Gradle 8.10.2:

```bash
gradle testDebugUnitTest assembleDebug
```

## License

MIT
