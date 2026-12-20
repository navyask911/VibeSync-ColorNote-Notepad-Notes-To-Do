# VibeSync Product Specification

**Product:** VibeSync: ColorNote Notepad, Notes & To-Do  
**Publisher:** VibeSyncro Technologies Pvt Ltd  
**Positioning:** Useful by design. Private by principle.  
**Status:** Android Phase 1–4 implementation is merged. Phase 5 Android privacy, onboarding and store release preparation is under review. iOS is present but not gated or verified in this pass; Desktop remains deferred.

> **Source traceability:** The roadmap Markdown pack and “updated with ads and pro 299” PDF referenced in the task were not available in the accessible files. This document organizes the requirements in the task brief into Sections A–D. It is not a verbatim transcription of the PDF's original Sections A–D, and the Free/Premium matrix must be reconciled against PDF page 7 before store listing or implementation sign-off.

## Product promise

VibeSync is a local-first notes and checklist product for Android and iOS. Desktop is a future option and is deferred from the current implementation scope. Notes, checklists, tags, reminders, revisions, and working backups are stored on the user's device. No account is required and there is no publisher-operated note cloud/sync service. VibeSync does not add a separate product-analytics or crash-reporting product. The Free-tier GMA SDK may itself process interactions and diagnostic signals described by Google; those are disclosed in the Data Safety and privacy documents. Ad request builders must remain isolated from note content.

## Section A — Notes and checklist editors

### Text notes

- Create, open, edit, duplicate, pin, archive, move to Trash, restore, and permanently delete notes.
- Support a title and editable body with reliable cursor and selection behavior.
- Support `[[Note Title]]` references with local autocomplete, clickable navigation, and incoming backlinks. Missing, renamed, or ambiguous targets remain visibly unresolved.
- Offer user-initiated Android voice-to-note with the OS on-device recognizer; never send audio to a cloud speech API, and explain when an offline language pack is unavailable.
- Auto-save after **300 ms** of inactivity following the most recent edit.
- Show clear saving, saved, and failed-save states; never display “saved” before the local transaction succeeds.
- Preserve the last saved version if an edit or process is interrupted.
- Provide user-initiated share and export actions. Sharing must not remove or mutate the saved original.

### Checklist notes

- Create checklists and add, edit, reorder, check, and uncheck items.
- Preserve item order and completion state across process restarts.
- Support a useful empty state and large lists without blocking the UI.
- Keep checklist content in the same local encrypted data boundary as notes.
- Searchable checklist text must be included in the local search projection.

### Editing behavior

- Editing must remain available offline.
- Wiki-link lookup and backlink resolution must use only local note records; no network request or second search index is permitted.
- Android voice input must request microphone permission only when initiated and use on-device OS recognition only. Missing offline language packs must be explained without online fallback.
- Keyboard, touch, accessibility, and desktop pointer/keyboard behavior must be considered on each platform.
- Destructive actions must have clear confirmation or a recoverable Trash path.
- Autosave is local database persistence, not a background upload.

## Section B — Organization, themes, views, and search

### Three VibeSyncro themes

| Theme | Intended character | Design direction |
|---|---|---|
| Privacy Clarity | Calm, transparent, distraction-light | Clear surfaces, legible contrast, restrained emphasis, privacy-forward status language |
| Cyber Secure | Focused, precise, technology-forward | Deep neutral surfaces, crisp accents, deliberate security-state indicators |
| Safety Warmth | Friendly, reassuring, accessible | Warm surfaces, soft contrast, approachable reminders and confirmation states |

Theme selection changes the app chrome and component styling. It does not rewrite a note's stored color token.

### Nine-color sticky palette

The following are working semantic names for the nine palette slots. Final color values, token names, and contrast pairs must be approved in the Phase 1 design-token review.

| Slot | Color name | Intended use |
|---:|---|---|
| 1 | Yellow | General notes and quick capture |
| 2 | Orange | Time-sensitive or active items |
| 3 | Red | High-attention notes |
| 4 | Pink | Personal or people-related grouping |
| 5 | Purple | Ideas and creative notes |
| 6 | Blue | Work and reference notes |
| 7 | Teal | Planning and coordination |
| 8 | Green | Completed, positive, or growth-related notes |
| 9 | Gray | Neutral archive or low-emphasis notes |

