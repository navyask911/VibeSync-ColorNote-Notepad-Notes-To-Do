# VibeSync Architecture

**Status:** Phase 1 Step 1 baseline. Kotlin Multiplatform + Compose Multiplatform is selected; compatibility conditions and the SQLCipher desktop blocker are recorded in [ADR 0001](adr/0001-multiplatform-framework.md).

## Architectural principles

1. **Local-first:** domain data is stored and processed on the device.
2. **No account requirement:** core note-taking does not depend on an identity service.
3. **Offline-capable:** editing, search, checklist operations, and reminder scheduling must work without a network connection.
4. **Encrypted at rest:** the application database uses SQLCipher AES-256, with its key protected by the platform.
5. **Platform adapters:** notifications, widgets, key storage, billing, and advertising are accessed through narrow platform interfaces.
6. **Privacy by construction:** note content never enters an advertising or measurement payload.
7. **Testable boundaries:** domain logic is testable without UI, OS services, or store connections.

## Multiplatform stack

| Layer | Preferred direction | Responsibilities / constraints |
|---|---|---|
| App UI and shared logic | **Kotlin Multiplatform + Compose Multiplatform (selected)** | Shared domain and Compose UI; platform-specific entry points and OS adapters |
| Evaluated alternative | Flutter | Technically viable for the same targets; not selected. See ADR 0001. |
| Relational persistence | SQLite + SQLCipher + FTS5 | Local relational data, AES-256 encryption at rest, full-text search, explicit migrations |
| Data access | AndroidX SQLite KMP interfaces + BundledSQLiteDriver for capability probes | FTS5 probe added to shared tests; SQLCipher remains a platform-specific encrypted driver, not interchangeable with ordinary SQLite |
| Key protection | Android Keystore / Apple Keychain / Windows DPAPI / Linux Secret Service or KWallet | No key in source, logs, or plaintext beside the database; report the actual protection level |
| Reminders and widgets | Native platform adapters | OS-local notifications and home-screen widgets; capability varies by platform |
| Advertising | AdMob + UMP | Free tier only; NPA default; bottom-feed adaptive banner only |
| Purchases | Play Billing / StoreKit 2 | Annual Premium entitlement and restore flow; store-provided localized pricing |
| Localization | Typed 52-entry locale catalog and runtime selection state | English fallback is active; non-English translations are not yet supplied |

### Stack decision gate

Kotlin Multiplatform with Compose Multiplatform is the preferred starting point because the product requires shared domain behavior plus Android, Apple, and desktop UI targets. Before scaffolding, Phase 1 must record a short architecture decision record that verifies current library support for SQLCipher/FTS5 and all target platforms. If the secure SQLite or platform integration requirements cannot be met reliably, compare Flutter as a complete alternative. Do not build two app stacks or silently replace the chosen framework mid-phase.

## Logical layers

~~~text
Platform application shells
  ├── Android app entry / OS adapters
  ├── iOS app entry / OS adapters
  └── Desktop app entry / OS adapters
             |
             v
Shared presentation state and use cases
             |
             v
Domain models and repository interfaces
             |
             v
Local data repositories
  ├── SQLCipher SQLite database
  │     ├── Notes and checklist records
  │     ├── Tags and note-tag relations
  │     ├── Local reminders and revisions
  │     └── FTS5 search index
  ├── Encrypted user-controlled backup files
  └── Platform secure-key provider
             |
             v
Narrow platform services
  ├── Local notifications / widgets
  ├── Play Billing / StoreKit 2
  └── Free-only AdMob + UMP
~~~

The domain layer must not import advertising, billing, or UI framework types. Store and ad callbacks are translated into domain-level entitlement and display state.

## Local relational schema

All schema objects below belong to the device-local encrypted database. Use foreign keys, explicit migrations, and transactional updates. Timestamps should use UTC epoch milliseconds unless a timezone-aware rule is specifically required.

### notes

| Column | Purpose |
|---|---|
| id | Integer primary key used by SQLite and FTS5 |
| note_uuid | Stable UUID for backup/import identity |
| title | Note title; empty string allowed |
| body | Text-note body |
| kind | text or checklist |
| color_key | One of the nine sticky palette tokens |
| is_pinned | Pinned state |
| is_archived | Archive state |
| trashed_at_ms | Nullable timestamp; non-null means in Trash |
| created_at_ms | Creation timestamp |
| updated_at_ms | Last content or metadata update |
| search_text | Transactionally maintained searchable projection for checklist/tag text where supported |

### checklist_items

| Column | Purpose |
|---|---|
| id | Primary key |
| item_uuid | Stable UUID for import/export |
| note_id | Foreign key to notes.id, cascade only when the parent note is permanently deleted |
| text | Checklist item text |
| position | User-defined order |
| is_checked | Completion state |
| created_at_ms, updated_at_ms | Local timestamps |
| checked_at_ms | Nullable completion timestamp |

### reminders

