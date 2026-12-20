# Android UI redesign

This document records the Android UI alignment on `ui/minimal-redesign`. The three-screen reference is a layout and hierarchy guide; note titles and contents always come from the existing encrypted local repository.

## Home feed

- The Home app bar presents the hamburger, **VibeSync Notes** title, outlined Search action, Grid / List and color options action, and three-dot overflow action. Icons use a consistent thin-stroke 24dp Canvas treatment in 48dp touch targets; no external icon pack is added.
- Search is collapsed initially. Its direct app-bar action reveals a slim single-line field above the sort row. Search continues to use the existing repository FTS5 query and highlighted snippets; no new search index or persistence is introduced.
- The single-line sort selector begins at **Sort by modified time** and retains Color, Modified Date, Created Date, Alphabetical, and Next Reminder Time.
- The default feed presentation is Detailed List, so live text previews and checklist items are visible immediately. The View and color dialog retains List, Details, Grid, and Large grid; the existing compact 320dp layout remains two columns when a grid mode is selected.
- Sticky-note cards use a softly muted version of the saved amber, sage, sky, lavender, and paper-like palette, rounded corners, generous padding, a clear title/body hierarchy, and a subdued right-aligned modified date. Cards retain their live repository title, checklist/text preview and completion state. Checked rows use a checkmark and strikethrough; search results continue to show highlighted FTS5 snippets.
- Pinned grouping, tag filtering, color filtering, locked-note masking, restore/archive controls, and multi-select remain available. Long-pressing a note card (including its title/header) enters selection mode; the header exposes Close, the selected/total count, and a labeled Select All action. The compact contextual row keeps Archive, Delete (move to Trash), Color, Reminder, and More visible with 48dp touch targets at narrow phone widths. More contains Pin/Unpin, Check, Duplicate, Send, and the existing guarded Lock/Unlock actions, so secondary controls do not push the More target outside the viewport. Selection mode replaces the compact ad slot and hides the create FAB so the controls do not overlap either surface. Checklist preview checkboxes remain independently tappable; tapping one updates the saved item/completion state without opening the card.
- One bottom-right rounded-square FAB uses a deep slate-blue surface and crisp white plus icon. It opens the existing Text note, Checklist, and Voice note picker and stays above the 50dp bottom banner slot. New notes remain live repository records; no sample titles or placeholder notes are seeded.

## Navigation drawer

- The left overlay drawer contains a bold **VibeSync Notes** header, muted **Notes & To-Do** subtitle, and a right-aligned 48dp close button.
- Navigation order is **Notes Feed**, **Calendar View**, **Archive**, **Trash Bin**, **Backup & Vault**, **Settings**. The active destination uses a full-width rounded deep slate-blue pill with white icon and label; inactive items use charcoal text/icons on a clean light surface.
- Route selection, deep-link parsing, saved destination state, route history, and system Back handling remain in the existing navigation state holder. Secondary destinations use the shared top-bar Back control.

## Localization and language selection

- A globe/language action is visible in the Home feed app bar and secondary-screen app bars, with a matching selector in Settings. These controls use 48dp touch targets and localized Language accessibility descriptions.
- The in-app picker and Android per-app language configuration share the same 22 locale tags. Selecting a locale updates the active Compose language and calls `AppCompatDelegate.setApplicationLocales`; the AppCompat locale metadata holder stores the choice so it is restored on the next launch. English (`en-US`) is the default, and untranslated `StringCatalog` keys and Android resources fall back to the English source values.
- Android's `@xml/locales_config` lists all picker locales for Android system language settings. The app declares RTL support and applies a right-to-left Compose layout for Arabic only.
- The retained Batch 1 Android resources cover the 15 translated keys in `values-ar` and `values-bn-rBD`. Retained Batch 2 translations cover German (`values-de-rDE`), Spanish (`values-es-rES`), and French (`values-fr-rFR`) across all 37 Android string resources and the shared StringCatalog. App/product names remain branded in English; the other 16 selectable locales and any untranslated keys use the English fallback pending later batches.

## Checklist editor

- The editor fills the available screen with the selected sticky-note color. Its top bar places Save and the editable 20sp title on the left, then a 48dp color swatch and overflow menu on the right.
- The status row shows **Editing** and a concise local modified timestamp (for example, `Dec 18, 5:30 PM`).
- Checklist editing retains persisted row updates, checkbox state, strikethrough for checked items, and drag reordering. A focused empty input row stays at the end; Enter commits its text as a checklist row and returns focus to the next empty row.
- The overflow menu retains Pin, Reminder, Lock, Archive, Delete, Export / Send, Move checked to bottom, and Uncheck all. Undo and Redo are centered 48dp icon-only controls at the bottom.
- Text-note editing retains horizontal ruled lines and the existing local link, formatting, version history, and offline voice-input actions. The ruled lines are painted by a draw-only background layer beneath the body BasicTextField; it has no pointer-input handler, leaving long-press selection, selection handles, cursor placement, and the platform Copy/Paste/Select All toolbar on the text field. Title, body, and checklist BasicTextFields continue to use standard Android text-selection and clipboard behavior; formatting, Find, Undo, and Redo remain in the editor controls. Line positions still come from the body's measured TextLayoutResult.getLineBottom() values.

## Typography and controls

- All three baseline VibeSyncro themes (Privacy Clarity, Cyber Secure, Safety Warmth) share a serif Material 3 type family. Android bundles Tinos regular, bold, italic, and bold-italic from Google Fonts; Tinos is metrically compatible with Times New Roman and licensed under SIL OFL 1.1. The complete font license is packaged at `shared/src/androidMain/res/raw/tinos_ofl.txt`. Explicit user-selected Sans Serif, Monospace, and Cursive family overrides remain available.
- Text-note bodies default to **14sp** and can be adjusted independently from the app-wide typography scale in Settings from **12sp to 28sp**. The value is stored locally in the existing `vibesync.appearance` SharedPreferences file under `note_text_size_sp`; it is not stored in note records or coupled to note color.
- Android's ruled-line editor uses the text field's measured `TextLayoutResult.getLineBottom()` positions. Its line height scales to 1.5 times the selected note text size, and stale line geometry is cleared before remeasurement on size changes. The Canvas and text field remain in the same scrollable content.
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
- Android draws its own thin-stroke 24dp line icons on Compose Canvas for the drawer, top bar, editor actions and FAB; this avoids a heavy icon library and external assets.
