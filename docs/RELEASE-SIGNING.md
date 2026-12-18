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

The workflow preflight checks all four signing secrets by presence only in both modes. In `build_mode=production`, it also requires all three production Actions variables. In `build_mode=test-smoke`, those production variables are not required. Missing required settings cause the preflight step and workflow run to **fail with a non-zero exit**; the signed-build job is not silently skipped on a green run. The job summary reports the selected mode, the non-secret input value, missing setting names (never values), and the exact reason the build did not start. No secret or variable value is printed.

## Automated production release from a version tag

The workflow listens for pushes to version tags matching `v*`. A tag push
is a `push` event, not a `workflow_dispatch`, so it has no `build_mode`
input. Preflight intentionally selects `production` for every event other
than `workflow_dispatch`; a tag push therefore always uses production
AdMob/Billing configuration and the unchanged Gradle production guard.

A production tag run requires all four signing secrets and all three
production Actions variables. If any required setting is missing, preflight
exits non-zero and the workflow fails before keystore decoding or release
packaging. The run summary reports `build_mode=production` and the
preflight result without displaying any secret or variable values.

The `test-smoke` mode remains manual-only by design. It is accepted only
for `workflow_dispatch` from `refs/heads/main`; the preflight rejects
test-smoke on tag pushes and on every other event/ref. Do not create
test-mode tags. Production pushes to `main` remain enabled as an existing
trigger; no new trigger is added by this release-tag path.

### Tag and publish a production build

Start from the local `main` branch at the exact commit intended for
release. Confirm the release version and version code are ready under the
For the current Android release, verify the Gradle identity before tagging: `applicationId` is `com.vibesyncNotepad.android`, the Android namespace remains `com.vibesync.android`, `versionName` is `1.1.0`, and `versionCode` is `2`. A tag is only a release selector; it does not change these Gradle values.

checklist, then choose a new, unused version tag. For the example release
tag `v1.1.0`, run:

```sh
git switch main
git pull --ff-only origin main
git tag v1.1.0 && git push origin v1.1.0
```

Pushing the tag starts **Android Signed Release** automatically in
production mode; no workflow UI action or `build_mode` input is needed.
Confirm the run summary says `build_mode=production` and
`Preflight result: READY`. A tag such as `v1.1.0` is a Git release
selector only: this automation does not edit or derive Gradle
`versionName` or `versionCode` from the tag, so verify those app values
separately before publishing.

For a tag named `v1.1.0`, the uploaded artifact is named
`vibesync-android-production-v1.1.0-<run-number>`. It contains the signed
release APK and AAB from the same Gradle build. Download the artifact from
that successful Actions run and verify both signatures before distribution:

```sh
apksigner verify --verbose --print-certs path/to/app-release.apk
jarsigner -verify -verbose -certs path/to/app-release.aab
```

`apksigner` verifies the APK; `jarsigner` verifies the signed AAB.
Compare the reported signer certificate fingerprint with the publisher's
approved upload certificate. After validating the expected package and
version metadata, upload the verified **AAB** to the correct Play Console
release track. The APK is for local installation/device verification.
Never upload a `TEST-ADS-DEVICE-SMOKE` artifact to Play Console.

### Tag-build cache and retry behavior

Tag builds execute the same signed job as manual and main-push builds.
They restore the existing Gradle dependency cache in read-only mode (only
`main` can write the cache) and use the same bounded retry: at most three
Gradle attempts, with 20-second and 40-second backoffs, only after a failed
repository GET/HEAD request followed by HTTP 429 or 5xx. Compilation,
configuration, signing, and other non-transient failures are not retried.

## Test-only signed device-smoke build (never for Play Console)

Use one unambiguous workflow selection; there is no second boolean to coordinate:

1. Open GitHub **Actions**.
2. Select **Android Signed Release**.
3. Select **Run workflow**.
4. Set the branch to **main**.
5. Set the single **build_mode** choice to **test-smoke**.
6. Select **Run workflow** to start the manual dispatch.

The exact input is `build_mode=test-smoke`. This mode is accepted only for
manual dispatch from `main`. Push and tag runs remain production mode.

The workflow supplies only Google's exact official test AdMob IDs:
app ID `ca-app-pub-3940256099942544~3347511713` and banner unit ID
`ca-app-pub-3940256099942544/6300978111`. Gradle receives
`-PallowTestAds=true` and still requires those exact IDs plus an empty
Play Billing public key. The test artifact is labeled
`TEST-ADS-DEVICE-SMOKE`; it is for local device smoke-testing only and
**must never be uploaded to Play Console**.