| Column | Purpose |
|---|---|
| id | Primary key |
| note_id | Foreign key to the note |
| fire_at_utc_ms | Next scheduled instant |
| timezone_id | Timezone for calendar-based repeat behavior |
| repeat_rule | Nullable local repeat rule |
| is_enabled | User enable/disable state |
| os_notification_id | Identifier used to update/cancel the OS notification |
| last_fired_at_ms | Nullable delivery record |

### tags

id is the primary key; tag_uuid is a stable import/export identifier; name is unique under the product's case/normalization rules; created_at_ms records creation.

### note_tags

Composite primary key (note_id, tag_id) with foreign keys to notes and tags. Deleting a relation must not delete either parent record.

### local_revisions

Store a local snapshot of note content and relevant checklist state, associated with note_id, revision_no, and created_at_ms. This table is the basis for Premium's **90-day** local version history. Revision creation and retention cleanup must be transactional. Revisions are not uploaded or synced.

### notes_fts (FTS5)

Use an FTS5 virtual table with an external-content or content projection strategy for note title, body, and the maintained searchable text. Its row identifier must match notes.id. Insert, update, and delete triggers (or equivalent repository transactions) must keep the index consistent. Rebuild and integrity-check procedures are required for migrations and recovery.

~~~sql
CREATE VIRTUAL TABLE notes_fts USING fts5(
  title,
  body,
  search_text,
  content='notes',
  content_rowid='id'
);
~~~

The exact trigger SQL and FTS5 tokenizer are implementation decisions; include tests for Unicode, punctuation, diacritics, and 52-language search behavior. Checklist item text must be reflected in the searchable projection or an explicitly tested companion index.

## Save and retention behavior

- **Auto-save:** debounce edits for 300 ms after the most recent change, then persist a transaction. UI state must clearly distinguish pending, saved, and failed writes.
- **Trash:** retain trashed notes for 30 days, then permanently purge them according to a deterministic cleanup policy.
- **Premium revisions:** retain local snapshots for 90 days. Expired revisions are deleted locally.
- **Backup/export:** explicit user action; create a consistent snapshot without removing or mutating the original library.
- **Restore/import:** validate the archive, schema version, and note identifiers before applying changes. Report duplicates and partial failures rather than silently overwriting data.

## Key-management flow

The database key is generated or derived according to an approved security design. It is wrapped or protected by the platform secure-key facility; the raw key is not stored in the database directory.

~~~text
First launch / protected storage setup
        |
        v
Generate database key (cryptographically secure random source)
        |
        v
Wrap or protect key with platform facility
        |
        +--> Android: Android Keystore (hardware-backed where available)
        |
        +--> iOS/macOS: Keychain; Secure Enclave-backed operations where supported
        |
        +--> Windows: DPAPI (OS/user-bound protection)
        |
        +--> Linux: Secret Service / KWallet (provider-dependent)
        |
        v
Store protected key reference / wrapped material
        |
        v
Open SQLCipher database with key in protected memory
        |
        v
Clear transient key buffers when practical; never log key material
~~~

A biometric prompt authorizes access to a protected key; biometrics are not themselves the encryption key. DPAPI must not be described as guaranteed hardware-backed storage. Linux must not silently store the key in plaintext if a secure provider is unavailable.

## Ad-gating architecture

Premium status must be loaded and resolved **before AdMob SDK initialization**.

~~~text
Application process starts
        |
        v
Load local protected entitlement cache
        |
        v
Refresh entitlement with platform store APIs when available
        |
        v
Resolve isPremium
        |
        +-----------------------------+
        |                             |
      TRUE                          FALSE
        |                             |
        v                             v
Do not initialize AdMob         Initialize UMP consent flow
Do not make ad requests         with NPA as default
        |                             |
        v                             v
Premium UI / Pro utilities      Initialize AdMob only when allowed
                                      |
                                      v
                              Show one adaptive banner
                              at bottom of main feed only
~~~

Requirements:

- The gate is centralized and fail-safe: unresolved or invalid entitlement must not accidentally create a Premium ad-free claim.
- Premium must bypass the advertising initialization code path, not merely hide the banner view.
- Free ads are limited to the bottom of the main feed. No interstitials or full-screen ads during editing, checklist manipulation, reminders/alarms, backup/restore, or other user-critical flows.
- Ad requests must not include note, checklist, tag, reminder, or backup content.
- Tests must assert that Premium causes zero SDK initialization and zero ad requests.

## Platform boundaries

Use interfaces for SecureKeyStore, LocalDatabase, ReminderScheduler, WidgetBridge, PurchaseProvider, EntitlementStore, ConsentProvider, and AdDisplay. Implement each with platform-specific adapters. Unsupported OS capabilities must be clearly reported rather than represented by nonfunctional controls.


## Phase 1 Step 1 module boundaries

