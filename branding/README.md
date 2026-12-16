# VibeSync Branding & Icon Assets

This directory contains the official icon artwork supplied in `AppIcons.zip`. All binary assets are present in the repository and have been verified against the SHA-256 values in [INTAKE-MANIFEST.md](INTAKE-MANIFEST.md). Image files are copied byte-for-byte; no icon was generated, resized, recolored, or otherwise modified.

## Master artwork

- `icon-master/vibesync-icon-master-2048.png` — PNG, 2048×2048 RGBA. Highest-resolution supplied source master, copied from the Apple Icon Composer package. The original is also retained inside `ios/AppIcon.icon/Assets/icon.png` so that the Composer package remains self-contained.

## Android exports

- `android/mipmap-mdpi/ic_launcher.png` — PNG, 48×48.
- `android/mipmap-hdpi/ic_launcher.png` — PNG, 72×72.
- `android/mipmap-xhdpi/ic_launcher.png` — PNG, 96×96.
- `android/mipmap-xxhdpi/ic_launcher.png` — PNG, 144×144.
- `android/mipmap-xxxhdpi/ic_launcher.png` — PNG, 192×192.
- `android/adaptive-foreground.png` — PNG, 1024×1024 RGBA; adaptive foreground artwork only.

No adaptive background image, background-color resource/declaration, or monochrome layer was included in the archive.

## iOS exports

- `ios/Assets.xcassets/AppIcon.appiconset/Contents.json` — supplied asset-catalog metadata. Every filename referenced by its `images` array exists in this repository.
- `ios/Assets.xcassets/AppIcon.appiconset/` — 19 PNG exports, including the 1024×1024 `ios-marketing` image.
- `ios/AppIcon.icon/icon.json` and `ios/AppIcon.icon/Assets/icon.png` — Apple Icon Composer package supplied in the archive; the contained icon is PNG, 2048×2048 RGBA.

### AppIcon.appiconset PNG inventory

| File | Format / dimensions |
|---|---|
| `20.png` | PNG, 20x20, RGBA |
| `29.png` | PNG, 29x29, RGBA |
| `40.png` | PNG, 40x40, RGBA |
| `50.png` | PNG, 50x50, RGBA |
| `57.png` | PNG, 57x57, RGBA |
| `58.png` | PNG, 58x58, RGBA |
| `60.png` | PNG, 60x60, RGBA |
| `72.png` | PNG, 72x72, RGBA |
| `76.png` | PNG, 76x76, RGBA |
| `80.png` | PNG, 80x80, RGBA |
| `87.png` | PNG, 87x87, RGBA |
| `100.png` | PNG, 100x100, RGBA |
| `114.png` | PNG, 114x114, RGBA |
| `120.png` | PNG, 120x120, RGBA |
| `144.png` | PNG, 144x144, RGBA |
| `152.png` | PNG, 152x152, RGBA |
| `167.png` | PNG, 167x167, RGBA |
| `180.png` | PNG, 180x180, RGBA |
| `1024.png` | PNG, 1024x1024, RGBA |

The asset catalog metadata is preserved as supplied. The Phase 1 Xcode project now references this catalog; CI build validation is pending.

## Store artwork

- `store-assets/playstore.png` — PNG, 512×512 RGBA.
- `store-assets/appstore.png` — PNG, 1024×1024 RGBA.

## Needed from design

- **Android adaptive icon:** provide the background artwork or confirm the intended solid background color and its platform resource. Only the foreground layer is supplied. Confirm whether a separate monochrome layer is required for themed launcher icons.
- **Windows desktop:** provide a `.ico` file with the required embedded sizes or the approved source exports from which the design team can supply it.
- **macOS desktop:** provide a `.icns` file or approved `.iconset` export. The supplied `AppIcon.icon` is identified by the archive as an Apple Icon Composer package for the mobile icon workflow; it is not a supplied `.icns` file.
- **Linux desktop:** provide the required PNG exports for the desktop icon sizes used by the selected packaging format and desktop environments.

No `desktop/` directory has been created because the archive contains no Windows, macOS, or Linux desktop-specific icon exports.

## Verified repository inventory

- Archive integrity: ZIP CRC check passed.
- All 29 binary destination files and both JSON metadata files are present in the repository.
- SHA-256 verification: all 31 files match the recorded values in `INTAKE-MANIFEST.md`.
- iOS asset-catalog JSON parses and all referenced image paths exist.
- Archive files copied into platform/master folders: 30 (the archive README was reviewed but not copied).
- The 2048×2048 master is retained in both the master directory and its original Apple Icon Composer package.
- iOS asset-catalog image references checked: 25; missing references: 0.

| Repository path | Format / dimensions |
|---|---|
| `ios/AppIcon.icon/icon.json` | JSON |
| `ios/AppIcon.icon/Assets/icon.png` | PNG, 2048x2048, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/114.png` | PNG, 114x114, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/29.png` | PNG, 29x29, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/57.png` | PNG, 57x57, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/144.png` | PNG, 144x144, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/50.png` | PNG, 50x50, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/100.png` | PNG, 100x100, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/1024.png` | PNG, 1024x1024, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/80.png` | PNG, 80x80, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/Contents.json` | JSON |
| `ios/Assets.xcassets/AppIcon.appiconset/76.png` | PNG, 76x76, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/72.png` | PNG, 72x72, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/87.png` | PNG, 87x87, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/58.png` | PNG, 58x58, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/40.png` | PNG, 40x40, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/120.png` | PNG, 120x120, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/167.png` | PNG, 167x167, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/180.png` | PNG, 180x180, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/20.png` | PNG, 20x20, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/60.png` | PNG, 60x60, RGBA |
| `ios/Assets.xcassets/AppIcon.appiconset/152.png` | PNG, 152x152, RGBA |
| `android/adaptive-foreground.png` | PNG, 1024x1024, RGBA |
| `android/mipmap-mdpi/ic_launcher.png` | PNG, 48x48, RGBA |
| `android/mipmap-hdpi/ic_launcher.png` | PNG, 72x72, RGBA |
| `android/mipmap-xhdpi/ic_launcher.png` | PNG, 96x96, RGBA |
| `android/mipmap-xxhdpi/ic_launcher.png` | PNG, 144x144, RGBA |
| `android/mipmap-xxxhdpi/ic_launcher.png` | PNG, 192x192, RGBA |
| `store-assets/playstore.png` | PNG, 512x512, RGBA |
| `store-assets/appstore.png` | PNG, 1024x1024, RGBA |
| `icon-master/vibesync-icon-master-2048.png` | PNG, 2048x2048, RGBA |
## Build integration status

Android mipmap density assets are referenced through a generated Gradle resource-copy task. The iOS Xcode host references the supplied AppIcon asset catalog. The adaptive Android foreground is not used without its design-approved background. Desktop icon configuration remains absent until desktop-specific exports are supplied.
