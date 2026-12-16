# VibeSync Branding & Icon Assets

This directory documents the official icon artwork supplied in `AppIcons.zip`. The ZIP passed its CRC integrity check. Image files are intended to be copied byte-for-byte; no icon has been generated, resized, recolored, or otherwise modified.

> **Intake status:** The binary assets are inventoried and tracked for intake only. They are not yet present in this repository. The binary files will be committed by a maintainer through a separate manual upload step. The paths below are the exact approved destinations for that upload, not claims that those files already exist in Git.

## Master artwork

- `branding/icon-master/vibesync-icon-master-2048.png` — PNG, 2048×2048 RGBA. Highest-resolution supplied source master, copied from the Apple Icon Composer package. The original is also retained at `branding/ios/AppIcon.icon/Assets/icon.png` so that the Composer package remains self-contained.

## Android exports

- `branding/android/mipmap-mdpi/ic_launcher.png` — PNG, 48×48.
- `branding/android/mipmap-hdpi/ic_launcher.png` — PNG, 72×72.
- `branding/android/mipmap-xhdpi/ic_launcher.png` — PNG, 96×96.
- `branding/android/mipmap-xxhdpi/ic_launcher.png` — PNG, 144×144.
- `branding/android/mipmap-xxxhdpi/ic_launcher.png` — PNG, 192×192.
- `branding/android/adaptive-foreground.png` — PNG, 1024×1024 RGBA; adaptive foreground artwork only.

No adaptive background image, background-color resource/declaration, or monochrome layer was included in the archive.

## iOS exports

- `branding/ios/Assets.xcassets/AppIcon.appiconset/Contents.json` — supplied asset-catalog metadata. Every filename referenced by its `images` array is present in the archive; the metadata references 19 unique PNG files.
- `branding/ios/Assets.xcassets/AppIcon.appiconset/` — 19 PNG exports, including the 1024×1024 `ios-marketing` image.
- `branding/ios/AppIcon.icon/icon.json` and `branding/ios/AppIcon.icon/Assets/icon.png` — Apple Icon Composer package supplied in the archive; the contained icon is PNG, 2048×2048 RGBA.

### AppIcon.appiconset PNG inventory

| Target file | Format / dimensions |
|---|---|
| `branding/ios/Assets.xcassets/AppIcon.appiconset/20.png` | PNG, 20×20, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/29.png` | PNG, 29×29, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/40.png` | PNG, 40×40, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/50.png` | PNG, 50×50, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/57.png` | PNG, 57×57, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/58.png` | PNG, 58×58, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/60.png` | PNG, 60×60, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/72.png` | PNG, 72×72, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/76.png` | PNG, 76×76, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/80.png` | PNG, 80×80, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/87.png` | PNG, 87×87, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/100.png` | PNG, 100×100, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/114.png` | PNG, 114×114, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/120.png` | PNG, 120×120, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/144.png` | PNG, 144×144, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/152.png` | PNG, 152×152, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/167.png` | PNG, 167×167, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/180.png` | PNG, 180×180, RGBA |
| `branding/ios/Assets.xcassets/AppIcon.appiconset/1024.png` | PNG, 1024×1024, RGBA |

The asset catalog metadata is preserved as supplied. It has not yet been validated by an Xcode build; there is no iOS project scaffold in this phase.

## Apple Icon Composer package

- `branding/ios/AppIcon.icon/icon.json` — supplied Composer package metadata.
- `branding/ios/AppIcon.icon/Assets/icon.png` — PNG, 2048×2048 RGBA source image.

## Store artwork

- `branding/store-assets/playstore.png` — PNG, 512×512 RGBA.
- `branding/store-assets/appstore.png` — PNG, 1024×1024 RGBA.

## Still needed from design

| Platform | Missing asset | Design handoff needed |
|---|---|---|
| Android | Adaptive icon background | Supply background artwork or confirm the intended solid background color and its platform resource. Only the foreground layer is supplied. |
| Android | Monochrome adaptive icon layer | Confirm whether a separate monochrome layer is required for themed launcher icons and supply it if needed. |
| Windows | `.ico` | Supply a Windows icon with the required embedded sizes or approved source exports for it. |
| macOS | `.icns` or `.iconset` | Supply the macOS desktop icon export. The supplied Apple Icon Composer package is retained for the mobile icon workflow and is not an `.icns` file. |
| Linux | Desktop PNG sizes | Supply PNG exports for the desktop icon sizes used by the selected packaging format and desktop environments. |

No `branding/desktop/` directory is included in the intake targets because the archive contains no Windows, macOS, or Linux desktop-specific icon exports.

## Exact intake targets

The complete per-file destination and SHA-256 handoff is recorded in [INTAKE-MANIFEST.md](INTAKE-MANIFEST.md). It covers 29 binary destination files (including the 2048×2048 master copy and the Composer package's own copy of the master artwork) plus the two supplied JSON metadata files.

## Build integration status

Asset intake only. No Android resource references, iOS project/asset-catalog wiring, or desktop icon configuration has been added. Platform wiring is deferred until Phase 1 scaffolding exists.
