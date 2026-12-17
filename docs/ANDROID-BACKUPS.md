# Android local backups, restore, import, and export

**Scope:** Android implementation for Phase 4 Step 1. iOS is retained but not verified here; Desktop is out of scope.

## Portable encrypted archive

The `.vibesync` archive has a fixed 43-byte authenticated header followed by AES-GCM ciphertext and its 16-byte authentication tag. Multi-byte integers are big-endian.

| Offset | Length | Value |
|---:|---:|---|
| 0 | 8 | ASCII magic `VIBESYNC` |
| 8 | 2 | Archive format version: unsigned integer `1` |
| 10 | 1 | KDF ID `1`: PBKDF2-HMAC-SHA256 |
| 11 | 4 | PBKDF2 iteration count: `600000` |
| 15 | 16 | Fresh SecureRandom salt |
| 31 | 12 | Fresh AES-GCM nonce |
| 43 | remainder | AES-256-GCM ciphertext followed by a 128-bit GCM authentication tag |

The complete 43-byte header is supplied as AES-GCM additional authenticated data. The payload is UTF-8 JSON (payload version 1, SQLCipher schema version 4). The key is a 256-bit PBKDF2-HMAC-SHA256 output. The archive currently fixes the work factor at 600,000 iterations when writing and validates bounded iteration values when reading. New salts and nonces are generated for every archive.

The app requires a backup password of at least eight characters. The password and derived key are held in mutable in-memory buffers for the operation only and cleared afterward. Neither is saved to preferences, the database, WorkManager input, logs, or the archive header. There is no plaintext backup file or temporary plaintext file.

The archive contains all SQLCipher note rows, checklist items and their checked/order state, tags and note/tag relationships, local reminders, and local revision blobs. The FTS5 search projection is rebuilt from the restored note/checklist rows. Android Keystore per-note Vault key aliases and their binding rows are device-specific and are intentionally not exported.

## Restore semantics

The encrypted archive is fully authenticated and its payload/schema/foreign-key relationships are validated before the database is modified. A wrong password, a modified GCM tag, a truncated file, malformed JSON, unsupported archive version, or incompatible schema is rejected before a restore transaction starts.

- **Merge** inserts notes whose IDs are not already present. A duplicate note ID is left completely unchanged, including its checklist, reminders, tags, and revisions. Existing note content is never overwritten. Tag names are reconciled case-insensitively.
- **Replace** is a separately confirmed destructive operation. In one SQLCipher transaction it removes the old notes, checklist items, reminders, note/tag relations, tags, revisions, and FTS rows, then applies the validated archive. The current library is not cleared merely by choosing a file or entering a password.
- A note marked Vault-locked on the source Android device is restored **unlocked**, with a count shown in the preview/result. Per-note Android Keystore keys cannot be transferred to another device; reusing the old lock flag without its key would risk making the restored note inaccessible. The archive password still protects the note during export and transit.

## ColorNote and plain-file importer compatibility

The Android importer works only on files/folders selected by the user through the Storage Access Framework. Source files are read but never modified.

| Input | Supported behavior |
|---|---|
| ColorNote `.backup` | Supports the known 28-byte-header legacy encrypted layout using the fixed ColorNote salt, MD5 EVP-style derivation (one digest round), and AES-128-CBC/PKCS5Padding. Requires the ColorNote master password. |
| ColorNote `.doc` | Supports known legacy ColorNote encrypted layouts tried with 0-, 16-, or 28-byte header offsets and the 20-round MD5 EVP-style derivation. The `.doc` extension here refers to ColorNote's own backup, not a Microsoft Word document. |
| ColorNote `.json` | Supports a JSON array of ColorNote records, a `notes` or `items` array, or a single record with ColorNote fields such as `title`, `note`, `created_date`, `modified_date`, `type`, and checklist/reminder metadata. |
| ColorNote/plain `.txt` | Imports a single UTF-8 text note. The filename supplies the title unless a leading `Title:` line is present. Checkbox lines `[V]` / `[ ]` are recognized. |
| Markdown `.md` | Imports a UTF-8 Markdown note; the first `# Heading` is used as title. Markdown task lines `- [x]` / `- [ ]` become checklist items. |
| Folder of `.md` / `.txt` | Recursively imports supported local files from the user-selected SAF directory/SD card folder. Other extensions are reported as skipped. |

The proprietary ColorNote files are legacy AES-CBC formats without a cryptographic authentication tag. For these imports, the parser tries only the documented known layouts and accepts plaintext only when it contains recognized, structurally valid note JSON fields. A wrong password or damaged/unrecognized variant is rejected; CBC cannot provide the same integrity guarantee as the new GCM archive.

Known limitations are reported rather than silently accepted: unknown/future ColorNote backup versions; Microsoft Word binary `.doc` documents; individually encrypted ColorNote note entries; settings/deleted/trash/folder metadata records that are not note content; and rich-text `note_ext` spans that cannot be represented in the current plain-body editor. Where folder metadata is present, a folder name is imported as a note tag. ColorNote timestamps are preserved as epoch milliseconds (seconds-based values are normalized); plain files use the SAF provider's last-modified time for both created and updated dates because providers generally do not expose original creation time.

## Local exports

Individual text notes and checklists can be saved as UTF-8 `.txt` or `.md` through Android's native document picker and shared through Android's chooser. Checklist check states and item order are preserved. PDF is generated locally with Android `PdfDocument`; no remote renderer is used. PDF code is marked as a Premium capability, but this step deliberately contains no Premium entitlement, ads, or purchase checks. Entitlement enforcement belongs to Phase 4 Step 2.

## Scheduled local backups and credential constraint

Daily/Weekly schedules use WorkManager and persist only the chosen SAF tree URI and schedule metadata. At the scheduled interval the worker records a local “backup due” marker. When the user returns to the app, they enter their password and the app writes the encrypted archive into the selected local folder.

This is intentionally a password-confirmed scheduled backup, not a silent unattended export. WorkManager can run after the app process is gone, but your security rule prohibits persisting the password or derived key; without either credential, a background worker cannot create the required password-encrypted archive. The implementation does not weaken that rule by saving a credential, using a device-only key instead of the user's password, or creating an unencrypted backup. Fully unattended password-encrypted backup therefore remains a product constraint until a different user-approved credential model is specified.

## Offline and security boundaries

Backup, restore, import, TXT/Markdown/PDF export, and scheduled-due handling make no network request. They add no `INTERNET` permission or cloud/account dependency. All application persistence continues to use the existing SQLCipher database; there is no ordinary SQLite persistence adapter and no plaintext backup fallback.

## Android physical-device QA still required

- Create/restore a `.vibesync` file through the system SAF picker on internal storage and an SD card.
- Verify persisted SAF tree permissions and scheduled output folder behavior across app restart and device reboot.
- Test real ColorNote `.backup` and older `.doc` samples from supported app versions, including correct/wrong master passwords and damaged files.
- Confirm merge conflict previews, explicit replace confirmation, and Vault-locked note disclosure.
- Verify Android share/save sheets for TXT, Markdown, and multipage PDF.
- Test WorkManager's actual periodic execution under Doze, battery saver, OEM background restrictions, and notification settings. The worker currently marks a due event; user entry and password are still needed to write the scheduled encrypted archive.

Security reports: admin@vibesyncro.com.
