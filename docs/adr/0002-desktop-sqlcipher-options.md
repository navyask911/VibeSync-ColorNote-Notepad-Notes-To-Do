# ADR 0002: Desktop SQLCipher integration options

- **Status:** Proposed — **approval required**. No option is approved or implemented.
- **Date:** 16 December 2026
- **Scope:** Compose Desktop JVM on Windows, macOS, and Linux.
- **Decision owner:** VibeSyncro Technologies Pvt Ltd

## Context and non-negotiable constraint

The SQLCipher JDBC driver is an Enterprise-only vendor feature. The open-source SQLCipher Community Edition provides native library/source integration paths, but this review has not identified a vendor-supported, turnkey Community Edition JDBC driver for JVM Desktop.

Persistent desktop notes must remain encrypted at rest. **There is no plaintext SQLite fallback.** A missing native library, failed cipher initialization, unsupported platform/architecture, or encrypted database open/reopen failure must stop persistence with a clear error. Do not silently create or open a standard SQLite database.

## Options

### A. Open-source SQLCipher Community Edition with a small JNI bridge

Build the SQLCipher Community Edition native library for each supported desktop OS/architecture and expose a narrow Kotlin/JVM API through a maintained JNI wrapper. Keep SQLCipher's C API and encrypted database format as the storage engine.

- **Advantages:** avoids Enterprise JDBC licensing; retains SQLCipher format and behavior across Android, iOS, and Desktop; a narrow JNI surface makes it possible to explicitly fail closed on native-load, keying, and cipher errors.
- **Costs:** maintain native builds, packaging, ABI compatibility, signing/notarization, and per-platform integration tests; this is a project-owned bridge, not a prebuilt vendor-supported Community JDBC driver.
- **License note:** SQLCipher Community Edition is open source under the vendor's BSD-style license terms; retain the required notices/attribution and verify the exact source and binary license obligations for the selected release.

### B. Open-source JVM FFI (JNA or JNR-FFI) over SQLCipher Community Edition

Use an open-source JVM foreign-function interface to call the SQLCipher Community Edition C API in project-built native libraries, rather than writing the JNI glue manually.

- **Advantages:** smaller amount of hand-written native binding code; JVM-side API can remain Kotlin-friendly.
- **Costs:** still requires native builds and correct library packaging for every OS/architecture; FFI declarations, memory ownership, callbacks, and native error mapping must be audited. This is a bridge building block, not an official SQLCipher JDBC distribution.
- **Guardrail:** bind only to the SQLCipher-enabled native library. Never fall through to the system SQLite library.

### C. Adapt/fork an open-source SQLite JDBC layer

A project could maintain an adaptation of an open-source JDBC driver such as Xerial SQLite JDBC, replacing its ordinary SQLite native payload and connection initialization with SQLCipher Community Edition.

- **Advantages:** potential reuse of JDBC connection and statement APIs familiar to JVM code.
- **Costs:** high maintenance burden across upstream driver updates and all native packaging variants; a default or partially packaged Xerial driver uses ordinary SQLite and is unacceptable. Every platform artifact and runtime load path would need tests proving that only SQLCipher is reachable.
- **Guardrail:** the unmodified SQLite JDBC artifact is not an acceptable substitute.

### D. Official SQLCipher JDBC — Enterprise Edition

Zetetic documents its JDBC driver as an Enterprise feature. It provides a packaged JDBC integration with native libraries for supported desktop environments, reducing custom bridge and packaging work.

- **Advantages:** official vendor integration and support path; simpler application-facing JDBC usage than maintaining a custom bridge.
- **Costs / licensing:** requires a SQLCipher Enterprise subscription or other applicable commercial agreement. Obtain written confirmation of pricing, allowed deployment/redistribution, supported architectures, update rights, and support terms before selection. Do not assume Community Edition licensing covers the JDBC driver.
- **Status:** not purchased, selected, or integrated in this pass.

### E. Encrypted snapshot storage with SQLite only in memory

As an alternative to an encrypted SQLite file, run SQLite strictly as an in-memory database and persist only an authenticated-encryption snapshot (for example, AES-256-GCM) in an application-owned encrypted container. The key must come from the platform secure-key facility, not from a sidecar file.

- **Advantages:** persistent files are encrypted snapshots rather than SQLite database pages; avoids a plaintext on-disk SQLite fallback and does not require a desktop SQLCipher JDBC driver.
- **Costs:** requires a carefully tested snapshot/restore protocol, atomic replacement, crash recovery, memory budgeting, key rotation, and protection against temporary-file or journal spills. SQLite must be explicitly memory-only (including temporary storage); startup must reject a missing/invalid encrypted snapshot rather than initialize an empty plaintext database. This materially changes persistence and recovery behavior and needs a separate design/security review.

## Recommendation

**Recommend Option A: a narrow project-owned JNI bridge to SQLCipher Community Edition, subject to approval.** It preserves the SQLCipher encrypted database format already selected for the mobile platforms and avoids commercial JDBC licensing, while keeping the native boundary small enough to test and audit. Option B is a reasonable implementation alternative if a prototype proves its native lifecycle and error handling are more reliable with the selected FFI library.

Before approval, require a minimal spike on Windows, macOS, and Linux that creates, closes, reopens, and queries an encrypted database; verifies FTS5; confirms the file is not readable as ordinary SQLite; exercises incorrect keys and missing native libraries; and demonstrates that all such failures are closed failures. Review native build reproducibility, licenses/notices, architecture coverage, and distribution constraints.

## Decision gate

- No desktop SQLCipher bridge is implemented by this ADR.
- No commercial or native bridge is adopted without explicit owner approval.
- No standard SQLite JDBC driver, plaintext database, or plaintext retry path may be used as a fallback.
- Approval of an option and its validation spike are prerequisites to persistent Desktop note storage.

## References

- [SQLCipher for JDBC — Enterprise Edition feature](https://www.zetetic.net/sqlcipher/sqlcipher-for-jdbc/)
- [SQLCipher licensing and edition information](https://www.zetetic.net/sqlcipher/license/)
- [SQLCipher documentation](https://www.zetetic.net/sqlcipher/documentation/)
- [SQLCipher Community Edition source](https://github.com/sqlcipher/sqlcipher)
- [JNA project](https://github.com/java-native-access/jna)
- [JNR-FFI project](https://github.com/jnr/jnr-ffi)
- [Xerial SQLite JDBC project](https://github.com/xerial/sqlite-jdbc)
