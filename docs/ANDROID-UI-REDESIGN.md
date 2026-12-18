# Android UI redesign

This document records the Android UI alignment on `ui/minimal-redesign`. The three-screen reference is a layout and hierarchy guide; note titles and contents always come from the existing encrypted local repository.

## Home feed

- The Home app bar presents the hamburger, **VibeSync Notes** title, direct Search action, View and color action, and overflow action. App-bar icon controls use 48dp touch targets with centered 24sp glyphs.
- Search is collapsed initially. Its direct app-bar action reveals a slim single-line field above the sort row. Search continues to use the existing repository FTS5 query and highlighted snippets; no new search index or persistence is introduced.
- The single-line sort selector begins at **Sort by modified time** and retains Color, Modified Date, Created Date, Alphabetical, and Next Reminder Time.
- The default feed presentation is Detailed List, so live text previews and checklist items are visible immediately. The View and color dialog retains List, Details, Grid, and Large grid; the existing compact 320dp layout remains two columns when a grid mode is selected.
- Sticky-note cards keep their live repository color, title, checklist/text preview, and formatted modified date. Checklist card rows are read from the existing checklist repository method; checked rows use a checkmark and strikethrough. Search results continue to show highlighted snippets instead of replacing them with sample checklist content.
- Pinned grouping, tag filtering, color filtering, locked-note masking, restore/archive controls, and multi-select remain available.
- One rounded-square FAB opens the existing Text note, Checklist, and Voice note picker. New notes remain live repository records; the UI does not seed any reference-mockup sample titles or placeholder text.

## Navigation drawer

- The left overlay drawer contains the **VibeSync Notes** header and **Notes & To-Do** subtitle.
- Navigation remains in the order Notes, Calendar, Archive, Trash Bin, divider, Backup, Settings. Android drawer entries use compact leading glyphs and the selected destination retains Material 3's rounded selected treatment.
- Destination state, deep-link parsing, route history, and system Back behavior remain in the existing navigation state holder. Secondary destinations use the shared top-bar Back control.

## Checklist editor

- The editor fills the available screen with the selected sticky-note color. Its top bar places Save and the editable 20sp title on the left, then a 48dp color swatch and overflow menu on the right.
- The status row shows **Editing** and a concise local modified timestamp (for example, `Dec 18, 5:30 PM`).
- Checklist editing retains persisted row updates, checkbox state, strikethrough for checked items, and drag reordering. A focused empty input row stays at the end; Enter commits its text as a checklist row and returns focus to the next empty row.
- The overflow menu retains Pin, Reminder, Lock, Archive, Delete, Export / Send, Move checked to bottom, and Uncheck all. Undo and Redo are centered 48dp icon-only controls at the bottom.
- Text-note editing retains horizontal ruled lines and the existing local link, formatting, version history, and offline voice-input actions.

## Typography and controls

- All three baseline VibeSyncro themes (Privacy Clarity, Cyber Secure, Safety Warmth) use the same SansSerif Material 3 type scale; only their color schemes differ. The Premium appearance controls remain separate, user-selected overrides.
- The shared type slots use: displayLarge 36/44 Normal; displayMedium 32/40 Normal; displaySmall 28/36 Medium; headlineLarge 28/36 Medium; headlineMedium 24/32 Medium; headlineSmall 20/26 Medium; titleLarge 20/26 Medium; titleMedium 16/22 SemiBold; titleSmall 14/20 Medium; bodyLarge 15/22 Normal; bodyMedium 14/20 Normal; bodySmall 12/16 Normal; labelLarge 14/20 Medium; labelMedium 12/16 Normal; labelSmall 12/16 Normal (font size / line height in sp).
- Filled and outlined controls use 24dp horizontal content padding; text buttons use 12dp. Buttons have at least 48dp height and icon buttons use 48dp square targets. Adjacent button groups use explicit spacing where they share a row.

## Advertising and protected behavior

- The single Free-tier banner remains in the Home feed's bottom slot only, uses the standard 320x50 `AdSize.BANNER`, and is anchored below the feed with the FAB above it. There is no banner in the drawer, editor, or secondary screens.
- The Premium-first startup gate, Free-only banner eligibility, non-personalized request extra (`npa=1`), and monetization guard are unchanged.
- SQLCipher/FTS5 schema, migrations, repository semantics, entitlement/ad-gating logic, release signing, and CI workflow configuration are unchanged. No iOS/Desktop source changes are included.

## Instrumentation coverage

The branch retains its 88-test Android instrumentation source baseline across 12 suites; existing tests are updated rather than adding or deleting test cases. UI coverage includes the drawer route/Back path, direct collapsible search, live checklist previews, the FAB picker, four feed views, all sort orders, multi-select, editor title/status/swatch/Undo-Redo, and Home-only banner placement. Compact and normal width checks cover 320dp and 400dp, including 48dp primary targets, drawer bounds, FAB/banner separation, banner height/bottom anchoring, editor controls, multi-select actions, and the bulk color picker. The CI AVD is physically 320px wide; the 400dp case keeps that pixel viewport in bounds and uses a proportionally adjusted Compose density to exercise a wider logical layout.

## Deliberate differences from the reference image

- No example note title, checklist content, or placeholder prose from the reference is inserted into the database or rendered as sample content. Cards display the user's actual local notes.
- The sort control and available feed filters remain directly below the top app bar because those are existing functional controls.
- Android uses text glyphs styled as compact icons rather than introducing a new icon-pack dependency or third-party assets.
