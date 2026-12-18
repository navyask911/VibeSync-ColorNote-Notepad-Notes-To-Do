# VibeSync Architecture

**Status:** Android Phase 1–4 implementation is merged; Phase 5 Android privacy/onboarding/store-readiness changes are under review. Kotlin Multiplatform + Compose Multiplatform is selected; compatibility conditions are recorded in [ADR 0001](adr/0001-multiplatform-framework.md). This pass gates Android only; iOS is present but unverified/manual and Desktop remains deferred.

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
| Data access | Shared repository over a SQLCipher-only `SqlDatabase` interface | Android and iOS application persistence uses SQLCipher; BundledSQLiteDriver is limited to `:memory:` test fixtures |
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

All tables are stored inside the device-local SQLCipher database. Schema version is tracked with SQLite \`PRAGMA user_version\`; migrations and multi-table editor writes run in transactions. Timestamps are UTC epoch milliseconds.

### \`notes\`

| Column | Type / constraint |
|---|---|
| \`id\` | TEXT UUID primary key |
| \`type\` | TEXT, \`TEXT\` or \`CHECKLIST\` |
| \`title\` | TEXT, not null, defaults to empty |
| \`body_cipher\` | BLOB, not null; body bytes remain inside the SQLCipher-encrypted database |
| \`color_id\` | TEXT, not null |
| \`is_pinned\`, \`is_locked\` | INTEGER boolean flags |
| \`status\` | TEXT, \`ACTIVE\`, \`ARCHIVED\`, or \`TRASH\` |
| \`created_at\`, \`updated_at\` | INTEGER UTC epoch milliseconds |
| \`deleted_at\` | Nullable INTEGER UTC epoch milliseconds |

Index: \`(status, is_pinned, updated_at)\`.

### Child and organization tables

- \`checklist_items\`: UUID \`id\`; \`note_id\` references \`notes(id) ON DELETE CASCADE\`; \`content\`, \`is_checked\`, \`sort_order\`, and \`updated_at\`.
- \`reminders\`: UUID \`id\`; \`note_id\` references \`notes(id) ON DELETE CASCADE\`; \`trigger_at\`, \`reminder_type\` (\`ALARM\` or \`PIN\`), nullable \`rrule\`, and \`is_active\`. Step 2 stores reminder records only; it does not implement an alarm or notification engine.
- \`tags\`: UUID \`tag_id\` primary key and unique, case-insensitive \`name\`.
- \`note_tags\`: composite primary key \`(note_id, tag_id)\`; both foreign keys cascade on parent deletion.
- \`local_revisions\`: UUID \`rev_id\`; \`note_id\` references \`notes(id) ON DELETE CASCADE\`; BLOB \`snapshot_cipher\` and \`saved_at\`.

### \`notes_fts\` (FTS5)

The FTS5 virtual table indexes \`title\`, the note body, and \`checklist_text\`. It uses \`unicode61 remove_diacritics 2\`. Repository transactions replace the relevant FTS row whenever a note or checklist item changes; permanent note deletion removes the FTS row and relies on foreign-key cascades for child tables. Search executes locally and returns FTS5 snippets with \`<mark>\` highlight delimiters.

**Encryption boundary:** SQLCipher encrypts database pages, including the notes table, FTS index, and revision blobs. \`body_cipher\` and \`snapshot_cipher\` are BLOB column names, not a claim that these payloads are independently encrypted before SQLCipher; neither is written to an ordinary SQLite persistence file. Searchable body text exists in the FTS projection only inside the unlocked SQLCipher database.

~~~sql
CREATE VIRTUAL TABLE notes_fts USING fts5(
  note_id UNINDEXED,
  title,
  body,
  checklist_text,
  tokenize = 'unicode61 remove_diacritics 2'
);
~~~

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
| apps/android/ | Android application entry point, Android lifecycle/permission adapters, generated launcher mipmap resources copied from `branding/android/mipmap-*/*.png`, and Android SQLCipher dependency/smoke test. |
| apps/ios/ | SwiftUI/Xcode host, Compose Multiplatform UIViewController bridge, and iOS-specific capability adapters. Re-intake of the iOS AppIcon asset catalog is deferred and is not part of this Android icon restoration. SQLCipher.swift is configured as a Swift Package dependency. |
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

AndroidX SQLite 2.7.1 and `sqlite-bundled` are test-only dependencies. The shared test fixture opens only `:memory:`; it is never used by Android/iOS application persistence. The production database abstraction has no ordinary SQLite implementation.

### SQLCipher encrypted database

| Platform | Configured integration | Verification state |
|---|---|---|
| Android | Official Community Edition net.zetetic:sqlcipher-android:4.22.0 AAR; shared repository opens the SQLCipher file using an Android Keystore-wrapped 256-bit key | Runtime instrumentation covers CRUD, FTS5, FK cascades, cold-open timing, encrypted header/content, and reopen |
| iOS | SQLCipher.swift 4.21.0 SwiftPM package imported into the KMP Apple target; key stored in a device-only Apple Keychain item | Simulator runtime test opens/reopens the encrypted DB, exercises FTS5, checks the file header, and records cold-open timing |
| Desktop (future option) | Not implemented in this step | Deferred; no Desktop persistent database target is built or tested |

The current implementation uses the supported Android and Apple SQLCipher integration paths only. Desktop persistence is deferred and is not part of this step's implementation or CI.

SQLCipher 4.22.0 is the selected evaluation baseline. SQLCipher 5.0.0-rc.1 is a release candidate and is not used in this scaffold. Actual FTS5 availability must be verified inside each SQLCipher binary with the platform smoke tests; a build flag in upstream source is not proof that a packaged binary includes FTS5.

### Data safety gate

- BundledSQLiteDriver is used only by test fixtures that open `:memory:`; it is not a production driver or fallback.
- Android persistence uses SQLCipher and a random 256-bit database key wrapped with AES/GCM by Android Keystore. Missing Keystore keys or invalid wrapped payloads fail closed.
- iOS persistence calls the SQLCipher.swift C API through Kotlin SwiftPM import and stores the 256-bit database key in a device-only Keychain item. SQLCipher initialization or key errors fail closed.
- Android and iOS runtime tests inspect the encrypted file header/content, reopen the database, and measure cold-open query latency.
- Desktop persistent notes are out of scope for this step. No Desktop target, persistence gate, bridge, JDBC driver, or plaintext fallback is built or tested.
- Windows DPAPI and Linux secure-secret adapters are not implemented in this step.

## Design tokens and localization foundation

The common module contains typed identifiers for the three themes and the nine sticky-note colors. The color values are initial design tokens and require visual/accessibility review for contrast and product-owner approval. Theme switching is local UI state in the scaffold.

LanguageCatalog contains 52 unique BCP-47 tags. The selector switches language state at runtime. English strings are the only supplied translations; any missing locale key falls back to English. Durable preference storage and the complete translation catalog are not part of this scaffold.

## Branding references

- Android's `copyBrandingLauncherIcons` task copies only `branding/android/mipmap-*/*.png` into `build/generated/branding/res`. `AndroidManifest.xml` references `@mipmap/ic_launcher`; no `ic_launcher_round`, adaptive XML, or adaptive-background resource is expected by this task. The supplied `branding/android/adaptive-foreground.png` is retained as an intake asset for a future adaptive-icon wiring change, not consumed by the current copy task.
- The canonical 1024×1024 master is staged for `branding/icon-master/vibesync-icon-master-1024.png`; binary intake remains pending maintainer upload. Store images are listed in `branding/INTAKE-MANIFEST.md`.
- Re-intake of the iOS AppIcon asset catalog is deferred. Desktop icon settings are intentionally absent until Windows .ico, macOS .icns/iconset, and Linux PNG exports are provided.


## Phase 1 Step 2 implementation boundary

The Step 2 shared repository supports local note, checklist-item, reminder-record, tag, tag-relation, and revision CRUD. It exposes invalidation-backed Kotlin Flows and FTS5 highlight snippets. Autosave coalesces editor snapshots for 300 ms and commits note/checklist/FTS replacement in one transaction. Screen-exit and app-background hooks explicitly flush pending snapshots; Android blocks activity stop until registered sessions flush, while the iOS scene-phase bridge starts the shared flush path.

The bounded undo/redo command stack is per active editor session. No text/checklist editor UI, alarm engine, reminder scheduler, widget, Vault UI, backup flow, import flow, monetization integration, or later-phase workflow is implemented here.


## Current implementation scope — Phase 1 Step 2

The active implementation and CI scope is **Android and iOS only**. The shared Kotlin Multiplatform module builds only Android and iOS targets; Desktop (Windows, macOS, and Linux) is a future option and is not built, tested, or gated in this step. Desktop persistent notes are out of scope, not a current blocker. ADR 0002 remains Proposed and untouched; no Desktop SQLCipher bridge or commercial integration is selected. The no-plaintext-persistence-fallback rule remains universal.


## Phase 1 Step 3 — Android navigation shell

The Android application entry point hosts an Android-scoped Compose navigation shell. It reuses the existing shared theme catalog, 9-color sticky-note tokens, 52-entry language catalog, and Step 2 `NotesRepository`; iOS files and the iOS CI condition are not changed by this step.

### Top-level route map

| Destination | Stable route | Step 3 behavior |
|---|---|---|
| Notes Feed | `vibesync://notes` | Read-only list from `NotesRepository.observeNotes(ACTIVE)`; tapping a row opens a note-specific placeholder route |
| Calendar View | `vibesync://calendar` | Placeholder |
| Archive | `vibesync://archive` | Placeholder |
| Trash Bin | `vibesync://trash` | Placeholder |
| Backup & Vault | `vibesync://backup-vault` | Placeholder; no backup, restore, Vault, or biometric feature |
| Settings | `vibesync://settings` | Runtime theme and language selectors |