| Module / path | Ownership |
|---|---|
| shared/ | Common domain/presentation foundation, shared Compose UI, typed theme/palette tokens, language catalog, repository interfaces, and multiplatform tests. Platform implementations are added through source sets only when their capability is verified. |
| apps/android/ | Android application entry point, Android lifecycle/permission adapters, generated mipmap resources from branding/android/mipmap-*/, and Android SQLCipher dependency/smoke test. |
| apps/ios/ | SwiftUI/Xcode host, Compose Multiplatform UIViewController bridge, and reference to branding/ios/Assets.xcassets. SQLCipher.swift is configured as a Swift Package dependency. |
| apps/desktop/ | Compose Desktop JVM entry point for Windows, macOS, and Linux. No desktop icon configuration exists because the required desktop exports are not supplied. |
| docs/adr/ | Architecture decisions and compatibility evidence. |

Domain code must not directly import Android, UIKit, Swing, billing SDK, or advertising SDK types. OS services and protected storage remain behind interfaces.

## Framework and toolchain baseline

| Component | Baseline |
|---|---|
| Kotlin Multiplatform / Kotlin compiler | 2.5.0 |
| Compose Multiplatform | 1.13.0 |
| Android Gradle Plugin | 9.4.1 |
| Gradle | 9.8.1 |
| Xcode | 27.0 |
| Android compile SDK | 37.1 (API 37, minor API level 1) |
| Android target SDK | 36 |
| iOS deployment target | 14.0 |
| Desktop | 64-bit JVM targets; platform minimums follow Compose Multiplatform 1.13.0 |

The KMP compatibility guide lists Kotlin 2.5.0 with Gradle 8.14–9.8.1, AGP 8.8.2–9.4.1, and Xcode 27.0. The scaffold uses the upper supported Gradle/AGP versions and Xcode 27.0. Compose Multiplatform 1.13.0 requires Android compile SDK 37.1 and min SDK 24. KMP uses the dedicated com.android.kotlin.multiplatform.library plugin for the shared Android target rather than the legacy Android target DSL.

## SQLite, FTS5, and SQLCipher compatibility assessment

### Ordinary SQLite / FTS5 capability

The project depends on AndroidX SQLite 2.7.1 and sqlite-bundled. Google's KMP driver matrix documents BundledSQLiteDriver for Android, iOS, Mac, Linux, and JVM Desktop. A common test creates an FTS5 virtual table, inserts a document, and performs a MATCH query. This tests the bundled SQLite FTS5 capability; it does not prove that the same database is encrypted.

### SQLCipher encrypted database

| Platform | Configured integration | Verification state |
|---|---|---|
| Android | Official Community Edition net.zetetic:sqlcipher-android:4.22.0 AAR; instrumentation smoke test creates an encrypted database and exercises FTS5 | Test is in the scaffold; CI result pending |
| iOS | Official SQLCipher.swift Swift Package at 4.21.0 (latest stable Swift package tag observed) | Package/project build is pending CI; encrypted runtime test still required |
| Windows / macOS / Linux Desktop (JVM) | No SQLCipher JVM Community Edition driver is selected | Blocked pending an approved native/JVM bridge and distribution/licensing decision |

SQLCipher's official integration matrix lists Android Community Edition and Apple Community Edition integrations. It documents native Windows C/C++ and Linux shared/static library integration paths, while the Java JDBC integration is marked Enterprise Only. A Compose Desktop JVM process therefore needs a supported native bridge or an approved Enterprise JDBC license; the current scaffold does not claim that a Community Edition JVM adapter is available.

SQLCipher 4.22.0 is the selected evaluation baseline. SQLCipher 5.0.0-rc.1 is a release candidate and is not used in this scaffold. Actual FTS5 availability must be verified inside each SQLCipher binary with the platform smoke tests; a build flag in upstream source is not proof that a packaged binary includes FTS5.

### Data safety gate

- The current shared FTS5 tests use an in-memory database only; no note data is persisted unencrypted.
- SQLCipher Android is a testable dependency and the app module dependency only; the production repository/database implementation is not yet created.
- The iOS package is configured as a native dependency; the encrypted database service/key lifecycle is not implemented yet.
- Desktop note persistence must not use plain SQLite as a fallback. Do not implement persistent notes on Desktop until the SQLCipher bridge and key lifecycle are approved and tested.
- Android Keystore, Apple Keychain, Windows DPAPI, and Linux secret-store adapters remain follow-up implementation work after the database compatibility gate.

## Design tokens and localization foundation

The common module contains typed identifiers for the three themes and the nine sticky-note colors. The color values are initial design tokens and require visual/accessibility review for contrast and product-owner approval. Theme switching is local UI state in the scaffold.

LanguageCatalog contains 52 unique BCP-47 tags. The selector switches language state at runtime. English strings are the only supplied translations; any missing locale key falls back to English. Durable preference storage and the complete translation catalog are not part of this scaffold.

## Branding references

- Android's build task copies only the supplied mipmap density PNGs from branding/android into generated resource directories. The adaptive foreground is not used because its matching background is still needed from design.
- The iOS Xcode project references branding/ios/Assets.xcassets and selects AppIcon as the app icon asset.
- Desktop icon settings are intentionally absent until Windows .ico, macOS .icns/iconset, and Linux PNG exports are provided.