The blank Billing key means the existing `GooglePlayPurchaseVerifier`
returns no verified purchase. Real purchase verification, purchase
activation, and restore testing remain unavailable until the actual Play
Console RSA public key and product configuration are supplied. The app does
not simulate or fake a successful purchase; treat test-mode Billing as
unverified.

## Production mode and fail-closed preflight

`build_mode=production` is the safe default for manual dispatch. Pushes to
`main` and `v*` tags are also always production mode. Production requires
the four signing secrets and all three production Actions variables. The
Gradle production guard remains unchanged: without `-PallowTestAds=true`,
Google test AdMob IDs and a blank Billing key are rejected before release
packaging.

Run #3 (workflow run `50253224179`) demonstrated why a green preflight with
a skipped build is insufficient: the dispatch was evaluated as production,
the three production variable names were reported missing, and the signed
build job was skipped even though the preflight job concluded successfully.
The revised workflow uses one `build_mode` choice and exits non-zero for an
invalid/missing mode or any missing required setting. The workflow run now
fails loudly, and its summary states the selected mode, missing setting
names, and why no build started. No secret or Actions variable values are
printed.

For a local test-only release build, provide the four signing environment
variables described below and explicitly run:

```sh
gradle :apps:android:assembleRelease :apps:android:bundleRelease \
  -PallowTestAds=true \
  -PvibesyncAdmobAppId=ca-app-pub-3940256099942544~3347511713 \
  -PvibesyncAdmobBannerUnitId=ca-app-pub-3940256099942544/6300978111 \
  -PvibesyncPlayBillingPublicKey=
```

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

The separate **Android Signed Release** workflow runs for pushes to
`main`, version tags matching `v*`, or an explicit `workflow_dispatch`.
Manual dispatch has one choice input, `build_mode`, with `production` as
the default and `test-smoke` as the explicit device-test option. Ordinary
pull-request validation does not invoke this workflow. A missing required
secret or production variable fails preflight with a non-zero exit; the
summary names the missing settings without exposing their values.

The signed job decodes the keystore into the runner's temporary directory with
restricted file permissions, builds the release APK and AAB, and uploads only
those build outputs. On a version-tag build, the artifact name includes the
sanitized tag and run number (for example,
`vibesync-android-production-v1.1.0-<run-number>`). An `always()` cleanup
step removes the temporary keystore after success or failure. The keystore
itself is never uploaded.


### Signed-release dependency resilience

The signed-release workflow uses `gradle/actions/setup-gradle@v4` with Gradle
User Home dependency caching enabled. Downloaded Gradle dependencies are
restored between runs and the cache can be updated by runs on `main`; runs
from other refs, including version tags, are cache-read-only. No signing secrets or keystore files
are included in the Gradle cache. The project does not currently enable
Gradle's configuration cache, so this change does not turn it on.

The signed APK/AAB build retries up to three times only when Gradle output
shows a failed repository GET/HEAD request followed by HTTP 429 or 5xx, with
20-second and 40-second delays between attempts. Other Gradle failures
(including compilation, configuration, and signing errors) fail immediately.
Retrying happens inside the existing build step: the keystore is decoded only
once before the build, remains runner-local, and is removed by the same
`if: always()` cleanup step.

Run #6 (`50273314466`) on `main` commit `413e3800` demonstrated the need for
this protection: preflight and keystore decoding passed in `test-smoke` mode,
but Maven Central returned HTTP 429 while Gradle resolved Gson, Tink, OkHttp,
and Guava. The build produced no APK/AAB, artifact upload was skipped, and
the temporary keystore cleanup ran. This change retries that specific class
of transient repository throttling without retrying genuine build failures.

### Maven Central mirror and HTTP 429 resilience

Both `pluginManagement.repositories` and
`dependencyResolutionManagement.repositories` in `settings.gradle.kts`
put Google's Maven Central mirror first:

`https://maven-central.storage-download.googleapis.com/maven2/`

Gradle checks repositories in declaration order. The mirror is first so
dependencies hosted on Maven Central are fetched from Google's mirror before
Maven Central can throttle the request. A repository miss (HTTP 404) lets
Gradle continue to the next repository; the existing `google()`,
`mavenCentral()`, and (for plugin resolution) `gradlePluginPortal()`
repositories remain available as fallbacks. Do not move `mavenCentral()`
ahead of the mirror: exhausting retries against a rate-limited first
repository can fail resolution before a later fallback is consulted.

Run #6 (`50273314466`) received Maven Central HTTP 429 responses while
resolving Gson, Tink, OkHttp and Guava. Repeated retries against the same
throttled endpoint can worsen or prolong rate limiting. Prefer the mirror
as the primary route; retain PR #17's Gradle dependency cache and bounded
429/5xx retry as defense in depth rather than as the primary remedy.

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