A specific note is addressable at `vibesync://notes/{noteId}`. The Android activity accepts the `vibesync` custom URI scheme and forwards the route to the shell. The route model is platform-neutral so later Android entry points can construct a route without depending on the UI implementation.

### Adaptive navigation and state

- Widths below 600 dp use a Material 3 bottom navigation bar; wider phone/tablet windows use a navigation rail.
- The selected destination and visited-route history are stored in a saveable navigation state. System Back pops a previously visited route; when there is no prior route, the shell leaves Back unhandled so Android exits normally.
- A `rememberSaveableStateHolder` provider is keyed by destination, preserving each tab's saveable screen state, including the Notes Feed scroll position, while another tab is visible.
- The current tab remains selected when a note-specific route is open. A note deep link starts with Notes Feed as its Back parent.

### Placeholder boundary

Only Notes Feed queries the existing local repository, and it does so read-only. Locked notes are rendered as “Locked note” rather than exposing their title. Calendar, Archive, Trash, Backup & Vault, and note-detail destinations contain placeholder content only. This step does not add editor controls, reminder scheduling, widgets, backup/restore, Vault, billing, ads, cloud storage, account services, telemetry, analytics, or crash reporting.

The shell applies the currently selected Privacy Clarity, Cyber Secure, or Safety Warmth theme. Note cards reuse the existing nine sticky-note color tokens. The Settings destination keeps the current runtime language selector; strings without supplied translations continue to fall back to English.


