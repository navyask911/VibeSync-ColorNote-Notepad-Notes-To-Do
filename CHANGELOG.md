# Changelog

All notable changes to VibeSync will be documented in this file.

This project follows the spirit of [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Until the first application release, this log records architecture, database foundation, and scaffolding changes only.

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
- Added SQLCipher-only Android/iOS database adapters, the exact local schema, repository CRUD/FTS5 indexing, autosave and lifecycle flush support, and undo/redo infrastructure. Desktop persistence remains blocked pending an approved integration.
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
