# Android local backups, restore, import, and export

**Scope:** Android implementation for Phase 4 Step 1. iOS source is not gated or verified in this pass; Desktop is out of scope.

## Portable encrypted archive

The .vibesync archive has a fixed 43-byte authenticated header followed by AES-GCM ciphertext and its 16-byte authentication tag. Multi-byte integers are big-endian.

| Offset | Length | Value |
|---:|---:|---|
| 0 | 8 | ASCII magic VIBESYNC |
| 8 | 2 | Archive format version: unsigned integer 1 |
| 10 | 1 | KDF ID 1: PBKDF2-HMAC-SHA256 |
| 11 | 4 | PBKDF2 iteration count: 600000 |
| 15 | 16 | Fresh SecureRandom salt |
| 31 | 12 | Fresh AES-GCM nonce |
| 43 | remainder | AES-256-GCM ciphertext followed by a 128-bit GCM authentication tag |

The complete 43-byte header is supplied as AES-GCM additional authenticated data. The payload is UTF-8 JSON (payload version 1, SQLCipher schema version 4). The key is a 256-bit PBKDF2-HMAC-SHA256 output. The archive currently fixes the work factor at 600,000 iterations when writing and validates bounded iteration values when reading. New salts and nonces are generated for every archive.

The app requires a backup password of at least eight characters. The password and derived key are held in mutable in-memory buffers for the operation only and cleared afterward. Neither is saved to preferences, the database, WorkManager input, logs, or the archive header. There is no plaintext backup file or temporary plaintext file.

The archive contains every SQLCipher note row, checklist items and checked/order state, tags and note/tag relationships, local reminders and local revision blobs. The FTS5 search projection is rebuilt from restored note/checklist rows. Android Keystore per-note Vault key aliases and binding rows are device-specific and are intentionally not exported; restored notes are set unlocked and the preview/result discloses the count.

## Restore semantics

The encrypted archive is authenticated and its payload/schema/foreign-key relationships are validated before the database is modified. A wrong password, modified GCM tag, truncated file, malformed JSON, unsupported archive version or incompatible schema is rejected before a restore transaction starts.

- **Merge** inserts notes whose IDs are not already present. A duplicate note ID is left completely unchanged, including its checklist, reminders, tags and revisions. Relations are imported only for newly inserted notes. Tag names are reconciled case-insensitively; unrelated/orphan tags are not created.
- **Replace** is a separately confirmed destructive operation. In one SQLCipher transaction it removes the old notes, checklist items, reminders, note/tag relations, tags, revisions and FTS rows, then applies the validated archive. The library is not cleared merely by choosing a file or entering a password.
- A source note marked Vault-locked is restored **unlocked**. Per-note Android Keystore keys cannot be transferred to another device; reusing a lock flag without its source key would risk making the note inaccessible. The .vibesync archive password still protects that note during export and transit.

## ColorNote and plain-file importer compatibility

Import, restore, save and folder selection use Android's Storage Access Framework with Intent.EXTRA_LOCAL_ONLY. Returned URIs are additionally restricted to Android's built-in external-storage, Downloads and Media document providers; other authorities (including cloud/remote providers) are rejected before file I/O. A selected file/folder is read but never modified. For .backup / .doc containers, the importer checks the UTF-16BE NOTE magic and parses the version header; it does not guess offsets or treat a Microsoft Word .doc file as a ColorNote backup.

| Input | Supported behavior |
|---|---|
| ColorNote .backup | Encrypted ColorNote device-backup container with format 7.1, 7.2, 8.1 or 9.1. Uses the format's AES-128-CBC/PKCS7 encryption, fixed salt, MD5 password derivation and zero IV. Format 9.1 is zlib-decompressed after decryption. |
| Older ColorNote .doc | The same supported ColorNote 7.1, 7.2 or 8.1 container layouts when the required NOTE magic/version header is present. The extension does not indicate a Microsoft Word document. |
| ColorNote-compatible .json | An importer-compatible JSON object/array of note records containing title, note and optional ColorNote fields such as type, active_state, created_date, modified_date, status, color_index and reminder metadata. This is a local interchange shape, not an official ColorNote-generated export format. |
| Plain .txt | A UTF-8 text note. The filename supplies the title unless a leading Title: line is present. ColorNote-style [V] / [ ] and standard [x] / [ ] task lines are recognized. JSON-looking .txt is parsed only when it begins with a JSON object or an array of objects. |
| Markdown .md | A UTF-8 Markdown note; the first # Heading is used as the title. Markdown task lines - [x] / - [ ] become checklist items. |
| Folder of .md / .txt | Recursively imports supported files from the user-selected SAF directory/SD-card folder. Other extensions, malformed files and unsupported entries are counted and reported as skipped. Folder traversal is bounded by depth, file-count and total-byte limits. |

