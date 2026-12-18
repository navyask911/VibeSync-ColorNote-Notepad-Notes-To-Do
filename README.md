# VibeSync: ColorNote Notepad, Notes & To-Do

**Useful by design. Private by principle.**

VibeSync is a planned local-first notes and checklist workspace for Android and iOS. Desktop is a future option. Its product promise is simple: keep personal notes on the device, make everyday organization useful, and keep advertising separate from the act of writing.

**Publisher:** VibeSyncro Technologies Pvt Ltd · [vibesyncro.com](https://vibesyncro.com)

[![Platforms](https://img.shields.io/badge/platforms-Android%20%7C%20iOS-4169e1)](#platforms)
[![Architecture](https://img.shields.io/badge/architecture-100%25%20Local--First-228b22)](#zero-cloud-zero-telemetry)
[![Telemetry](https://img.shields.io/badge/app%20telemetry-zero-228b22)](#zero-cloud-zero-telemetry)
[![License](https://img.shields.io/badge/license-proprietary-lightgrey)](LICENSE)

> **Status: Phase 3 Step 1 is merged; Phase 3 Step 2 — Android home-screen widgets — is in implementation on `phase3/step2-widgets`.** The Quick Sticky, pinned-note, and scrollable-checklist widgets use the existing SQLCipher database through `NotesRepository`. Android CI is the only gate; iOS source remains preserved but unverified/manual-only, and Desktop is deferred.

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

## Zero-Cloud, Zero-Telemetry

VibeSync is designed as a local-first product:

- Notes, checklist items, tags, reminders, revisions, and the app's working database stay on the user's device.
- There is no account requirement and no cloud note-storage service in the product design.
- The app does not include product analytics, usage telemetry, or note-content tracking.
- Backups and exports are initiated and controlled by the user.
- The Free tier is the exception to the no-network principle: AdMob may make advertising requests. Those requests are disclosed in [Privacy](PRIVACY.md). Ad requests must never contain note or checklist content.
- Premium must not initialize the advertising SDK or make ad-network requests.

These are release requirements, not claims of already-verified runtime behavior. Before publication, the implementation must pass dependency, network-traffic, and privacy-disclosure reviews.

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
├── docs/
│   ├── adr/
│   │   └── 0001-multiplatform-framework.md
│   ├── ARCHITECTURE.md
│   ├── PRODUCT.md
│   ├── ROADMAP.md
│   ├── MONETIZATION.md
│   ├── FAQ.md
│   └── pages/
│       ├── index.md
│       └── app-ads.txt.example
└── .github/
    └── workflows/
~~~

The Android and iOS application shells and shared module contain the current local-first product foundations. Android Phase 3 Vault authentication and Phase 4 Step 1 encrypted backup/import are complete; Phase 4 Step 2 Android monetization is developed on its dedicated branch and remains subject to PR review. Desktop is retained as a future option but is not an active build or test target.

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
| [Landing page draft](docs/pages/index.md) | Static-site-ready content for vibesyncro.com/vibesync |
| [Privacy policy](PRIVACY.md) | Consumer-facing data handling policy |
| [Security policy](SECURITY.md) | Supported versions and vulnerability reporting |
| [Contributing](CONTRIBUTING.md) | Branching, commits, review, and documentation lint |
| [License](LICENSE) | Proprietary license terms |
| [Changelog](CHANGELOG.md) | Project changes |

## Branding & Icon Assets

The official supplied icon artwork is verified under [`branding/`](branding/). Android launcher density PNGs are copied into generated build resources, and the iOS Xcode project references the supplied `AppIcon.appiconset`. Desktop icon configuration remains deferred because no desktop icon exports were supplied. See [branding/README.md](branding/README.md).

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
