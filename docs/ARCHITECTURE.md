# VibeSync Architecture

**Status:** Phase 0 target architecture; final stack decision must be recorded before Phase 1 implementation.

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
| App UI and shared logic | Kotlin Multiplatform + Compose Multiplatform | Shared domain and presentation state; platform-specific entry points and capability adapters |
| Alternative | Flutter | A mutually exclusive alternative, not a parallel second UI stack; only select through a Phase 1 ADR |
| Relational persistence | SQLite + SQLCipher + FTS5 | Local relational data, AES-256 encryption at rest, full-text search, explicit migrations |
| Data access | Shared repository interfaces with a multiplatform SQLite adapter | Verify SQLCipher and FTS5 support on Android, Apple platforms, Windows, macOS, and Linux |
| Key protection | Android Keystore / Apple Keychain / Windows DPAPI / Linux Secret Service or KWallet | No key in source, logs, or plaintext beside the database; report the actual protection level |
| Reminders and widgets | Native platform adapters | OS-local notifications and home-screen widgets; capability varies by platform |
| Advertising | AdMob + UMP | Free tier only; NPA default; bottom-feed adaptive banner only |
| Purchases | Play Billing / StoreKit 2 | Annual Premium entitlement and restore flow; store-provided localized pricing |
| Localization | Shared resource catalog with runtime locale selection | 52 target languages; English fallback; locale change without reinstall |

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
