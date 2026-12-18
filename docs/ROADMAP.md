# VibeSync Roadmap

**Status:** Android Phase 1–4 implementation is merged. Phase 5 Android privacy audit, onboarding, OEM/RTL QA hardening and store release preparation is under review on `phase5/audit-release`. This pass gates Android only; iOS remains preserved but unverified/manual-only and Desktop remains deferred.

> **Source traceability:** The roadmap Markdown pack and “updated with ads and pro 299” PDF were not available in the accessible files for this task. The five phases below are an implementation sequence derived from the task brief. The “implementation notes” are newly authored guardrails, not quoted or claimed to be the PDF's original wording. Reconcile them with the source pack before treating them as a verbatim roadmap.

## Phase 1 — Scaffolding and architecture

### Objectives
- Establish a maintainable multiplatform foundation for Android and iOS. Desktop is a future option.
- Approve one UI/runtime strategy and define shared domain, persistence, and platform-service boundaries.
- Prove SQLCipher AES-256 and FTS5 support on Android and iOS before implementing product features.
- Establish the design system, three themes, nine palette tokens, localization framework, and migration discipline.

### Deliverables
- Architecture decision record comparing Kotlin Multiplatform + Compose Multiplatform with Flutter and recording the selected option.
- Buildable empty platform shells and shared module boundaries.
- Local SQLite/SQLCipher database bootstrap, migration framework, and FTS5 smoke tests.
- Platform secure-key interfaces and capability matrix.
- Design tokens for Privacy Clarity, Cyber Secure, Safety Warmth, and the nine-color sticky palette.
- Localization catalog with English fallback and runtime locale-switching foundation.
- Documentation for development setup, supported OS versions, and test commands.

### Localization scope
- Phase 1 Step 1 catalogs the 52 supported locale tags and uses English strings/fallback. Locales are catalogued now and non-English strings will be translated progressively in a later phase. Full non-English translations and a persisted language preference are deferred to a later phase.

### Implementation notes
- Start by inspecting the actual repository and installed toolchains; report the baseline before scaffolding.
- Ask for one architecture ADR before generating application modules. Do not mix Flutter and Compose Multiplatform code.
- Prove encrypted database creation, reopen, and FTS5 search on each target with a small spike before committing to the storage abstraction.
- Keep OS services behind interfaces. Do not build fake reminder, widget, billing, or ad controls in the scaffold.
- Require exact file paths, migration tests, build output, and a list of platform-specific limitations.



### Current Phase 1 execution scope

Phase 1 Step 2 implements the encrypted local SQLite/FTS5 database and auto-save engine for **Android and iOS only**. Desktop (Windows, macOS, and Linux) is deferred as a future option: no Desktop target is built, tested, or used as a CI gate in this step, and Desktop persistent notes are out of scope. ADR 0002 remains Proposed and untouched. The no-plaintext-persistence-fallback rule applies to every platform and component that exists.

### Phase 1 Step 2 — verification status

- **Android verified:** debug APK assembly and SQLCipher instrumentation completed successfully. The instrumentation suite reported 4 tests, 0 failures, 0 errors, and 0 skipped. Runtime checks covered Keystore-backed encrypted persistence/reopen, FTS5 search, fail-closed handling for missing/malformed keys, and encryption-at-rest.
- **Android cold-boot latency verified:** both measured definitions were below the 300 ms requirement. On the Android push run for commit `ab1fa8ec31aab198a07ffc7948cd392788cf83c4`, query-only (database open/initialization excluded) measured **0.192007 ms**; open + initialization + first query measured **2.955958 ms**.
- **iOS verification deferred to a later pass.** The iOS implementation and tests remain in the branch, but they are **unverified**. A prior macOS run reported a `project.pbxproj` parse error; a syntax correction and an explicit `plutil -lint` CI step are now committed, but have not yet been validated by a macOS run. The bare Keychain `-25291` refusal test and hosted XCTest Keychain round-trip (including encryption-at-rest, fail-closed checks, and iOS latency) have not executed successfully and are not claimed as passing.
- **Required PR gate:** Android only. The iOS job remains in this workflow and can be run manually via `workflow_dispatch` when macOS runner availability permits.


### Phase 1 Step 3 — Navigation Shell (Android)