Color is an aid, not the only way to convey status. Important states must also have text, icons, or accessible labels. Palette colors must maintain readable contrast in all three themes.

### Views and organization

Target views include:

- Main notes feed with grid/list presentation.
- Checklist view.
- Pinned notes.
- Archived notes.
- Tags and tag-filtered results.
- Trash with a **30-day** retention window.

Provide predictable sorting options such as recently updated, created date, title, and pinned-first. A note should have one canonical local record even when it appears in multiple filtered views.

### Search

- Use local SQLite FTS5 indexing.
- Search note titles, bodies, and checklist text through a maintained local search projection.
- Keep the index synchronized with note edits, checklist edits, restore, import, and deletion.
- Search must work offline and must never send a query or result to an external service.
- Test Unicode, mixed scripts, punctuation, diacritics, and long queries.

## Section C — Local reminders and widgets

### Reminders

- Attach one or more local reminders to a note or checklist where supported by the product UI.
- Support date/time, repeat behavior, enable/disable, reschedule, and delete.
- Schedule using native OS notification facilities; no remote scheduler.
- Explain notification permission requirements and show a useful fallback when permission is denied.
- Handle timezone changes and daylight-saving transitions without silently changing the user's intended local time.
- Never interrupt editing with an interstitial or full-screen advertisement.

### Android Phase 3 Step 1 delivery

- The Android reminder picker offers Later Today, Tomorrow Morning, Next Week, and Custom Date & Time, with Exact Time Alarm or Persistent Status-Bar Pin mode and None/Daily/Weekdays/Weekly/Monthly/Yearly/Chinese-lunisolar recurrence.
- Alarm scheduling uses the existing local SQLCipher reminders table and Android AlarmManager; notification and exact-alarm access are user-controlled OS permissions.
- Alarm notifications offer sound/vibration according to Android notification-channel settings and snooze actions for 10 minutes, 30 minutes, 1 hour, or Tomorrow. Persistent pins remain ongoing until Mark Done.
- The monthly Calendar view derives date dots from local note creation dates and reminder trigger dates. The day drawer lists local notes/tasks and supports a daily journal note dated to the selected day.
- Delivery remains subject to Android Doze quotas, battery-saver policy, notification-channel settings, device vendor behavior, and user-granted permissions. No remote scheduler or cloud notification service is used.

### Widgets

- The Android 1×1 Quick Sticky Shortcut creates a text note or checklist in one of the existing nine sticky colors and opens the new editor.
- The Android 2×2 Single-Note Sticky Widget displays a selected active pinned note in its exact stored palette color and opens the note when tapped.
- The Android 4×2 and 4×4 Scrollable Checklist Widget displays an active checklist and persists check/uncheck actions immediately through the existing `NotesRepository` and SQLCipher database.
- Widgets use Android `RemoteViews` and native `AppWidgetProvider` / `RemoteViewsService` APIs. The widget configuration preferences store only note IDs, widget IDs, quick-create type, and selected color; note content is not copied into a second store.
- Note edits, color changes, pin state, checklist changes, and quick-create writes request widget refresh through explicit local broadcasts. Widget providers also update on launcher update/resize callbacks.
- Locked notes render a `Locked Note` state. The widget data model does not expose locked title, body, or checklist items; this is display-only masking and does not add Vault authentication.
- iOS and Desktop widgets are outside this Android implementation pass; iOS stays unverified/manual-only and Desktop is deferred. Launcher/host-specific behavior still requires device QA.

## Section D — Vault, backups, revisions, monetization, and language

### Vault security

- Encrypt the local database using SQLCipher AES-256.
- Protect the database key using the platform's native secure-key facility.
- Support device authentication/biometric unlock where available and explicitly enabled by the user.
- Keep key handling out of logs and source control.
- Do not silently fall back to plaintext if key protection fails.