## Phase 2 Step 1 — Android editor boundary

The Android note-detail route `vibesync://notes/{noteId}` now opens the ruled text or smart checklist editor selected by the existing note record. The Notes Feed exposes create-new entry points for both note types. Both editors read and save through the existing `NotesRepository`; `AutoSaveEngine` remains the single 300 ms debounce/flush path.

The editor snapshot writes note fields, persisted text-format flags, checklist rows, checklist completion state, and the FTS projection in the existing SQLCipher transaction. Schema migration is additive: v1→v2 adds the checklist completion flag and v2→v3 adds the text-format field. Existing encrypted note content is not copied to an ordinary SQLite database.

Reminder and lock controls only write existing reminder records and the stored lock flag. No alarm scheduler, notification engine, Vault authentication, biometric gate, or background protection flow is implemented in this step. The rich feed presentation of checklist completion is left for Phase 2 Step 2. The multi-layout feed, color filters, search, wiki-links, voice, Desktop, cloud, telemetry, analytics, advertising, and purchases are not added here.

The Android editor uses the current three-theme and nine-color catalogs and receives the shell's runtime language selection. iOS source is preserved but not built or tested in this pass; the iOS workflow remains manual-only.


## Phase 2 Step 2 — Android feed and organization boundary

The Android Notes Feed now queries the existing SQLCipher-backed `NotesRepository` through a typed feed query. Search executes against the existing `notes_fts` FTS5 virtual table and returns the existing `<mark>`-delimited snippets; color and tag predicates are intersected in the same SQL query. No additional search index, database, or plaintext persistence path is introduced.