**Status:** Android-verified on final head `bff20cf84994d0660937f38d0c0746b76a32c2d3`; iOS deferred/unverified. The iOS source and its manual-only CI job remain untouched and unverified. Desktop remains deferred.

**Scope:** Android only.

- Implement the six top-level destinations: Notes Feed, Calendar View, Archive, Trash Bin, Backup & Vault, and Settings.
- Use a bottom navigation bar below 600 dp and a navigation rail at tablet/expanded widths.
- Preserve each destination's saveable screen state while switching tabs; Back returns through visited routes and exits normally when no route remains.
- Support stable `vibesync://` routes for all destinations and `vibesync://notes/{noteId}` for note-specific entry points.
- Bind Notes Feed to a read-only observation of the Step 2 encrypted `NotesRepository`; use existing 3-theme, 9-color, and runtime language catalogs.
- Keep Calendar, Archive, Trash, Backup & Vault, and note detail as placeholders. Do not implement Phase 2 editors, Phase 3 reminders/widgets/Vault, or Phase 4 backup/monetization work.

### Phase 1 Step 3 — Android verification

- **Final Android instrumentation on `bff20cf8`: 12/12 passed, 0 failures, 0 errors, 0 skipped.**
  - Encrypted repository/Keystore: **3/3 passed**.
  - Navigation routing: **6/6 passed** on the final head.
  - Three-theme shell smoke and tab-state: **2/2 passed**.
  - SQLCipher FTS5 smoke: **1/1 passed**.
- **Route-parser correction:** an earlier route-parser defect was found and corrected. The navigation suite, including saved navigation-state restoration and stable deep-link reachability, passed on the final head.
- **Cold-start measurements on the final head:** both push and PR measurements were below the 300 ms requirement:
  - Push workflow #49885611402: query-only **0.218937 ms**; database open + first query **3.130787 ms**.
  - PR workflow #49885627820: query-only **0.218491 ms**; database open + first query **3.344476 ms**.
- Both workflow runs completed successfully. Android assembly and SQLCipher instrumentation passed in both. The iOS job was skipped/manual-only and is **not** counted as passed.
- **iOS verification remains deferred/unverified.** No iOS build or test result is claimed for Step 3. Keep the iOS job manual-only via `workflow_dispatch`; Android remains the only automatic required gate.
## Phase 2 — Core notes and organization

### Objectives
- Deliver reliable text-note and checklist workflows.
- Make editing and search local and responsive.
- Provide useful organization tools without compromising privacy or accessibility.

### Phase 2 Step 1 — Ruled Text Editor and Smart Checklist Editor (Android)

**Status:** Merged to `main` as `bbef077bc9aa3e548b38ffff6156bc8f64503615`. Android Step 1 validation completed successfully; iOS remains deferred/unverified, and Desktop remains out of scope.

- Build the ruled text editor on the existing note-detail route, with title/body editing, live word/character counts, Undo/Redo, formatting actions, find bar, color selection, pin, reminder-record, lock-record, and view-mode entity links.
- Build the smart checklist editor with rapid next-row focus, edit-mode reorder/delete and bulk actions, view-mode completion toggles/haptics, and a persisted `is_complete` state once every non-empty checklist is checked.
- Save editor snapshots through the existing `NotesRepository` and 300 ms `AutoSaveEngine`; flush on note exit and app background. No separate persistence path is introduced.
- Extend the existing encrypted schema additively: v1→v2 adds checklist completion state, and v2→v3 adds text formatting flags. Existing SQLCipher records are migrated in place.
- Reminder and lock are persistence-only affordances in this step. No alarm engine, notification scheduler, Vault authentication, or biometric unlock is added.
- Validate editor logic, autosave/Undo/Redo, checklist operations, entity detection, create/detail navigation, note colors, and all three themes with Android tests. iOS remains skipped/manual and is not counted as verified.
- Phase 2 Step 2 feed layouts, color filters, and search are the current Android-only slice; Phase 2 Step 3 wiki-links and voice and all Phase 3+ behavior remain outside Step 1.

### Phase 2 Step 2 — Multi-Layout Home Feed, Color Filters, and Local Search (Android)

**Status:** Implementation on branch `phase2/step2-feed-search`; Android pull-request CI is the only automatic gate. iOS source is preserved but not built or verified in this pass; Desktop is out of scope.