### User-controlled backups and exports

- Provide deliberate backup and restore actions.
- A backup is generated locally and should be encrypted before export; the final backup key/passphrase model is a Phase 1 security decision. The app does not upload it.
- Preserve the original note library during export and sharing.
- Validate backup version, integrity, and import conflicts before applying changes.
- Explain that a user-selected external destination is outside the app's storage boundary.

### Trash and local version history

- Trash retention: **30 days**, followed by permanent local purge.
- Premium local version history: **90 days**.
- Revision creation, restore, and pruning must be local and transactional.
- A restored revision must not erase the current version without a clear user action.

### Localization

- Target **22 Android locales**: `en-US`, `es-ES`, `pt-BR`, `hi-IN`, `ar`, `de-DE`, `fr-FR`, `ja-JP`, `ko-KR`, `it-IT`, `id`, `ru-RU`, `tr-TR`, `vi`, `th`, `zh-CN`, `nl-NL`, `bn-BD`, `te-IN`, `ta-IN`, `ml-IN`, and `kn-IN`.
- English is the fallback when a translation is missing.
- Support runtime language switching without requiring app reinstall.
- Persist the user's selected language locally.
- Test layout expansion, text scaling, pluralization, dates, times, right-to-left scripts, and mixed-language search.

### Import compatibility

- Phase 4 target: a **one-click offline ColorNote importer**.
- Import must operate on a user-selected local export/file, never by asking for a ColorNote account or sending its contents elsewhere.
- Preview counts and conflicts before committing; preserve existing VibeSync notes.
- Report skipped, unsupported, or malformed records rather than silently dropping them.

## Free and Premium target comparison

This target comparison is updated for the implemented Android Phase 4 Step 2 scope. The following platform implementation amendment is authoritative for Android.

| Capability | Free | Premium |
|---|---|---|
| Text notes and checklists | Included | Included |
| Three app themes | Included | Included |
| Nine-color sticky palette | Included | Included |
| Notes/checklist views, tags, and local search | Included | Included |
| Local reminders and supported widgets | Included | Included |
| Local database encryption and core privacy protections | Included | Included |
| User-controlled local backup/export | Included | Included |
| Trash retention | 30 days | 30 days |
| Local version history | At most one prior revision per note | 90-day local history |
| Advertising | One adaptive banner at bottom of the unfiltered main Home Feed | No UMP/AdMob initialization on Premium-first startup; no app-created ad requests |
| Formatted PDF export | Not included | Included; generated locally |
| Scheduled local backup | Not included | Daily/Weekly due scheduling; user re-enters archive password to finish encrypted output |
| Custom hex accent themes | Not included | Unlimited locally saved themes |
| Typography controls | Standard app typography | Four font families and adjustable type scale |
| Individual note AES Vault lock creation | Not included; existing locked notes can still be unlocked | Included |
| Annual price | Free | ₹299/year in India; localized storefront pricing elsewhere |
| Account / cloud note storage | Not required / not provided | Not required / not provided |

## Monetization and ad experience

- Free advertising is limited to a bottom-feed adaptive banner on the main notes feed.
- No interstitials, full-screen ads, rewarded ads, or ad interruptions during editing, checklist actions, reminders/alarms, backup, restore, or import.
- Non-Personalized Ads are the default.
- UMP consent requirements and user choices must be honored.
- Premium entitlement is resolved before advertising SDK initialization.
- Premium does not initialize AdMob and makes zero ad-network requests.
- Store-provided localized subscription prices must be displayed; ₹299/year is the India reference price, not a hardcoded conversion for other storefronts.

## Acceptance criteria for the product promise

A release must not claim “Zero-Cloud, Zero-Telemetry” solely because the UI contains no sync button. Verify database location, SDK inventory, network traffic, backup behavior, ad payloads, logs, and platform integrations. A privacy review and platform-by-platform test report are required before first publication.


## Phase 3 Step 3 — Local lock and individual note Vault

