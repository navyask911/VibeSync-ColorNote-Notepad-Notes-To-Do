# VibeSync Notes branding assets

## Provenance and canonical source

The maintainer supplied the new VibeSync Notes icon pack as the session archive
`AppIcons(1).zip`. This intake does not restore or reuse artwork from the
deleted historical `branding/` directory.

The canonical master choice is the archive's `appstore.png` (1024×1024).
After manual upload, its repository destination is:

`branding/icon-master/vibesync-icon-master-1024.png`

The archive also contains platform exports. Their exact source-to-destination
mapping and dimensions are recorded in [INTAKE-MANIFEST.md](INTAKE-MANIFEST.md).
All binary destinations are pending manual maintainer upload. Checksums must
be filled in from the uploaded repository files; none are asserted here.

## Android resource wiring

The Android application currently declares `android:icon="@mipmap/ic_launcher"`.
The `copyBrandingLauncherIcons` Gradle task copies only PNGs matching
`mipmap-*/*.png` from `branding/android` into
`apps/android/build/generated/branding/res`.

The task therefore expects these files:

- `branding/android/mipmap-mdpi/ic_launcher.png` — 48×48
- `branding/android/mipmap-hdpi/ic_launcher.png` — 72×72
- `branding/android/mipmap-xhdpi/ic_launcher.png` — 96×96
- `branding/android/mipmap-xxhdpi/ic_launcher.png` — 144×144
- `branding/android/mipmap-xxxhdpi/ic_launcher.png` — 192×192

The separately supplied `branding/android/adaptive-foreground.png` is retained
as an intake asset. The current copy task does not consume it, and the current
manifest does not reference an adaptive icon XML, a round icon, or an adaptive
background color. Adaptive-icon wiring is deliberately not changed here.

## Reproducible generation

The script [tools/generate-icons.py](tools/generate-icons.py) uses Pillow to
generate the five density PNGs and a centered transparent adaptive foreground
from the canonical master. It does not create or replace the master artwork.

Install Pillow and run from the repository root:

```bash
python3 -m pip install Pillow
python3 branding/tools/generate-icons.py
```

To specify an alternate master or adaptive foreground scale:

```bash
python3 branding/tools/generate-icons.py \
  --master branding/icon-master/vibesync-icon-master-1024.png \
  --adaptive-scale 0.66
```

The script rejects missing or non-square/non-1024 master inputs. It writes only
Android derivative PNGs; it does not upload binaries, generate iOS assets, or
modify app configuration.

## Platform status

- Android: density launcher PNG upload is pending; the current manifest and
  Gradle resource-copy task are documented above.
- Store: Play Store and App Store marketing images are pending manual upload.
- iOS: AppIcon asset-catalog re-intake is deferred and is not part of this
  Android restoration.
- Desktop: icon exports remain deferred.

Contact: admin@vibesyncro.com
