# Contributing to VibeSync

Thank you for helping build VibeSync: ColorNote Notepad, Notes & To-Do. The project is owned by VibeSyncro Technologies Pvt Ltd and is currently in documentation-only Phase 0.

## Before contributing

Read:

- [Product specification](docs/PRODUCT.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Roadmap](docs/ROADMAP.md)
- [Security policy](SECURITY.md)
- [Privacy policy](PRIVACY.md)

For Phase 0, contributions must be limited to documentation, licensing, and policy pages. Application code begins only after the Phase 1 architecture and platform decisions are approved.

## Branching model

Use short-lived branches from the current default branch:

- **docs/<topic>** for documentation and policy work.
- **feature/<area>-<short-description>** for product features.
- **fix/<area>-<short-description>** for bug fixes.
- **test/<area>-<short-description>** for test-only changes.
- **build/<area>-<short-description>** for build and tooling changes.

Do not work directly on the default branch unless the repository owner explicitly requests it. Keep each branch focused and rebase or update it against the latest default branch before requesting review.

## Commit conventions

Use Conventional Commits:

- docs: clarify local backup policy
- feat(editor): add checklist note model
- fix(search): update FTS index on note edits
- test(reminders): cover daylight-saving transitions
- build(android): configure platform scaffolding

Write the subject in the imperative mood. Keep unrelated changes in separate commits. Do not include generated build outputs, secrets, signing material, personal data, or real user notes.

## Code-style expectations

When application code is introduced:

- Follow the approved Phase 1 architecture decision record; do not mix KMP/Compose Multiplatform and Flutter implementations.
- Keep domain rules independent from platform UI and OS services.
- Use explicit interfaces for persistence, notifications, secure key storage, billing, and advertising.
- Make data migrations versioned, tested, and reversible where practical.
- Keep disk and cryptographic work off the UI thread.
- Prefer small testable units, immutable state, meaningful errors, and cancellation-safe asynchronous work.
- Provide accessible labels, keyboard support on desktop, and scalable layouts.
- Localize user-facing strings; English is the fallback locale.
- Never log note contents, checklist text, secrets, keys, or purchase tokens.

## Non-negotiable privacy rule

**No app telemetry and no cloud note storage. No analytics, tracking, remote note-sync, or general-purpose cloud SDKs may be introduced.**

The only planned network-facing product integrations are the explicitly disclosed store purchase flows and the Free-tier AdMob/UMP advertising path. These integrations must remain isolated from note content. Premium must not initialize AdMob or send ad requests. Do not add any other network integration without explicit product-owner approval and a corresponding policy review.

The zero-cloud promise applies to notes, checklists, reminders, revisions, and backups. User-initiated exports to a destination selected by the user are a separate, explicit action.

## Documentation lint

Run the Markdown linter from the repository root:

~~~sh
npx --yes markdownlint-cli2 "**/*.md" "#node_modules"
~~~

The command downloads and runs markdownlint-cli2 through npm when needed. Do not commit dependency caches or generated files. Fix lint findings in the source Markdown rather than suppressing rules without justification.

## Pull requests

Open a pull request against the default branch. Include:

1. A concise problem statement and scope.
2. The user-visible or architectural impact.
3. The files changed and any migration or policy implications.
4. Tests and exact commands run, with results.
5. Screenshots or recordings for UI changes, using synthetic data only.
6. Any privacy, security, accessibility, or localization impact.

Before requesting review, confirm:

- [ ] The change is within the approved roadmap phase.
- [ ] No secrets, user data, or generated build artifacts are included.
- [ ] No new telemetry, cloud note storage, or unapproved SDK/network path was added.
- [ ] Local data protection, backup, and deletion semantics remain intact.
- [ ] Tests and documentation lint pass, or any blocker is clearly reported.
- [ ] The PR does not claim implementation or verification that has not occurred.

Wait for review and approval before merging. Do not merge your own PR unless the repository owner requests it.