The feed presentation has Compact List, Detailed List, and adaptive Sticky Grid states. A pinned group is separated from the standard group; sorting supports color, modified date, created date, alphabetical title, and next reminder record time. Color counts and tag counts are derived from the existing `notes`, `tags`, and `note_tags` tables.

Batch color, pin, archive, and soft-delete operations update the existing note rows in SQLCipher transactions. Archive and Trash navigation destinations are repository-backed. Trash preserves the original `deleted_at` timestamp, displays a 30-day remaining count, restores by clearing the trash timestamp, and permanently purges expired records or all records after explicit Empty Trash confirmation. Permanent deletion also removes the FTS row and relies on existing child-table foreign-key cascades.

Locked notes remain masked in feed layouts and search results: note titles, body snippets, tags, and checklist details are not returned to presentation. Phase 3 Step 3 adds a guarded editor route, local biometric/PIN authentication, per-note Keystore key binding, and an app-level lifecycle lock; see the Phase 3 Step 3 architecture section below. Completed checklist titles use the persisted Step 1 is_complete flag and display a line-through; detailed and grid cards also show progress from existing checklist rows.

All feed UI is Android-scoped. Shared repository query and mutation logic uses the same portable SQL database interface, while Android runtime persistence remains SQLCipher-only. The automatic pull-request gate remains Android assemble plus SQLCipher/FTS5 instrumentation; the iOS job remains manual-only and is not claimed as verified. At the Phase 2 Step 2 checkpoint, Phase 3 reminder engine/widgets/Vault authentication and Phase 4 backup/ads/purchases were not included. Subsequent Android implementation details are tracked in the Phase 3 sections below; cloud storage, accounts, telemetry, and analytics remain excluded.
## Phase 2 Step 3 — Android wiki-links and on-device voice boundary

Wiki-link syntax remains ordinary text inside the existing encrypted note body. `WikiLinkParser` is pure shared code; `NotesRepository` resolves target titles, filters autocomplete candidates, and derives incoming backlinks by scanning the existing local `notes` rows. No link table, backlink index, second search index, FTS schema change, or database migration is introduced. A missing, renamed, trashed, locked, or ambiguous target is represented as unresolved; title-only syntax deliberately does not guess between duplicate titles. Resolved links navigate through the existing `vibesync://notes/{noteId}` route.

The Android editor owns the Compose autocomplete, styled link presentation, backlink footer, microphone permission prompt, and voice transcript insertion. Voice capture is delegated only to Android's on-device `SpeechRecognizer` factory on supported OS versions, with `EXTRA_PREFER_OFFLINE`; the generic recognizer factory and cloud speech APIs are not used. The application requests `RECORD_AUDIO` at the point of use and declares the speech recognition service query. If the on-device recognizer or requested offline language pack is unavailable, the UI directs the user to system voice settings and does not fall back online. No `INTERNET` permission, analytics, telemetry, crash, advertising, or purchase SDK is added.

Step 3 keeps schema version 3, the existing SQLCipher database, and the existing `notes_fts` virtual table. Wiki parsing and backlinks are local code paths; Android instrumentation covers autocomplete filtering/insertion/navigation, backlink and unresolved-target behavior, permission denial, offline-pack absence, recognizer errors, fake-recognizer transcript insertion, and the app permission boundary. iOS remains manual/skipped and Desktop remains out of scope; Phase 3 alarms, widgets, and Vault authentication are not implemented.


## Phase 3 Step 1 — Android OS-native local alarms and calendar

The Android reminder engine is a platform adapter over the existing Step 2 `reminders` rows in the schema-v3 SQLCipher database. The record's `trigger_at`, `reminder_type`, `rrule`, and `is_active` fields remain the source of truth; no parallel scheduler database, reminder table, or migration is introduced. Recurrence metadata (including local wall-clock anchor and timezone identifier) is encoded in the existing nullable `rrule` field. The lunar choice is explicitly the Android ICU Chinese lunisolar calendar.