- Reuse the existing SQLCipher `NotesRepository` and its `notes_fts` FTS5 index. Search returns highlighted snippets and can be combined with existing color and tag relationships; do not add another index or search database.
- Add the horizontal nine-color pill bar with per-color counts and an All count, plus a tag selector.
- Add Compact List, Detailed List (three-line preview and checklist progress), and adaptive two-column phone / multi-column tablet Sticky Grid modes.
- Keep pinned notes in a separate section and add color, modified date, created date, alphabetical, and next-reminder-record sorting.
- Long-press cards to select multiple notes, then bulk-change color, pin, archive, or move to Trash.
- Replace the Archive and Trash placeholders with repository-backed lists. Trash displays a 30-day countdown, supports one-tap restore, purges expired notes, and requires confirmation before Empty Trash.
- Render completed checklist titles with the persisted Step 1 completion flag. Mask locked note titles and previews in all feed layouts and FTS search results; do not add unlock or Vault authentication.
- Add Android SQLCipher instrumentation for combined search/filter predicates, sort and pinned grouping, batch actions, 30-day retention and restore, checklist strikethrough, and locked-note masking.
- Preserve the Android-only CI gate. Do not build or verify iOS, add Desktop persistence, implement Step 3 wiki-links/voice, Phase 3 alarms/widgets/Vault unlock, Phase 4 backup/ads/purchases, or add cloud, account, telemetry, analytics, or crash SDKs.
### Phase 2 Step 3 — Wiki-style Internal Note Linking and On-Device Voice Input (Android)

**Status:** Implementation on branch `phase2/step3-links-voice`; Android pull-request CI is the only automatic gate. iOS source remains present but is not gated or verified; Desktop remains out of scope.

- Parse and style `[[Note Title]]` references in text-note bodies. While typing an unfinished `[[` fragment, show a floating autocomplete filtered from existing local note titles.
- Insert the selected exact title as `[[Exact Note Title]]`; resolved links navigate through the existing `vibesync://notes/{noteId}` route.
- Show a collapsible Linked Backlinks footer. Derive incoming references from existing note body rows on demand; add no backlink table or parallel index.
- Resolve links through the existing local notes table. A renamed, deleted, trashed, locked, or ambiguous title is unresolved and must never crash or navigate to an arbitrary note.
- Add an Android editor microphone action and a quick-create Voice note entry point. Request microphone permission only when voice capture is initiated.
- Use only Android's native on-device SpeechRecognizer (API 31+ where available) with offline preference. Do not call the generic online-capable recognizer factory, cloud speech APIs, or any network service. Explain when the OS offline recognizer or language pack is unavailable and direct the user to system settings without an online fallback.
- Keep links in the existing encrypted note body; preserve schema v3, the existing SQLCipher database, and the existing `notes_fts` FTS5 projection. No new database or index is required.
- Add tests for parsing, autocomplete filtering/insertion/navigation, backlink resolution and rename/delete behavior, voice permission denial, missing offline pack, recognizer errors, fake recognizer transcript delivery, and no added Internet permission.
- Preserve the Android-only automatic CI gate. Do not verify or change iOS, add Desktop support, implement Phase 3 reminders/alarms, widgets, or Vault authentication, or implement Phase 4 backup/ads/purchases.

### Deliverables
- Text-note and checklist data models and repositories.
- Create, edit, reorder, pin, archive, Trash, restore, and permanent-delete flows.
- 300 ms debounced local auto-save with saved/pending/error states.
- Nine-color sticky palette and the three theme implementations.
- Main feed, checklist, pinned, archived, tags, and grid/list views.
- SQLite FTS5 search across note content and checklist text.
- 30-day Trash retention and migration-safe purge logic.
- Unit and repository tests for save failure, process restart, index synchronization, and deletion.

### Implementation notes
- Implement in vertical slices: model → migration → repository → state → UI → tests.
- Treat “saved” as a storage result, not a button animation. Simulate process death and file/database failure.
- Keep FTS5 changes in the same transaction as note and checklist edits; test rebuild and restore paths.
- Test all three themes, all nine palette colors, long text, large font scaling, keyboard navigation, and localization overflow.
- Do not add networking to solve local search or persistence.

## Phase 3 — Reminders, widgets, and protection

### Objectives
- Add reliable OS-local productivity features.
- Secure the local data boundary.
- Give users explicit control over backup, restore, and revision recovery.

