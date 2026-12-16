# iOS application shell

Open \`VibeSync.xcodeproj\` with Xcode 27.0 or later. The target hosts the shared KMP Compose UI through \`VibeSyncShared.framework\`. Its build phase invokes Gradle's \`embedAndSignAppleFrameworkForXcode\` task.

Prerequisites:

- JDK 17.
- Gradle 9.8.1 available on PATH.
- Xcode 27.0 and an iOS 14+ SDK.
- Network access at build time to resolve the pinned SQLCipher.swift Swift Package dependency.

The Xcode project references the supplied \`branding/ios/Assets.xcassets\` catalog and uses its AppIcon app icon set.

SQLCipher.swift 4.21.0 is declared in the shared KMP module using Kotlin 2.5 SwiftPM import. The iOS database adapter imports the SQLCipher C module (not the system SQLite library), generates a 256-bit database key with the system random API, and stores that key in a device-only Apple Keychain item. The encrypted database, FTS5 index, and revision blobs remain in the app's Library directory.

To link the generated SwiftPM package into the Xcode project after dependency changes, run:

~~~sh
XCODEPROJ_PATH=apps/ios/VibeSync.xcodeproj gradle :shared:integrateLinkagePackage
~~~

The iOS simulator test opens and reopens a SQLCipher database, exercises FTS5, checks the encrypted file header, and records cold-open query latency. A project build alone is not a substitute for the runtime test.

Desktop icon configuration is not part of this project because the design archive did not include a desktop icon export.