Exact-time alarms use `AlarmManager.setExactAndAllowWhileIdle(RTC_WAKEUP)`. The app requests the user-manageable `SCHEDULE_EXACT_ALARM` permission and checks `canScheduleExactAlarms()`; it does not declare `USE_EXACT_ALARM`, which is reserved for narrow core alarm/calendar use cases. Android 13+ notification delivery requires the runtime `POST_NOTIFICATIONS` permission. Permission denial and disabled notification settings leave the reminder record local and visible in the editor but report that delivery is unavailable; the UI can open the relevant system settings.

The action receiver renders high-priority alarm notifications with OS-managed sound/vibration and 10-minute, 30-minute, 1-hour, Tomorrow, and Mark Done actions. Persistent pins post an ongoing notification with Mark Done. Locked note titles remain masked in notification content. Reboot, wall-clock, timezone, and exact-alarm-permission changes run a recovery planner over the saved reminder rows; no persisted alarm state is stored outside the reminders table.

`setExactAndAllowWhileIdle` improves delivery through Doze but does not override Android's idle-mode quotas or guarantee zero-delay delivery in every battery-saver state. Notification sound, vibration, visibility, and delivery may also be controlled by OS settings, notification channels, and device policy. These OS limitations are surfaced in product/QA documentation rather than hidden behind a guarantee.

The Android Calendar destination now reads note creation dates and active reminder trigger dates from the existing repository. It renders colored date dots, opens a day drawer with that day's local notes/tasks and reminder entries, and creates a journal note whose stored `created_at` is the selected local day. The Backup & Vault destination remains a placeholder; widgets, Vault/biometric authentication, backups, advertising, and purchases remain outside this step.

Android instrumentation tests cover preset/custom picker behavior, recurrence calculations, snooze intervals, injected exact-alarm permission and scheduling outcomes, notification action presentation, reboot recovery planning, existing schema-v3 reminder persistence, manifest permission/receiver declarations, calendar date dots/day drawer, and journal date persistence. Actual device notification presentation, physical reboot, exact-alarm settings handoff, and Doze/battery-saver behavior still require physical-device QA. The automatic PR gate remains Android assemble plus SQLCipher/FTS5 instrumentation; iOS remains manual-only/skipped and is not claimed as verified. No `apps/ios`, `shared/src/iosMain`, or Desktop platform source paths are changed. The shared `commonMain` `NotesRepository` adds a generic date-aware note-creation helper used by the Android journal UI; iOS shared-source compilation remains unverified in this pass.


## Phase 3 Step 2 — Android home-screen widgets

Android widgets use the platform `RemoteViews` / `AppWidgetProvider` API rather than Glance. This avoids adding a second Compose widget runtime to the existing Compose Multiplatform application and keeps launcher integration native to the Android application module. The checklist uses a `ListView` collection supplied by a manifest-registered `RemoteViewsService`; each row uses the collection's pending-intent template and fill-in intent to request a local checklist toggle. Providers support launcher update, resize, and delete callbacks. The list is capped at 100 rows per widget refresh to bound Binder work.

All note content is read and written through one process-scoped `AndroidNotesContainer` that owns the app's existing `AndroidEncryptedDatabase` connection and `NotesRepository`. The app shell, widget providers, action receiver, and collection service resolve the same in-memory store in the default Android app process; the widget path does not open or close another SQLCipher connection or derive another key. Widget preferences contain only widget IDs and small configuration values (note ID, quick-create note type, and sticky color). The single-note widget resolves only active pinned notes and renders the palette color token associated with the note. The checklist widget resolves active checklist notes and calls the existing repository upsert to persist a toggle; the parent app's repository invalidation hook sends explicit local refresh broadcasts to registered providers. Quick Sticky calls the existing `NotesRepository.createNote()` entry point and opens the resulting note route.

Locked note states are checked before returning widget text or checklist items. A locked note returns only a `Locked Note` display state and its sticky color; body, title, and checklist item text are not supplied to the renderer. If SQLCipher cannot be opened during a refresh, the provider renders its empty/fail-closed state rather than retaining previously rendered note text. This is display masking only; there is no Vault authentication, biometric prompt, or new key lifecycle.

The original widget step did not alter schema v3, add a persistence dependency, or add the Android INTERNET permission. Phase 3 Step 3 adds an additive schema migration for a Keystore binding table; widget code continues to use the same shared SQLCipher handle. Automated Android tests cover pinned-note/color binding, checklist toggle persistence across database reopen, quick-create repository behavior and note routing, locked-state masking, repository-triggered widget refresh callbacks, manifest provider/service declarations, and the absence of `INTERNET`. iOS is manual/skipped and unverified. Desktop widgets and Desktop persistence remain deferred. Launcher-specific rendering, resize, process-restart, and actual home-screen interaction still require physical Android-device QA.