### Deliverables
- Local notification scheduling, repeat rules, timezone changes, permission-denied states, and cancellation.
- Platform widgets where supported, with Vault-aware content handling.
- SQLCipher AES-256 validation and platform key-protection adapters.
- Vault lock and native authentication/biometric integration where available.
- User-controlled local backup, export, restore, and import validation.
- Local revision snapshots and retention machinery for Premium's 90-day history.
- Security tests for key lifecycle, migrations, encrypted backup restore, and deletion.

### Implementation notes
- Verify the native API on each OS; do not simulate a widget or notification where the platform cannot provide it.
- Ask for a threat model and key lifecycle before implementing the Vault UI.
- Never store a database key beside the encrypted database or introduce a plaintext fallback.
- Exercise timezone and daylight-saving boundaries with deterministic clocks.
- Use corrupted, old-version, incomplete, and duplicate backup fixtures; preserve the existing library on failed restore.


### Phase 3 Step 1 — OS-native local alarms, persistent pins, and calendar (Android)

**Status:** Implementation on `phase3/step1-local-alarms`; Android pull-request CI is the only automatic gate. iOS source is preserved but not gated or verified. Desktop remains out of scope.

- Reuse the schema-v3 SQLCipher `reminders` table as the only persistent reminder store. Do not add a reminder database, schedule table, or schema migration.
- Add the Android reminder picker with Later Today, Tomorrow Morning, Next Week, and Custom Date & Time; Exact Time Alarm and Persistent Status-Bar Pin modes; and None, Daily, Weekdays, Weekly, Monthly, Yearly, and Chinese-lunisolar recurrence.
- Use `AlarmManager.setExactAndAllowWhileIdle` and the user-managed `SCHEDULE_EXACT_ALARM` permission. Request `POST_NOTIFICATIONS` on Android 13+ only when the user saves a reminder. Do not use `USE_EXACT_ALARM` for this general notes app.
- Alarm notifications provide OS-channel sound/vibration and 10m, 30m, 1h, Tomorrow, and Mark Done actions. Persistent pins are ongoing until Mark Done.
- Reschedule from the encrypted reminder rows after reboot, wall-clock/timezone changes, app start, and exact-alarm permission restoration. Preserve local wall-clock time through timezone and daylight-saving transitions where the platform calendar rules allow.
- Document Android Doze quotas and notification-channel/device settings as OS limits; never guarantee unconditional exact delivery.
- Replace the Android Calendar placeholder with a monthly grid, colored note/reminder date dots, a day drawer listing that day's notes/tasks, and a journal note whose stored creation date is the selected day.
- Test presets/custom date-time, all recurrence modes (including the Chinese-lunisolar option), snooze options, injected scheduler permission states, pin/alarm action models, reboot recovery planning, schema-v3 reminder persistence, calendar dots/day drawer/journal timestamps, and manifest permissions/receivers.
- Keep Backup & Vault, widgets, biometric lock, Vault, backups, and every Phase 4 feature out of this step. Keep the existing Android-only CI gate; iOS remains skipped/manual.


### Phase 3 Step 2 — Android home-screen widgets

**Status:** Implementation on `phase3/step2-widgets`; Android pull-request CI is the only automatic gate. iOS source is preserved and remains manual/skipped and unverified. Desktop widgets and Desktop persistence are deferred.

- Provide a 1×1 Quick Sticky Shortcut. It creates a text note or checklist through the existing local repository entry point, with a selected color from the nine-color sticky palette, then opens the new note.
- Provide a 2×2 Single-Note Sticky Widget for a user-selected active pinned note. Display its stored sticky color and open the same note route when tapped.
- Provide 4×2 and 4×4 resizable/scrollable checklist widgets. Use Android's native collection widget API; each check/uncheck action must persist through the existing `NotesRepository` and schema-v3 SQLCipher database.
- Use the existing Android SQLCipher database and shared repository directly. Widget preferences may hold widget configuration metadata only (widget ID, selected note ID, quick-create type, and color); do not cache note text or checklist items in preferences or create a parallel database.
- Refresh widgets when note title/body/color/pinned/locked state, checklist items, or quick-create records change. Handle provider update, resize, reconfiguration, and deletion callbacks.
- Mask a locked note as `Locked Note`; do not pass its title, body, or checklist rows into the widget display model. This remains display-only masking and must not add Vault/biometric authentication.
- Test pinned-note data/color binding, checklist item binding and check/uncheck persistence through DB reopen, quick-create routing, locked-note masking, widget refresh notification, manifest/provider/service registration, and the absence of Android `INTERNET` permission.
- Keep the app's Android-only automatic CI gate unchanged. iOS stays manual/skipped and unverified. No Desktop widget, widget-specific remote service, Phase 3 Step 3 Vault/biometric work, or Phase 4 feature is part of this step.
- Manually verify add/configure/remove/re-add, 1×1/2×2/4×2/4×4 sizing, launcher scroll/toggles, app-process restart, locked-note masking, stale/deleted note behavior, and refresh after app edits on real Android launchers.