Android supports an optional app-level lock and individual locked notes. Users set or change a 4- or 6-digit master PIN in Settings, may enroll fingerprint or strong face authentication, and select an auto-lock timeout: immediately on background, 1 minute, 5 minutes, or 15 minutes. Devices without enrolled strong biometrics remain usable through the PIN-only path.

A locked note presents a “Locked Note • Tap to Unlock” shield in feed/list, grid, search, calendar, and widgets. Tapping a locked note prompts local authentication before the editor is allowed to display the note. Lock state and per-note key binding stay local. Existing SQLCipher remains the at-rest encryption boundary; individual Keystore AES keys add note-ID-bound vault key bindings and an authentication gate without encrypting body_cipher a second time or replacing FTS5 search. No cloud account, sync, remote storage, telemetry, or network permission is part of the Vault.



## Phase 4 Step 2 Android entitlement and feature matrix (implementation amendment)

This table is the current Android Phase 4 Step 2 gate and supersedes any earlier provisional Pro-utility wording above.

| Capability | Free | Premium |
|---|---|---|
| Notes, checklists, views, links, local search, offline voice, reminders, widgets, Trash | Included | Included |
| Manual encrypted backup/restore and offline ColorNote import | Included | Included |
| TXT and Markdown export | Included | Included |
| Formatted local PDF export | Locked | Included |
| Automated scheduled local backup | Locked | Included; due marker only, then user re-enters archive password |
| Custom hex accent themes | Locked | Included |
| Expanded typography | Standard system typography | Sans Serif, Serif, Monospace or Cursive, with adjustable scale |
| New individual-note AES Vault lock | Locked | Included |
| Existing locked note unlock | Included | Included |
| Local revision history | At most one previous revision per note | Revisions retained for 90 days |
| Advertising | One adaptive banner at bottom of main Home Feed | No UMP/AdMob initialization on Premium-first startup; no app-created ad requests |

The India reference subscription is ₹299/year for `vibesync_premium_annual`. The upgrade sheet shows the price/period returned by Google Play. Regional prices are supplied by the storefront.

### Android monetization privacy boundary

The Android app resolves protected entitlement state before UMP/GMA Next-Gen startup. Premium bypasses the consent and advertising SDK path. Free users receive UMP consent handling, and GMA Next-Gen anchored adaptive banner requests default to Non-Personalized Ads (`npa=1`). Only the main Home Feed has an adaptive banner. SDK coarse-location collection is disabled. No note content, search terms, checklist values, tags, reminder details, filenames, or backup payloads are supplied to purchase or ad SDK APIs.

The Android manifest now requests INTERNET for Billing and Free-tier ads/consent. No location permission is added. Billing and advertising-ID declarations are included for the corresponding SDKs. Note-content operations remain local-only.



The Android subscription offer is accepted only when Play Billing returns an annual `P1Y` pricing phase with `INFINITE_RECURRING` recurrence. A prepaid one-year purchase or finite billing cycle is not treated as the advertised annual subscription. The encrypted local entitlement cache has a 365-day annual offline-continuity window refreshed after a successful Play active-ownership query; after that estimated period, UNKNOWN fails closed until Play ownership can be checked.



## Phase 5 — Android privacy, onboarding and store readiness

The Android first-launch welcome introduces the local-first data boundary and provides a one-tap entry to the existing local-only ColorNote importer. The Android picker and system locale configuration expose exactly the 22 tags listed above; Arabic (ar) is the only RTL locale in this target set. Initial translation coverage is limited to the six languages with retained resources/catalogs: English (en-US) fallback, Arabic (ar), Bengali (Bangladesh, bn-BD), German (de-DE), Spanish (es-ES), and French (fr-FR). The remaining 16 selectable locales use English fallback pending later translation batches. Free ad SDK disclosures and the single-package Data Safety constraint are documented in [PLAY-DATA-SAFETY.md](PLAY-DATA-SAFETY.md). OEM reminders/widgets, IME/compact banner layout and actual store/SDK setup remain physical-device/publisher QA items in [RELEASE-CHECKLIST.md](RELEASE-CHECKLIST.md).
