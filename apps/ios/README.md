# iOS application shell

Open VibeSync.xcodeproj with Xcode 27.0 or later. The target hosts the shared KMP Compose UI through VibeSyncShared.framework. Its build phase invokes Gradle's embedAndSignAppleFrameworkForXcode task.

Prerequisites:

- JDK 17.
- Gradle 9.8.1 available on PATH.
- Xcode 27.0 and an iOS 14+ SDK.
- Network access at build time to resolve the SQLCipher.swift Swift Package dependency.

The Xcode project references the supplied branding/ios/Assets.xcassets catalog and uses its AppIcon app icon set. The icon files remain in their canonical branding location; they are not duplicated into this folder.

The SQLCipher.swift 4.21.0 package is linked as the Apple platform encryption dependency. It is not yet called by a production database service. Key management, database initialization, FTS5 runtime verification, and encrypted backup behavior remain implementation gates.

Desktop icon configuration is not part of this project because the design archive did not include a desktop icon export.