## Phase 4 — Monetization, localization, and ColorNote import

### Objectives
- Monetize without disrupting note-taking or weakening privacy.
- Implement a restore-safe annual Premium entitlement.
- Complete the target localization scope and offline migration from ColorNote.

### Deliverables
- Entitlement manager for SKU vibesync_premium_annual.
- India reference price ₹299/year and store-provided localized storefront tiers elsewhere.
- Play Billing on Android and StoreKit 2 on Apple platforms, including purchase restore.
- Protected offline entitlement cache with validity and refresh rules.
- AdMob + UMP for Free only, Non-Personalized Ads by default, and bottom-feed adaptive banner only.
- Premium-first startup gate: resolve isPremium before any AdMob initialization; Premium results in zero ad SDK initialization and zero ad requests.
- One-click offline ColorNote importer with preview, conflict reporting, and rollback-safe commit.
- Runtime language switching for 52 languages with English fallback.
- Updated Privacy Policy, store privacy disclosures, and Data Safety / Privacy Nutrition Label review.

### Implementation notes
- Mock store APIs in tests; never fabricate purchase success or hardcode localized prices.
- Treat store purchase state as authoritative and the local protected cache as an offline usability aid, not as a substitute for transaction validation.
- Assert the Premium branch runs before any advertising SDK initialization. A hidden banner is not sufficient.
- Test pending, cancelled, expired, restored, duplicate, and unavailable-product states.
- Keep the ColorNote importer entirely local; use synthetic export fixtures and prove source files are not modified.
- Audit every language for overflow and fallback behavior; do not label English fallback as a completed translation.

## Phase 5 — Cross-platform hardening and release readiness

### Objectives
- Verify behavior and privacy on every supported target.
- Complete accessibility, performance, resilience, and release documentation.
- Ensure public claims match tested implementation.

### Deliverables
- Automated test matrix for Android, iOS, Windows, macOS, and Linux where supported by available CI runners.
- Manual device/desktop QA checklist and evidence-backed results.
- Database migration, backup/restore, Trash purge, and revision retention regression coverage.
- Accessibility, keyboard, screen-reader, dynamic type, RTL, and 52-language QA.
- Dependency, license, encryption, network-traffic, and release-artifact audits.
- Final store disclosures, landing page, app-ads.txt with the real publisher ID, and release notes.
- Updated supported-version and security-reporting policy.

### Implementation notes
- Ask the agent to inspect the real code and report current state before changing anything.
- Do not accept compilation as proof of feature correctness; request tests of real persistence, notifications, restore, and entitlement transitions.
- Separate “implemented”, “automated-tested”, “device-tested”, and “not tested” in the final report.
- Capture actual network evidence for the local-first promise and Premium ad suppression.
- Never weaken tests, remove features, or change encryption formats just to obtain a green build.
- Do not merge, publish, or claim release readiness without owner approval and verified artifacts.

## Cross-phase rules

- No application telemetry, analytics, tracking, or cloud note storage.
- Notes and checklist content must never be passed to AdMob, UMP, billing, or unrelated platform services.
- Premium must not initialize AdMob or make ad-network requests.
- Free ads remain a single adaptive banner at the bottom of the main feed; no interstitials during editing or alarms.
- Retention requirements remain 30-day Trash and 90-day Premium local version history.
- Auto-save debounce remains 300 ms.


## Phase 3 Step 3 — Android biometric app lock and individual note Vault

Scope: Android only. The iOS implementation and validation remain manual/skipped for this pass; Desktop remains out of scope.

