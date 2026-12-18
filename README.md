# VibeSync: ColorNote Notepad, Notes & To-Do

**Useful by design. Private by principle.**

VibeSync is a local-first notes and checklist workspace with an Android implementation. iOS source remains present but is deferred and unverified in this Android-only pass; Desktop is a future option. Notes stay on the device, while Free advertising and store-purchase SDK behavior is disclosed separately.

**Publisher:** VibeSyncro Technologies Pvt Ltd · [vibesyncro.com](https://vibesyncro.com)

[![Platforms](https://img.shields.io/badge/platforms-Android%20%7C%20iOS-4169e1)](#platforms)
[![Architecture](https://img.shields.io/badge/architecture-Local--First-228b22)](#local-notes-no-cloud-sync)
[![License](https://img.shields.io/badge/license-proprietary-lightgrey)](LICENSE)

> **Status: Phase 1–4 Android steps are merged. Phase 5 — Android privacy audit, OEM/RTL QA hardening and store release preparation — is in review on `phase5/audit-release`.** Android CI is the only automatic gate for this pass. iOS remains manual/skipped and unverified; Desktop is deferred.

## Product at a glance

### Editors
- Fast text notes and actionable checklists.
- Automatic local saving with a 300 ms idle debounce.
- Wiki-style `[[Note Title]]` links with local autocomplete, clickable navigation, and derived backlinks.
- Android voice-to-note using the OS on-device speech recognizer only; an offline language pack is required and no cloud speech fallback is used.
- Reorderable checklist items, pinning, and straightforward note management.
- User-initiated sharing and export; the saved original remains in the local library.

### Themes & 9-color sticky palette
- Three VibeSyncro visual themes: **Privacy Clarity**, **Cyber Secure**, and **Safety Warmth**.
- Nine sticky-note colors for visual grouping, with readable foreground contrast.
- Theme choice and note color are separate: changing the app theme does not rewrite note colors.

### Views & Search
- Notes and checklist views, grid/list presentation, pinned and archived views.
- Full-text search designed around SQLite FTS5.
- Tags, sorting, and a Trash area with a 30-day retention window.

### Local Reminders & Widgets
- Device-scheduled reminders and repeat rules; no server scheduler.
- Platform home-screen widgets where the operating system supports them.
- Reminder permission and delivery states are visible to the user.

### Vault Security & Backups
- SQLCipher AES-256 database encryption target.
- Platform-protected key storage: Android Keystore, Apple Keychain, Windows DPAPI, and a native secure-secret provider on Linux.
- User-controlled backup and restore; no automatic note upload.
- Premium local version history retained for 90 days.

### Monetization
- **Free:** core note-taking and checklist experience, with a single adaptive banner at the bottom of the main feed.
- **Premium:** ₹299/year India reference price, ad-free, with PDF export, scheduled local backups, custom hex themes/typography, individual-note Vault lock creation and 90-day local version history.
- No interstitial ads during editing, while a reminder/alarm is active, or as a blocking step in a user workflow.

## Platforms

| Target | Planned support | Platform integrations |
|---|---|---|
| Android | Phone and tablet | Android Keystore, local notifications/widgets, Play Billing, AdMob + UMP |
| iOS | iPhone and iPad | Keychain, local notifications/widgets, StoreKit 2, AdMob + UMP |
| Desktop | Future option; deferred | Not built, tested, or CI-gated in the current phase |

## Architecture overview

| Concern | Foundation direction |
|---|---|
| Shared application | Kotlin Multiplatform + Compose Multiplatform is the preferred baseline; record the final decision in a Phase 1 ADR. Flutter is an alternative only if that ADR justifies changing direction. |
| Persistence | SQLite with SQLCipher encryption and FTS5 full-text indexing |
| Key protection | Android Keystore; Apple Keychain; Windows DPAPI; Linux Secret Service/KWallet or another native secure store |
| Advertising and consent | AdMob + UMP; Free tier only, Non-Personalized Ads as the default configuration |
| Purchases | Google Play Billing on Android; StoreKit 2 on Apple platforms |
| Shared domain | Local repositories, typed models, migration-aware database access, and platform adapters for OS capabilities |

See [Architecture](docs/ARCHITECTURE.md) and [ADR 0001](docs/adr/0001-multiplatform-framework.md) for the selected stack, module boundaries, database capability assessment, and remaining blockers.

## Local Notes, No Cloud Sync

VibeSync is designed as a local-first product:

- Notes, checklist items, tags, reminders, revisions, and the working database stay on the user's device.
- There is no account requirement and no publisher-operated cloud note-storage or note-sync service.
- VibeSync does not add a separate product-analytics or crash-reporting product. The Free-tier GMA SDK itself may collect app-interaction and diagnostic signals described in Google's SDK disclosure; see [Privacy](PRIVACY.md) and [PLAY-DATA-SAFETY.md](docs/PLAY-DATA-SAFETY.md).
- Backups and exports are initiated and controlled by the user. A file the user explicitly shares to another app is then subject to the recipient app's handling.
- Free invokes UMP/GMA only after the entitlement and consent gates. Ad request builders must never receive note or checklist content.
- Premium-first startup skips UMP and GMA and creates no ad request. Google Play Billing still refreshes store entitlement/product information.

The Phase 5 source review is recorded in [PRIVACY-AUDIT.md](docs/PRIVACY-AUDIT.md). It is not a substitute for a controlled network capture of the final release binary.

## Repository layout

~~~text
.
├── README.md
├── LICENSE
├── PRIVACY.md
├── SECURITY.md
├── CONTRIBUTING.md
├── CHANGELOG.md
├── .editorconfig
├── .gitignore
├── apps/
│   ├── android/
│   ├── ios/
│   └── desktop/
├── shared/
├── branding/
│   ├── icon-master/
│   ├── android/
│   │   ├── adaptive-foreground.png
│   │   └── mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/
│   ├── store-assets/
│   ├── tools/
│   │   └── generate-icons.py
│   ├── README.md
│   └── INTAKE-MANIFEST.md
├── docs/
│   ├── adr/
│   │   └── 0001-multiplatform-framework.md
│   ├── ARCHITECTURE.md
│   ├── PRODUCT.md
│   ├── ROADMAP.md
│   ├── MONETIZATION.md
│   ├── FAQ.md
│   ├── PRIVACY-AUDIT.md
│   ├── PLAY-DATA-SAFETY.md
│   ├── STORE-LISTING.md
│   ├── RELEASE-CHECKLIST.md
│   ├── app-ads.txt.template
│   └── pages/
│       ├── index.md
│       └── app-ads.txt.example
└── .github/
    └── workflows/
~~~

The Android application includes the merged navigation, editor, reminder, widget, Vault, backup/import and Phase 4 monetization work. Phase 5 Android privacy, onboarding and release preparation is under PR review. iOS source remains unverified/manual for this pass; Desktop is deferred.

## Roadmap

- **Phase 1 — Scaffolding:** agree the multiplatform architecture, create the app shells, shared domain boundaries, database foundation, design tokens, localization framework, and Android navigation shell.
- **Phase 2 — Core notes:** implement text notes, checklists, auto-save, colors, themes, views, tags, search, and Trash.
- **Phase 3 — Productivity and protection:** add local reminders, widgets, Vault, encrypted user-controlled backups, and local version history.
- **Phase 4 — Premium and migration:** add purchase entitlements, strict ad gating, localized storefront pricing, 52-language runtime switching, and the one-click offline ColorNote importer.
- **Phase 5 — Hardening and release:** complete cross-platform QA, accessibility, data migration, security/privacy verification, store disclosures, and release readiness.

## Documentation

| Document | Purpose |
|---|---|
| [Product specification](docs/PRODUCT.md) | Feature scope, palette, themes, localization, and Free/Premium target |
| [Architecture](docs/ARCHITECTURE.md) | Selected stack, module boundaries, database compatibility, key management, and ad gating |
| [ADR 0001](docs/adr/0001-multiplatform-framework.md) | Formal KMP/Compose Multiplatform decision and platform compatibility findings |
| [Roadmap](docs/ROADMAP.md) | Phase 1–5 objectives, deliverables, and implementation guidance |
| [Monetization](docs/MONETIZATION.md) | Subscription entitlement design and ad policy |
| [FAQ](docs/FAQ.md) | Common user questions |
| [Privacy audit](docs/PRIVACY-AUDIT.md) | Android request-boundary and SDK findings |
| [Play Data Safety](docs/PLAY-DATA-SAFETY.md) | Provider-aware disclosure preparation |
| [Store listing](docs/STORE-LISTING.md) | Play short/full copy and feature highlights |
| [Release checklist](docs/RELEASE-CHECKLIST.md) | Android CI, physical QA and signed release gates |
| [app-ads.txt template](docs/app-ads.txt.template) | External publisher ID template; not production-ready |
| [Landing page draft](docs/pages/index.md) | Static-site-ready content for vibesyncro.com/vibesync |
| [Privacy policy](PRIVACY.md) | Consumer-facing data handling policy |
| [Security policy](SECURITY.md) | Supported versions and vulnerability reporting |
| [Contributing](CONTRIBUTING.md) | Branching, commits, review, and documentation lint |
| [License](LICENSE) | Proprietary license terms |
| [Changelog](CHANGELOG.md) | Project changes |

## Branding & Icon Assets

The maintainer supplied a new VibeSync Notes icon pack in `AppIcons(1).zip`. Its 1024×1024 `appstore.png` is designated as the canonical master and is intended for `branding/icon-master/vibesync-icon-master-1024.png`; the binary upload is pending. Android Gradle copies the five density PNGs under `branding/android/mipmap-*/*.png` into generated launcher resources. The separately supplied adaptive foreground and store images are tracked in the intake manifest but are not consumed by the current launcher-resource copy task. iOS icon import and Desktop icon exports remain deferred; no deleted artwork is restored. See [branding/README.md](branding/README.md) and [branding/INTAKE-MANIFEST.md](branding/INTAKE-MANIFEST.md).

## Licensing

VibeSync is proprietary software owned by **VibeSyncro Technologies Pvt Ltd**. All rights are reserved. Viewing this public repository does not grant permission to use, modify, distribute, or incorporate its contents. See [LICENSE](LICENSE).

## Source-of-truth note

The roadmap Markdown pack and the “updated with ads and pro 299” PDF referenced for this task were not available in the files accessible during this documentation pass. This bootstrap follows the requirements supplied in the task brief. The exact PDF Sections A–D, page-7 comparison rows, and original phase prompt tips must be reconciled when those source files are supplied; see the verification notes in [Product](docs/PRODUCT.md) and [Roadmap](docs/ROADMAP.md).



## Phase 4 Step 2 — Android monetization implementation status

The current Android implementation branch is `phase4/step2-ads-premium`. It adds Google Play Billing for `vibesync_premium_annual` (₹299/year India reference), Free-only AdMob with UMP consent and NPA banner requests, protected local entitlement caching, the Premium upgrade/restore screen, and Premium feature gates. Android is the only automatic CI gate for this step. iOS source remains unchanged, manual/skipped and unverified; Desktop remains out of scope.

The only app-manifest permission added explicitly for monetization is INTERNET. The manifest also declares Google advertising-ID and Play Billing permissions. There are no location permissions for ads. Note content and search/checklist data remain local and are not supplied to Billing, UMP or AdMob.



The Free-tier GMA Next-Gen SDK has its own data-processing behavior for ad delivery and measurement; Non-Personalized Ads does not disable all SDK data processing. VibeSync does not add a separate Firebase Analytics, app-analytics, telemetry or crash-reporting SDK. Review the current GMA Next-Gen SDK disclosure before release. The protected Premium cache provides a 365-day annual offline-continuity window refreshed by successful Play ownership checks.



Android refreshes its protected offline Premium cache from the latest successful Google Play active-ownership check; the original subscription signup timestamp does not change on renewal. The no-backend design cannot learn about later refunds, revocations or cancellation changes while the device is offline.



The Android manifest removes the legacy Mobile Ads startup provider so no ad SDK initializer runs before the app resolves Premium and completes UMP consent. Android instrumentation checks this merged-manifest condition.
