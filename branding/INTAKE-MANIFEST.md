# New icon asset intake manifest

Source archive supplied by maintainer: `AppIcons(1).zip`.

Canonical master selection: archive `appstore.png` (1024×1024), to be uploaded
as `branding/icon-master/vibesync-icon-master-1024.png`.

**Status:** all binary uploads are pending manual maintainer upload. The paths
below are reserved destinations, not claims that the binary files are present.

| Archive source path | Repository destination path | Dimensions | Upload status | SHA-256 |
|---|---|---:|---|---|
| `appstore.png` | `branding/icon-master/vibesync-icon-master-1024.png` | 1024×1024 | Pending manual upload | To be filled after upload |
| `android/adaptive-foreground.png` | `branding/android/adaptive-foreground.png` | 1024×1024 | Pending manual upload | To be filled after upload |
| `android/mipmap-mdpi/ic_launcher.png` | `branding/android/mipmap-mdpi/ic_launcher.png` | 48×48 | Pending manual upload | To be filled after upload |
| `android/mipmap-hdpi/ic_launcher.png` | `branding/android/mipmap-hdpi/ic_launcher.png` | 72×72 | Pending manual upload | To be filled after upload |
| `android/mipmap-xhdpi/ic_launcher.png` | `branding/android/mipmap-xhdpi/ic_launcher.png` | 96×96 | Pending manual upload | To be filled after upload |
| `android/mipmap-xxhdpi/ic_launcher.png` | `branding/android/mipmap-xxhdpi/ic_launcher.png` | 144×144 | Pending manual upload | To be filled after upload |
| `android/mipmap-xxxhdpi/ic_launcher.png` | `branding/android/mipmap-xxxhdpi/ic_launcher.png` | 192×192 | Pending manual upload | To be filled after upload |
| `playstore.png` | `branding/store-assets/playstore.png` | 512×512 | Pending manual upload | To be filled after upload |
| `appstore.png` | `branding/store-assets/appstore.png` | 1024×1024 | Pending manual upload | To be filled after upload |

No `ic_launcher_round` entry is included: it is not present in the supplied
archive, and the Android manifest does not declare `android:roundIcon`.

The adaptive foreground is an intake/export asset. The current Android Gradle
copy task copies only `mipmap-*/*.png`; it does not currently wire adaptive
icon XML or a background color resource.

After each manual upload, calculate SHA-256 from the exact committed bytes and
replace the corresponding checksum placeholder. Do not fill checksums from
archive filenames, assumptions, or regenerated outputs.