Deliverables:
- PBKDF2-HMAC-SHA256 master PIN verifier, protected by an Android Keystore AES-GCM wrapping key; support 4- and 6-digit setup, verification, change, wrong-PIN rejection, and local throttling.
- AndroidX BiometricPrompt with a Keystore-bound CryptoObject for strong fingerprint/face sensors, plus PIN fallback when hardware/enrollment is unavailable.
- Configurable app auto-lock on launch/resume with immediate, 1-minute, 5-minute, and 15-minute background thresholds.
- Per-note Android Keystore AES-256 key aliases and SQLCipher-backed note-ID binding records; fail closed when rows, aliases, or GCM material are missing/malformed.
- Guarded locked-note editor routing and persistent masking across feed list/grid, Search, Calendar, and existing widgets.
- Additive schema-v4 migration from the schema-v3 SQLCipher database; retain the existing Android process-scoped database and repository owner.

Storage/indexing rule: body_cipher already resides inside SQLCipher-encrypted database pages. Do not encrypt it a second time. Keep the FTS5 projection inside SQLCipher and mask locked-note results at presentation. The per-note AES key binds the note ID and is verified before the authenticated editor route; it does not replace SQLCipher or create a parallel body format.

Validation: Android instrumentation covers PIN lifecycle, invalid PIN handling, timeout policy, biometric-unavailable fallback, per-note Keystore bindings and tamper/missing-material rejection, legacy locked-note provisioning, and locked-state presentation/routing. A real fingerprint/face prompt, hardware-backed Keystore security level, device lifecycle/timeout behavior, widgets on OEM launchers, and biometric-enrollment invalidation still require physical-device QA. Do not mark those device checks as passed based only on emulator CI.

Out of scope: iOS changes or gating, Desktop, Phase 4 backups/ads/purchases, accounts/cloud sync, telemetry/analytics/crash SDKs, and INTERNET permission. Open a PR to main and stop without merging until owner approval.



### Phase 4 Step 2 — Android implementation scope amendment

The Android branch `phase4/step2-ads-premium` implements Google Play subscription SKU `vibesync_premium_annual` with ₹299/year as the India reference price and localized Play Billing price display. The accepted base plan must be annual (`P1Y`) and infinitely recurring. Android entitlement metadata is cached in an AES-GCM envelope protected by a non-exportable Keystore key. Purchase signatures, product/package identity, state, token and purchase timestamp are checked before Premium is granted. The signed purchase timestamp is the initial signup time and does not change on renewal; a successful Play active-ownership check refreshes a 365-day annual offline-continuity window from that check time. Without a billing backend, later refunds/revocations/cancellations cannot be detected while offline; after that estimated annual period expires, UNKNOWN fails closed until Play can be queried.

Free advertising is limited to one anchored adaptive Home Feed banner. UMP consent precedes GMA Next-Gen initialization; every banner request defaults to `npa=1`. Premium-first startup skips UMP and GMA Next-Gen. Next-Gen coarse-location collection is disabled. No interstitial, app-open or rewarded advertising is used. Android adds INTERNET plus advertising-ID/Billing permission declarations, without location permission. Note and checklist content must never be supplied to Billing, UMP or AdMob.

Android Premium gates PDF export, automated scheduled local backups, custom hex accent themes, expanded typography, creation of new individual-note Vault locks, and 90-day local version history. Existing locked notes remain unlockable by Free users. Core notes/checklists, views, links, offline voice input, reminders, widgets, Trash, manual encrypted backups, offline ColorNote import and TXT/Markdown export remain Free. Scheduled backup workers never store credentials; a user re-enters the archive password after the due marker.

CI uses fake Billing and ad-startup boundaries. Real Play purchase and restore, store product/base-plan configuration, UMP regional consent, live AdMob delivery and release IDs remain physical-device/publisher setup tasks. This pass is Android-only; iOS source remains untouched and manual/skipped, Desktop is out of scope.



#### Renewal behavior and remaining subscription limitation

The Android cache validity period is refreshed from the last successful Google Play ownership query that returns the subscription as active, not from `Purchase.purchaseTime` (the original signup time, which does not change on renewals). Without a publisher backend or an online Play query, later cancellations, refunds, revocations or authoritative expiry updates cannot be detected; the last locally cached annual continuity window remains in force until it expires or Play is checked again.


## Phase 5 — Privacy audit, Android QA hardening and store release preparation

