# ADR 0001: Multiplatform framework and application architecture

- **Status:** Accepted for Phase 1 Step 1 scaffolding, subject to the database compatibility conditions below.
- **Date:** 16 December 2026
- **Decision owner:** VibeSyncro Technologies Pvt Ltd
- **Scope:** Android, iOS, Windows, macOS, and Linux.

## Context

VibeSync is a local-first notes and checklist application with one product model across mobile and desktop. It requires shared domain and presentation behavior, native access to platform key storage and notifications, SQLCipher AES-256 database encryption, SQLite FTS5, three design themes, nine sticky-note colors, and a 52-language runtime selector with English fallback. There is no existing application implementation to preserve.

The architecture must preserve these constraints:
- No account requirement or cloud note storage.
- No app telemetry, analytics SDKs, or tracking.
- Note, checklist, reminder, revision, and backup content remains local.
- Platform services are accessed through narrow interfaces.
- No plaintext database fallback is permitted if encrypted persistence is unavailable.

## Options considered

### Option A — Kotlin Multiplatform + Compose Multiplatform

**Advantages**
- Kotlin Multiplatform core support and Compose Multiplatform UI support are stable for Android, iOS, and JVM Desktop.
- Compose Multiplatform provides a shared declarative UI for common note and checklist surfaces while platform entry points retain native lifecycle integration.
- Kotlin allows shared domain and data contracts while narrow platform adapters isolate key stores, notification schedulers, and store APIs.
- KMP can separate platform application entry points from shared domain and UI code.

**Costs and risks**
- iOS requires an Xcode host project and Gradle-produced framework integration.
- SQLCipher integration is platform-specific. The official Community Edition has Android and Apple paths, but a supported Community Edition JDBC driver for Compose Desktop JVM is not established by vendor documentation.
- The desktop encrypted database adapter requires a native bridge or a separately approved licensed integration. It must not fall back to plaintext SQLite.

### Option B — Flutter

**Advantages**
- Flutter supports Android, iOS, Windows, macOS, and Linux desktop.
- One Dart UI codebase can target the intended platforms.
- Flutter has a mature tooling and package ecosystem for common UI and app workflows.

**Costs and risks**
- Selecting Flutter would move shared domain and UI code from Kotlin to Dart; it would not remove the need for native plugins or FFI for SQLCipher, DPAPI/Keychain/Keystore, reminders, and platform store APIs.
- The repository's preferred stack direction and architecture documentation specify KMP/Compose as the starting point.

### Option C — Native UI per platform with shared Kotlin domain

This retains a shared Kotlin domain but duplicates note-taking UI across Android, SwiftUI, and desktop technology. It increases UI maintenance cost and does not remove the desktop SQLCipher bridge issue.

## Decision

**Select Kotlin Multiplatform + Compose Multiplatform.**

Module boundaries:

| Path | Responsibility |
|---|---|
| shared/ | KMP common domain and presentation, shared Compose UI, typed theme/palette tokens, locale catalog, repository contracts, and common tests |
| apps/android/ | Android application entry point, lifecycle integration, generated launcher resources, and Android-specific capability adapters |
| apps/ios/ | SwiftUI/Xcode application host, Compose UIViewController bridge, iOS-specific capability adapters, and supplied AppIcon asset catalog |
| apps/desktop/ | Compose Desktop JVM entry point for Windows, macOS, and Linux; native OS adapters are added only with platform verification |

Platform services remain behind interfaces. Domain types must not depend on Android framework, UIKit, Win32, Swing, billing SDK, or advertising SDK types.

## Toolchain baseline

| Component | Version / target |
|---|---|
| Kotlin Multiplatform | 2.5.0 |
| Compose Multiplatform | 1.13.0 |
| Android Gradle Plugin | 9.4.1 |
| Gradle | 9.8.1 |
| Xcode | 27.0 |
| Android | compile SDK 37.1 (API 37, minor API level 1); target SDK 36; min SDK 24 |
| iOS | iOS 14.0 minimum |
| Desktop | Compose Desktop JVM; 64-bit platforms |

The Kotlin Multiplatform compatibility guide lists Kotlin 2.5.0 as compatible with Gradle 8.14–9.8.1, AGP 8.8.2–9.4.1, and Xcode 27.0. The scaffold uses the upper supported Gradle/AGP versions and Xcode 27.0. The shared KMP library uses the dedicated com.android.kotlin.multiplatform.library plugin rather than the legacy Android target DSL. Compose Multiplatform 1.13.0 requires Android compile SDK 37.1 and min SDK 24; it also supports iOS 14+, Windows 10+, macOS 13 ARM64+, and Ubuntu 20.04+ on 64-bit targets. The application keeps target SDK 36 while compiling against API 37.1.

## SQLite and FTS5 compatibility

The scaffold uses AndroidX SQLite 2.7.1 and its bundled SQLite driver for a consistent KMP implementation. Google's KMP driver matrix documents BundledSQLiteDriver for Android, iOS, Mac, Linux, and JVM Desktop.

