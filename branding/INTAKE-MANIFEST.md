# New icon asset intake manifest

Source archive supplied by maintainer: `AppIcons.zip` (repository root on
`main`, source commit `4695209cb06f72cbe461dd1f3ad21d47560f23bc`).

The local archive used for checksum calculation has the same Git blob SHA-1
as `main:AppIcons.zip` (`28f23c7c6f9693e1edccea9146c04a52f01c6790`), confirming
the same archive bytes. The SHA-256 values below were calculated from the
mapped PNG files and cross-checked against the Git blob SHA values and byte
sizes of the committed files in binary commit
`d59612144ee3704b6616f75cc29ee3e39ed5edde`.

Canonical master selection: archive `appstore.png` (1024×1024), committed as
`branding/icon-master/vibesync-icon-master-1024.png`. The same source bytes
are also committed as `branding/store-assets/appstore.png`.

**Status:** all nine binary assets are committed and verified at their final
repository paths. Dimensions and SHA-256 checksums are recorded below.

| Archive source path | Repository destination path | Dimensions | Upload status | SHA-256 |
|---|---|---:|---|---|
| `appstore.png` | `branding/icon-master/vibesync-icon-master-1024.png` | 1024×1024 | Verified; committed | `56f466fc293345e683b1acb25348f7dbc5d69f88d1c1b05f7d65938bf1a62e09` |
| `android/adaptive-foreground.png` | `branding/android/adaptive-foreground.png` | 1024×1024 | Verified; committed | `0a76fbc5dd5c82d0f52917c9c702182b50c7c801caf0bd61a11b16d2f991dfbb` |
| `android/mipmap-mdpi/ic_launcher.png` | `branding/android/mipmap-mdpi/ic_launcher.png` | 48×48 | Verified; committed | `a922bccac472e683af17b76b6b18583c8957dec3a760f8ed2c13f139307dfd90` |
| `android/mipmap-hdpi/ic_launcher.png` | `branding/android/mipmap-hdpi/ic_launcher.png` | 72×72 | Verified; committed | `4d416e49e99591120b469646be193b0468fbef2cc85cac6a4b701e09f075ace8` |
| `android/mipmap-xhdpi/ic_launcher.png` | `branding/android/mipmap-xhdpi/ic_launcher.png` | 96×96 | Verified; committed | `d40e538cceafd5aaee7f3bb2e64736faf6349639bc40556b83d0ff8c0358eb66` |
| `android/mipmap-xxhdpi/ic_launcher.png` | `branding/android/mipmap-xxhdpi/ic_launcher.png` | 144×144 | Verified; committed | `8ce0ff0e37ede7f1f84c95ea8ad24b239f30b7b1bbd73e4cf3d4fe83ea8cb408` |
| `android/mipmap-xxxhdpi/ic_launcher.png` | `branding/android/mipmap-xxxhdpi/ic_launcher.png` | 192×192 | Verified; committed | `00fa4b4d0800927b06584bc4d8c12f18881968ecbd8aca1c0eb940b10e549086` |
| `playstore.png` | `branding/store-assets/playstore.png` | 512×512 | Verified; committed | `4fef67359b87419ff49e8b821e265bbf371d187b39a071a16ddae0eb4b835eec` |
| `appstore.png` | `branding/store-assets/appstore.png` | 1024×1024 | Verified; committed | `56f466fc293345e683b1acb25348f7dbc5d69f88d1c1b05f7d65938bf1a62e09` |

No `ic_launcher_round` entry is included: it is not present in the supplied
archive, and the Android manifest does not declare `android:roundIcon`.

The adaptive foreground is an intake/export asset. The current Android Gradle
copy task copies only `mipmap-*/*.png`; it does not currently wire adaptive
icon XML or a background color resource.

The temporary `.github/workflows/extract-app-icons.yml` workflow was used only
to stage the nine binary assets and is removed in the subsequent text-only
cleanup commit.
