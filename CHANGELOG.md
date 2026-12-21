# Changelog

All notable changes to VibeSync will be documented in this file.

This project follows the spirit of [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Entries summarize notable product, platform, and repository changes.

## [1.2.0] — 2026-12-21

### Added
- Added a 22-language localization experience with an in-app language switcher and AppCompat per-app language support, including Arabic right-to-left layout and English fallback for missing translations.
- Added live note text-size controls from 12–28sp: a Settings control and editor A− / A+ actions in the overflow menu. Ruled-line spacing follows the selected size, and checklist text wraps across lines.
- Added long-press note controls and editor actions with outlined icons in the contextual bottom action bar and its More menu.

### Changed
- Applied Tinos serif typography throughout the note experience.
- Cleaned up the Main Feed top bar by removing its non-functional three-dot overflow, showing the full “VibeSync Notes” title without ellipsis, and aligning the #tag filter pill with the sub-bar controls. The functional Note Editor three-dot overflow remains.
- Clarified Backup & Restore versus “Import from another app”, added explicit VibeSync-only restore helper copy, and made restore less prominent during first launch.
- Added an adaptive launcher icon with a foreground asset and #FDF8F2 background.
- Kept monetization to AdMob banner ads using the configured production identifiers; removed Play Billing and in-app purchases for this release.

### Fixed
- Corrected ruled-line alignment using TextLayoutResult line geometry, including Kannada text, multiline content, and wrapped URLs.

### Release
- Bumped the Android app version to 1.2.0 (versionCode 3).
- Enabled R8 release minification and resource shrinking.

## [1.1.0] — 2026-12-19

### Added
- Android About Us screen with publisher and app information links.
- Adaptive Android launcher icon resources alongside the existing launcher icons.

### Changed
- Refreshed the Android notes feed, navigation, and editor experience, including feed filtering and empty states.
- Set the Android application ID to `com.vibesyncNotepad.android`.
- Enabled R8 release minification and resource shrinking.
- Refreshed Android release and signing documentation.
- Completed 22-language localization, Tinos serif typography with adjustable note text size, fixed ruled-line alignment, and long-press note/editor controls; removed Play Billing for the initial release (AdMob banner ads only).
- Removed Play Billing and IAP for the initial 1.1.0 release; all app features are free and supported by the consent-gated Home Feed AdMob banner.

## [Unreleased]

### Added
- Foundation documentation for product, architecture, roadmap, monetization, privacy, security, contribution, and FAQ.
- Static-site-ready landing page draft and app-ads.txt example.
- Multiplatform-friendly repository placeholders and editor/tooling ignore rules.

### Notes
- Phase 1 Step 1 is complete. Phase 1 Step 2 adds the encrypted local database and autosave foundation; its PR remains subject to review.
- The referenced roadmap pack and monetization PDF were not available for exact-source verification; PDF-specific feature rows and prompt tips remain to be reconciled.

### Changed
- Selected Kotlin Multiplatform + Compose Multiplatform as the Phase 1 foundation.
- Added Android, iOS, and Compose Desktop application shells, typed design tokens, and 52-language runtime locale selection.
- Added SQLCipher-only Android/iOS database adapters, the exact local schema, repository CRUD/FTS5 indexing, autosave and lifecycle flush support, and undo/redo infrastructure. Desktop is a future option and is out of scope for this step.
- Verified branding assets and connected supplied Android/iOS app-icon resources.

### Phase 1 Step 2 (pending PR review)
- Added SQLCipher AES-256 local storage using Android Keystore and Apple Keychain protected keys.
- Added transactional repository CRUD, FTS5 highlighting, foreign-key cascades, cold-open and encryption tests.
- Added 300 ms debounced atomic editor snapshot autosave, lifecycle flush hooks, and bounded session undo/redo.
- Desktop persistent notes are out of scope for this step; no plaintext SQLite fallback is permitted.

## [0.1.0] — Docs bootstrap

### Added
- Initial project documentation structure.
- Proprietary license notice.
- Product positioning: local-first, zero app telemetry, Free with limited advertising, and ₹299/year Premium target.