The ColorNote proprietary format is CBC-encrypted and has no authentication tag. Import therefore requires the correct password plus a valid version header, successful decryption, a bounded and complete section table, and valid JSON note records. The account/settings section is skipped as opaque data; account values are never parsed, stored, logged or shown. Only note section records are considered.

The supported version list (7.1, 7.2, 8.1 and 9.1) follows publicly documented/reverse-engineered format descriptions; the repository instrumentation tests generate synthetic fixtures for each layout. Real ColorNote sample files from devices were not supplied for this pass, so physical-device verification is still required.

Unsupported or lossy cases are disclosed in the preview: Microsoft Word .doc; .dat / .idx and unknown/future ColorNote versions; individually encrypted/locked note entries; account/settings/internal/deleted records; ColorNote folder labels (the current note schema has no folder hierarchy); rich-text note_ext formatting; biweekly and weekday-of-month reminder patterns not represented by the app's scheduler; all-day reminders flattened to an alarm at their source UTC-midnight timestamp; and reminder end dates not represented by the current reminder schema. Supported repeat rules are mapped to VibeSync's local reminder rule format. A selected plain text/Markdown file uses the SAF provider's last-modified time for both creation and modification because providers generally do not expose original creation time.

## Local exports

Individual unlocked text notes and checklists can be saved as UTF-8 .txt or .md through Android's native document picker and then shared through Android's chooser. Checklist checked state and item order are preserved. PDF is rendered locally with Android PdfDocument; no remote renderer is used. PDF code is marked as a Premium capability, but this step deliberately contains no Premium entitlement, ads or purchase checks. Entitlement enforcement belongs to Phase 4 Step 2.

## Scheduled local backups and credential constraint

Daily/Weekly schedules use WorkManager and persist only the chosen SAF tree URI and schedule metadata. At the scheduled interval the worker records a local “backup due” marker. When the user returns to the app, they enter their password and the app writes the encrypted archive into the selected local folder.

This is intentionally a password-confirmed scheduled backup, not a silent unattended export. The security requirement prohibits persisting the password or derived key; without either credential, a background worker cannot create the required password-encrypted archive. The implementation does not weaken that rule by saving a credential, substituting a device-only key for the user's password or creating an unencrypted backup. Fully unattended password-encrypted backup would require a separately approved credential model.

## Offline and security boundaries

Backup, restore, import, TXT/Markdown/PDF export and scheduled-due handling contain no network client or remote service call; SAF file access is restricted to built-in device-local providers. They add no INTERNET permission or cloud/account dependency. Application persistence continues to use the existing SQLCipher database; there is no ordinary SQLite persistence adapter and no plaintext backup fallback. This feature does not add analytics, telemetry, crash reporting, advertising or purchase SDKs.

## Android physical-device QA still required

- Create and restore a .vibesync archive through the system SAF picker on internal storage and an SD card.
- Verify persisted SAF tree permissions and scheduled output-folder behavior across app restart and device reboot.
- Import real ColorNote 7.x/8.x .doc and 9.1 .backup samples from the app, including correct/wrong master passwords and damaged files. Confirm current-app 9.1 decompression on the target Android versions.
- Verify that locked ColorNote records are individually reported as skipped and that account/settings records never appear.
- Confirm merge conflict behavior, explicit replace confirmation, and Vault-locked note disclosure.
- Verify Android share/save sheets for TXT, Markdown and multipage PDF.
- Test WorkManager's periodic execution under Doze, battery saver, OEM background restrictions and notification settings. The worker marks a due event; user entry and password are still needed to write the scheduled encrypted archive.

Security reports: admin@vibesyncro.com.


## Format references

- ColorNote's official FAQ: https://www.colornote.com/faq/ (backup files and Android storage guidance).
- Independent format description and tested format-version notes: https://github.com/ladosha/obsidian_colornote_importer/blob/master/docs/FORMAT.md . This is a community reverse-engineered specification, not a ColorNote vendor specification; the app's own physical backup files still need device QA.

Android SAF local-only picker reference: https://developer.android.com/guide/components/intents-common#Documents.



## Phase 4 Step 2 Premium entitlement amendments

Formatted PDF export is Premium-gated; TXT/Markdown export remains Free and all file generation remains local. Daily/Weekly WorkManager scheduling is Premium-gated; the worker stores only schedule metadata and a due marker. The user must re-enter the backup password in the app to create the encrypted archive. Neither password nor derived key is persisted. Manual encrypted backup/restore and ColorNote import remain Free.

The Android INTERNET permission introduced in Phase 4 Step 2 is for Google Play Billing and Free-tier AdMob/UMP only. Backup, restore, import, export and note-content paths remain local-only and do not use those SDKs.