## Phase 3 Step 3 — Android biometric lock and per-note Vault

The Android app keeps one process-scoped AndroidNotesContainer as the sole owner of the SQLCipher connection and NotesRepository. The Vault never opens another database connection and does not create a parallel note store. The schema advances additively from version 3 to version 4 with note_vault_keys, keyed by note_id and holding only a Keystore alias, AES-GCM nonce, encrypted note-ID-bound challenge, and creation timestamp. Existing v1 and v2 migrations continue sequentially through v3 before the v4 migration is applied.

For each locked note, Android generates a non-exportable AES-256 key in Android Keystore under an alias derived from a hash of the note ID. A random challenge is AES-GCM sealed with the note ID as associated data and its nonce/ciphertext are stored inside SQLCipher. The editor gate verifies the binding before delivering note content. A missing row, orphaned alias, alias mismatch, malformed nonce/tag, missing Keystore key, or failed GCM authentication is a hard failure: keys are not silently regenerated. One-time provisioning creates bindings for notes that were locked by the earlier display-only Step 2 flag. Deleting a note removes the binding row through its foreign key and stale per-note aliases are cleaned during startup.

The existing body_cipher bytes are not encrypted again. SQLCipher encrypts the database pages containing note titles, bodies, checklist rows, the notes_fts projection, revisions, and the new key-binding table. The per-note key authenticates a note-ID-bound vault binding and the app requires successful user authentication before opening the editor. This preserves the existing SQLCipher format and FTS5 search behavior for unlocked notes, avoids double-encryption/indexing conflicts, and does not expose locked-note snippets: locked search matches remain shield entries with no title/body/checklist preview rendered.

Master PINs are 4 or 6 digits. The app derives a 256-bit verifier with PBKDF2-HMAC-SHA256 (600,000 iterations and a fresh 16-byte salt). Android Keystore does not provide a general arbitrary-byte secret store, so the derived verifier envelope is AES-GCM wrapped by a non-exportable Keystore AES key; only the wrapped envelope is saved in app-private preferences. The PIN itself and raw derived verifier are not persisted. The app applies increasing local delays after repeated incorrect entries. Fingerprint and strong face biometrics use AndroidX BiometricPrompt with a per-use-authenticated Keystore AES-GCM CryptoObject; weak/unavailable/no-enrollment biometric states use the PIN path. Biometric templates remain OS-controlled and are not read by the app.

App-level lock can be enabled in Settings and offers background timeouts of immediately, 1, 5, or 15 minutes. The activity records background time and checks it on resume; a cold launch with app lock enabled begins behind the authentication screen. A locked note route, including a widget/deep-link launch, is guarded before the editor can read or display its body. The feed, Search, Calendar day drawer, and widgets continue to render only a shield for locked notes. Checklist widget actions reject locked parents.

The repository continues to contain no plaintext SQLite persistence fallback, publisher-operated cloud note storage, user account or note-sync path. Android declares INTERNET for Play Billing and the Free UMP/GMA path. No separate app analytics or crash-reporting product is integrated; GMA itself processes ad-related interaction and diagnostic signals under Google's disclosure. Premium-first startup bypasses UMP/GMA but still refreshes Play Billing entitlement/product state. iOS source is unchanged and unverified; Desktop remains out of scope. Android instrumentation and real biometric/Keystore hardware QA are reported separately; emulator results do not establish StrongBox/TEE availability or a real sensor prompt's behavior.



## Phase 5 Android network and SDK boundary

The Android source audit and request-boundary findings are recorded in [PRIVACY-AUDIT.md](PRIVACY-AUDIT.md). Billing uses store product/purchase information; UMP uses consent request/state; GMA receives app/ad configuration and NPA extras only. The note-content repositories and local file/reminder/widget paths do not hand note text, checklists, search terms, reminders, filenames or backup bytes to those builders. This is a source review, not a packet-capture guarantee. The Android build adds a resolved debug/release runtime dependency deny-list for standalone analytics, telemetry and crash SDKs; review its output for every dependency update.