A common test creates an FTS5 virtual table, inserts a note-like row, and queries it with MATCH. CI is configured to run this test on JVM desktop runners and the iOS simulator; the Android SQLCipher instrumentation test also exercises FTS5. These tests validate FTS5 only on binaries where they actually execute. They do not prove that all release artifacts pass.

## SQLCipher AES-256 compatibility

SQLCipher 4.22.0 is the evaluation baseline. It is a maintenance release for SQLCipher 4; SQLCipher 5.0.0-rc.1 is a release candidate and is not selected for production scaffolding.

| Platform | Vendor integration path | Phase 1 status |
|---|---|---|
| Android | Community Edition net.zetetic:sqlcipher-android:4.22.0 AAR | Dependency configured; instrumentation smoke test checks cipher version, encrypted file header, and FTS5 behavior |
| iOS | Community Edition SQLCipher.swift Swift Package at 4.21.0 (latest stable Swift package tag observed) | Package linked by Xcode host; build resolution pending CI; encrypted runtime test still required |
| Windows / macOS / Linux Desktop JVM | No SQLCipher JVM Community Edition driver selected | **Blocked pending an approved native/JVM bridge and distribution/licensing decision** |

The SQLCipher vendor integration matrix lists Android Community Edition and Apple Community Edition integrations. It documents native Windows C/C++ and Linux shared/static library integration paths, while its Java JDBC integration is marked Enterprise Only. A Compose Desktop JVM process therefore needs a supported native bridge or an approved Enterprise JDBC license. This scaffold does not claim that a Community Edition JVM adapter is available.

Actual FTS5 availability must be verified inside each SQLCipher binary with platform smoke tests. A build flag in upstream source is not proof that a packaged binary includes FTS5.

### Required follow-up before database implementation

1. Run the Android SQLCipher instrumentation test on an emulator. Record the cipher version, FTS5 MATCH result, and non-SQLite file header.
2. Resolve and build the iOS SQLCipher Swift Package with Xcode 27.0. Add an encrypted database runtime test before implementing iOS persistence.
3. Select and validate a Desktop SQLCipher integration for Windows, macOS, and Linux JVM. Obtain approval for any commercial/Enterprise license if a Community Edition native bridge is not viable.
4. Verify that every packaged SQLCipher binary includes FTS5.
5. Add key generation and platform secure-key adapters. Never store raw key material beside the database or silently fall back to plaintext.

## Design tokens and localization

The common module exposes typed identifiers for three themes and nine sticky-note colors. The initial theme and color values require visual/accessibility review for contrast and product-owner approval. Theme switching is local UI state in the scaffold.

LanguageCatalog contains 52 unique BCP-47 tags. The selector switches language state at runtime. English strings are the only supplied translations; missing locale keys fall back to English. Durable preference storage and the complete translation catalog are not part of this scaffold.

## Branding integration

- Android Gradle's `copyBrandingLauncherIcons` task copies `branding/android/mipmap-*/*.png` into generated resources; `AndroidManifest.xml` uses `@mipmap/ic_launcher`. The task does not consume the separately supplied adaptive foreground and does not require adaptive XML or a background color resource. No round-icon resource is referenced.
- The new icon intake designates the ZIP's 1024×1024 `appstore.png` as `branding/icon-master/vibesync-icon-master-1024.png`. The binary files are pending manual maintainer upload; destinations and dimensions are recorded in `branding/INTAKE-MANIFEST.md`.
- iOS AppIcon asset-catalog re-intake is deferred. Desktop icon settings are omitted. No Windows .ico, macOS .icns, or Linux desktop PNG export is present.

## Privacy and scope guardrails

- No note cloud storage, app telemetry, analytics SDKs, or network note synchronization.
- No advertising SDK is added in this scaffolding step. Free/Premium advertising work remains deferred until the entitlement manager and startup gate are designed and tested.
- No purchase SDK integration is added in this step.
- Reminders, widgets, Vault UI, note editing, checklist workflows, import, version history, and backup UX remain future phases.
- This step includes application shells, typed design infrastructure, locale selection, and database capability smoke tests only.

## Consequences

Shared UI and domain rules can be implemented once for Android, iOS, and Desktop. Native application entry points retain access to platform APIs without leaking OS types into the common domain.

The principal unresolved technical risk is Desktop SQLCipher integration. It must be resolved before implementing persistent desktop notes. No plaintext fallback is allowed.


## Primary technical references

- [Kotlin Multiplatform supported platform stability](https://kotlinlang.org/docs/multiplatform/supported-platforms.html)
- [Kotlin Multiplatform compatibility guide](https://kotlinlang.org/docs/multiplatform-compatibility-guide.html)
- [Compose Multiplatform compatibility and supported platforms](https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html)
- [AndroidX SQLite for KMP](https://developer.android.com/kotlin/multiplatform/sqlite)
- [SQLCipher Android Community Edition](https://www.zetetic.net/sqlcipher/sqlcipher-for-android-community/)
- [SQLCipher Swift Package releases](https://github.com/sqlcipher/SQLCipher.swift/releases)
- [SQLCipher integration documentation and edition matrix](https://www.zetetic.net/sqlcipher/documentation/)
- [SQLCipher 4.22.0 and 5.0.0-rc.1 release notes](https://www.zetetic.net/blog/)
