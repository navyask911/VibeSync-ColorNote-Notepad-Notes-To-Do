# Android UI redesign

This document records the Android presentation and interaction changes on `ui/minimal-redesign`.

## Product identity

- Launcher label: **VibeSync Notes** (`@string/app_name`).
- About copy: “A simple notepad and checklist app. Notes are stored locally on this device.”
- Import actions use the neutral label **Import notes**. The existing importer implementation and supported input formats are unchanged.

## Home feed

- The home feed header contains the app identity, drawer action, View and color action, and overflow menu.
- Search is opened from the overflow menu and collapses with its close action. The existing FTS5 query and snippet-mark rendering are retained.
- The single-line sort control retains Color, Modified Date, Created Date, Alphabetical, and Next Reminder Time.
- The View and color dialog exposes List, Details, Grid, and Large grid. These map to Compact List, Detailed List, Sticky Grid, and a three-column phone grid when the available width is at least 360dp; the compact 320dp layout remains two columns.
- Pinned grouping, tag filtering, color filtering, locked-note masking, and multi-select remain available.
- One FAB opens Text note, Checklist, and Voice note choices. Voice note remains reachable here; the editor's offline voice input remains in the editor overflow menu.

## Navigation and editor

- Notes, Calendar, Archive, Trash Bin, Backup, and Settings are presented in a left navigation drawer. Per-destination saveable state and existing `vibesync://` route handling remain in place.
- Secondary destinations have a consistent Back control. The editor uses its own save/back action.
- The editor uses a color-tinted full-screen surface, ruled lines for text notes, a title field and save action in the top bar, a color swatch, and an overflow menu for secondary actions. Editing state and the modified timestamp are shown below the top bar.
- Undo and Redo are centered at the bottom. Checklist item entry, Enter-to-add, checking, and drag ordering remain in the existing editor; Move checked to bottom and Uncheck all are in the overflow menu.

## Multi-select

- Long-press enters selection mode with close, selected/total count, and select-all controls.
- Archive, Delete, Color, and Reminder are in the bottom action row.
- More contains Check, Duplicate, Pin to the top, Send, and Lock. Actions reuse the existing repository methods and Vault/Premium lock gate. Send excludes locked-note content.

## Advertising and protected behavior

- The Home feed banner is placed in the bottom slot and requests the standard 320x50 `AdSize.BANNER`; the 320x100 large-banner request is removed.
- The existing Premium-first initialization gate, free-tier-only Home banner condition, and non-personalized request extra (`npa=1`) are unchanged.
- SQLCipher/FTS5 schema and migrations, repository semantics, monetization entitlement rules, signing configuration/workflows, and CI workflow structure are not changed.
- No iOS/Desktop sources, cloud storage, telemetry, analytics, or crash SDKs are added.

## Instrumentation coverage

The updated Android UI tests cover the drawer and Back path, toggleable search, the FAB picker, four feed views, all five sort options, multi-select actions, the editor toolbar/status/swatch/Undo-Redo, and banner placement. The compact/normal width case checks the 50dp bottom banner plus drawer, color filtering, editor controls, multi-select bar, and bulk color picker at 320dp and 400dp.