### Objectives
- Audit note-content isolation, ad startup, SDK collection and resolved Android dependencies before a production release.
- Complete a first-launch welcome and local ColorNote import entry without adding cloud services.
- Harden RTL layout and compact Home Feed banner constraints while keeping the three existing VibeSyncro themes.
- Record OEM-specific reminder/widget caveats as real-device QA rather than making unsupported guarantees.
- Prepare publisher-ready app-ads.txt, Play Data Safety review material, store listing copy and an Android release checklist.

### Android implementation in review
- First-launch welcome copy: “100% On-Device · Zero Cloud · Your Notes Stay Yours”, with a one-tap “Import from ColorNote” hand-off to the existing SAF local-only importer.
- Runtime layout direction is RTL for Urdu, Arabic, Persian and Hebrew. Navigation rail and top-bar labels use single-line ellipsis. Current StringCatalog has 52 locale tags but only English strings; the other languages fall back to English and are not claimed as complete translations.
- Android instrumentation adds welcome/import-entry coverage, RTL direction checks across all three themes, a compact viewport banner-vs-bottom-navigation bound check, and a precise assertion that ad request extras contain only the `npa` flag.
- Android Gradle adds `verifyAndroidPrivacyDependencies`, which resolves debug/release runtime classpaths and rejects known standalone analytics/telemetry/crash artifacts. CI output must be reviewed for the resolved inventory; this targeted deny-list is not a semantic scanner of arbitrary SDKs.

### Privacy and Data Safety decision
- The source review does not find note titles/bodies, checklists, search terms, reminder contents, filenames or backup bytes supplied to Billing, UMP or GMA request builders. It also does not find a publisher note-sync or analytics endpoint in the inspected content paths.
- GMA Next-Gen itself documents automatic collection/sharing of IP-derived approximate location, app interactions, diagnostics and device/account IDs. VibeSync opts out of GMA's default uncaught-exception handler using `disableSdkCrashReporting()`, with an instrumentation assertion; this does not suppress or rule out all GMA diagnostic collection. The current public page describes SDK 25.6.0 while VibeSync pins 1.7.0; the exact-version provider disclosure and release AAB must be reviewed before Play submission.
- Premium-first startup skips UMP/GMA, but Google Play Billing still refreshes subscription ownership/product data. Do not describe all Premium starts as zero network interactions when Play Billing is online.
- The same Android package serves Free and Premium. Google Play Data Safety is package-level and must account for the Free GMA/UMP path; a separate global “Data Not Collected” declaration for Premium behavior is not supported by this shared artifact.
- A source audit is not packet capture. A synthetic-data network capture of the production release artifact remains a release gate.

### OEM and physical-device gates
- Samsung One UI background usage limits, OnePlus OxygenOS Auto launch, Xiaomi HyperOS Background autostart/battery restrictions, and Pixel Doze/standby behavior can affect reminder delivery and widget refresh.
- `SCHEDULE_EXACT_ALARM` remains user-granted special access checked via `canScheduleExactAlarms()`. The product does not use `USE_EXACT_ALARM`, which is auto-granted and restricted to eligible core alarm/calendar use cases.
- All OEM launcher/update checks, physical biometrics, exact-alarm access, notification/Doze behavior, real ColorNote backups, hardware-backed Keystore, live UMP/AdMob and Play purchase/restore remain in the release checklist.
- Narrow-screen and keyboard-open banner/editor layout must be checked on physical devices; the automated test asserts the ad's dedicated row remains between the feed content and bottom navigation in the CI viewport.

### Documentation deliverables
- [Android privacy audit](PRIVACY-AUDIT.md)
- [Google Play Data Safety preparation](PLAY-DATA-SAFETY.md)
- [Store listing draft](STORE-LISTING.md)
- [Android release checklist](RELEASE-CHECKLIST.md)
- [app-ads.txt template](app-ads.txt.template) — replace the publisher ID externally before deployment.

### Scope and completion gate
- Android plus product/privacy/store documentation only. iOS remains unverified/manual and Desktop remains deferred.
- Do not modify release signing configuration or the signed-release workflow absent a verified defect.
- No cloud note storage/sync, accounts, analytics, telemetry, crash-reporting product, plaintext persistence, plaintext backup, or Desktop persistence bridge.
- Complete the exact-head Android CI run and review the resolved dependency inventory before requesting merge approval. Physical-device QA and publisher configuration remain release blockers after automated CI.
