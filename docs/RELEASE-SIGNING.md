# Android Release Signing

Android release APKs and App Bundles are signed with the publisher-owned upload
keystore. Signing material is supplied through GitHub Actions secrets and is
never stored in this repository.

## Required GitHub repository secrets

Configure these four secrets under **Settings → Secrets and variables → Actions → Secrets**:

| Secret | Purpose |
|---|---|
| `KEYSTORE_BASE64` | Base64-encoded upload keystore |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Upload-key alias |
| `KEY_PASSWORD` | Upload-key password |

## Required GitHub repository variables

The following production identifiers and public key are configuration values, not signing secrets. Configure them under **Settings → Secrets and variables → Actions → Variables**:

| Variable | Purpose |
|---|---|
| `VIBESYNC_ADMOB_APP_ID` | Production AdMob application ID (not a Google test ID) |
| `VIBESYNC_ADMOB_BANNER_UNIT_ID` | Production Home Feed banner unit ID (not a Google test ID) |
| `VIBESYNC_PLAY_BILLING_PUBLIC_KEY` | Play Console license public key |

The workflow checks all seven required inputs by presence only before decoding the keystore. It maps the four secrets to the signing environment and the three variables to the Gradle production-monetization validation. No input values are printed.

Configure all four secrets under **Settings → Secrets and variables → Actions**:

| Secret | Purpose |
|---|---|
| `KEYSTORE_BASE64` | Base64-encoded keystore file |
| `KEYSTORE_PASSWORD` | Keystore/store password |
| `KEY_ALIAS` | Alias of the release signing key |
| `KEY_PASSWORD` | Password for the selected key |

The Android Gradle release build reads the following environment variables:

- `VIBESYNC_KEYSTORE_PATH`
- `VIBESYNC_KEYSTORE_PASSWORD`
- `VIBESYNC_KEY_ALIAS`
- `VIBESYNC_KEY_PASSWORD`

A release build fails with a clear configuration error when one of these values
is absent or the keystore file is not readable. Debug assembly and Android
instrumentation do not require signing material.

## CI behavior

The separate **Android Signed Release** workflow runs for pushes to `main`,
version tags matching `v*`, or an explicit `workflow_dispatch`. It checks
whether all four secrets exist before starting the signed-build job. Ordinary
pull-request validation does not invoke this workflow.

The signed job decodes the keystore into the runner's temporary directory with
restricted file permissions, builds the release APK and AAB, and uploads only
those build outputs. An `always()` cleanup step removes the temporary
keystore after success or failure. The keystore itself is never uploaded.

## Local release build

Set the four `VIBESYNC_*` environment variables in the local build environment,
point `VIBESYNC_KEYSTORE_PATH` at a locally protected keystore file, and run:

```sh
gradle :apps:android:assembleRelease :apps:android:bundleRelease
```

Do not put the keystore, passwords, or environment files in the repository.
The repository ignore rules cover common keystore and local environment files.

## Rotation and recovery

1. Generate a replacement upload keystore and key alias using a trusted,
   offline environment. Store at least one encrypted backup in an access-
   controlled location.
2. Update all four GitHub repository secrets together so they refer to the
   same replacement keystore and key.
3. Run **Android Signed Release** manually and verify the signed APK/AAB before
   using the replacement key for a release.
4. Preserve the previous keystore securely for builds and verification of
   older releases. Never delete the only recoverable copy.

**Important:** changing the signing identity can prevent existing Android
installations from accepting an update. When Play App Signing is enabled,
rotate the upload key through the supported Play Console upload-key reset
process; do not casually replace the app-signing key. Confirm the applicable
Play Console signing configuration before rotating production credentials.

Security questions: **admin@vibesyncro.com**.
