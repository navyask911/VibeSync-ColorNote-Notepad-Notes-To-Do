plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose.compiler)
}

group = "vibesync"

kotlin {
    android {
        namespace = "com.vibesync.shared"
        compileSdk {
            version = release(37) {
                minorApiLevel = 1
            }
        }
        minSdk = 24
        androidResources {
            enable = true
        }
    }

    val iosTargets = listOf(iosArm64(), iosSimulatorArm64())
    iosTargets.forEach { target ->
        val sqlcipherFrameworkSearchPath = when (target.name) {
            "iosSimulatorArm64" -> providers.environmentVariable("SQLCIPHER_SIMULATOR_FRAMEWORK_DIR").orNull
            "iosArm64" -> providers.environmentVariable("SQLCIPHER_DEVICE_FRAMEWORK_DIR").orNull
            else -> null
        }
        target.compilations.getByName("main") {
            val sqlcipher by cinterops.creating {
                definitionFile.set(
                    project.file("src/iosMain/nativeInterop/cinterop/sqlcipher.def")
                )
                // SwiftPM resolves the binary XCFramework first; CI exports the exact
                // framework slice directory for this target before invoking cinterop.
                sqlcipherFrameworkSearchPath?.let { frameworkDir ->
                    compilerOpts("-F$frameworkDir")
                    linkerOpts("-F$frameworkDir")
                }
            }
        }
        target.binaries.framework {
            baseName = "VibeSyncShared"
            isStatic = true
        }
    }

    // SQLCipher.swift is imported into Kotlin/Native so the shared Apple database adapter
    // calls SQLCipher's C API directly; it is not a system SQLite fallback.
    swiftPMDependencies {
        swiftPackage(
            url = url("https://github.com/sqlcipher/SQLCipher.swift"),
            version = exact("4.21.0"),
            products = listOf(product("SQLCipher", platforms = setOf(iOS())))
        )
    }


    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(libs.kotlinx.coroutines.core)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            // Bundled SQLite is used only by :memory: test fixtures. It is not an
            // application persistence driver and is absent from commonMain.
            implementation(libs.androidx.sqlite.bundled)
            implementation(libs.kotlinx.coroutines.test)
        }

        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.appcompat)
            implementation(libs.androidx.biometric)
            implementation(libs.androidx.sqlite)
            implementation(libs.sqlcipher.android)
            implementation(libs.androidx.work.runtime.ktx)
            implementation(libs.androidx.documentfile)
            implementation(libs.gma.next.gen)
            implementation(libs.ump.user.messaging.platform)
        }
    }
}
