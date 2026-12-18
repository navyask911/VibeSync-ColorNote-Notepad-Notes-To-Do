import org.gradle.api.tasks.Copy

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose.compiler)
}

val googleTestAdmobAppId = "ca-app-pub-3940256099942544~3347511713"
val googleTestAdmobBannerUnitId = "ca-app-pub-3940256099942544/6300978111"
val allowTestAdsForRelease = providers.gradleProperty("allowTestAds")
    .map { value ->
        value.toBooleanStrictOrNull()
            ?: error("Gradle property allowTestAds must be either true or false.")
    }
    .orElse(false)
    .get()

val admobAppId = providers.gradleProperty("vibesyncAdmobAppId")
    .orElse(providers.environmentVariable("VIBESYNC_ADMOB_APP_ID"))
    .orElse(googleTestAdmobAppId)
    .get()
val admobBannerUnitId = providers.gradleProperty("vibesyncAdmobBannerUnitId")
    .orElse(providers.environmentVariable("VIBESYNC_ADMOB_BANNER_UNIT_ID"))
    .orElse(googleTestAdmobBannerUnitId)
    .get()
val playBillingPublicKey = providers.gradleProperty("vibesyncPlayBillingPublicKey")
    .orElse(providers.environmentVariable("VIBESYNC_PLAY_BILLING_PUBLIC_KEY"))
    .orElse("")
    .get()

val copyBrandingLauncherIcons = tasks.register<Copy>("copyBrandingLauncherIcons") {
    from(rootProject.file("branding/android")) {
        include("mipmap-*/*.png")
    }
    destinationDirectory.set(layout.buildDirectory.dir("generated/branding/res"))
}

// Signing values are read only from the runner/developer environment. No defaults are
// supplied, and debug tasks do not depend on the release-signing validation task.
val releaseKeystorePath = providers.environmentVariable("VIBESYNC_KEYSTORE_PATH").orNull
val releaseKeystorePassword = providers.environmentVariable("VIBESYNC_KEYSTORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("VIBESYNC_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("VIBESYNC_KEY_PASSWORD").orNull
val hasReleaseSigningEnvironment = listOf(
    releaseKeystorePath,
    releaseKeystorePassword,
    releaseKeyAlias,
    releaseKeyPassword
).all { !it.isNullOrBlank() }

val verifyReleaseSigning = tasks.register("verifyReleaseSigning") {
    group = "verification"
    description = "Checks that the Android release signing environment is complete."

    doLast {
        val missing = buildList {
            if (releaseKeystorePath.isNullOrBlank()) add("VIBESYNC_KEYSTORE_PATH")
            if (releaseKeystorePassword.isNullOrBlank()) add("VIBESYNC_KEYSTORE_PASSWORD")
            if (releaseKeyAlias.isNullOrBlank()) add("VIBESYNC_KEY_ALIAS")
            if (releaseKeyPassword.isNullOrBlank()) add("VIBESYNC_KEY_PASSWORD")
        }
        check(missing.isEmpty()) {
            "Cannot build the Android release variant. Set the following environment variables: ${missing.joinToString(", ")}."
        }

        val keystore = file(requireNotNull(releaseKeystorePath))
        check(keystore.isFile && keystore.canRead()) {
            "Cannot build the Android release variant: VIBESYNC_KEYSTORE_PATH must point to a readable keystore file."
        }
    }
}

// Review every resolved Android runtime variant for independent analytics, telemetry and crash SDKs.
// Google's GMA SDK remains the one documented Free-tier advertising SDK and is intentionally allowed.
val verifyAndroidPrivacyDependencies = tasks.register("verifyAndroidPrivacyDependencies") {
    group = "verification"
    description = "Audits resolved Android runtime dependencies for unapproved analytics and crash SDKs."
    doLast {
        val runtimeConfigurations = configurations.filter {
            it.isCanBeResolved &&
                it.name.endsWith("RuntimeClasspath") &&
                (it.name.startsWith("debug") || it.name.startsWith("release"))
        }
        check(runtimeConfigurations.isNotEmpty()) {
            "No Android debug/release runtime classpaths were found for the privacy dependency audit."
        }

        val resolved = runtimeConfigurations.flatMap { configuration ->
            configuration.incoming.resolutionResult.allComponents.mapNotNull { component ->
                val module = component.id as? org.gradle.api.artifacts.component.ModuleComponentIdentifier
                module?.let { "${it.group}:${it.module}:${it.version}" }
            }
        }.distinct().sorted()

        val prohibitedArtifacts = listOf(
            "firebase-analytics",
            "firebase-crashlytics",
            "firebase-perf",
            "firebase-performance",
            "crashlytics",
            "sentry",
            "bugsnag",
            "amplitude",
            "mixpanel",
            "segment",
            "datadog",
            "newrelic",
            "adjust",
            "af-android-sdk",
            "appsflyer",
            "kochava",
            "flurry",
            "countly",
            "posthog",
            "com.google.android.gms:play-services-measurement"
        )
        val prohibited = resolved.filter { coordinate ->
            val normalizedCoordinate = coordinate.lowercase()
            prohibitedArtifacts.any { artifact -> normalizedCoordinate.contains(artifact) }
        }

        logger.lifecycle("Android privacy dependency audit resolved ${resolved.size} runtime modules across ${runtimeConfigurations.size} classpaths.")
        logger.lifecycle("Reviewed Android runtime modules:\\n" + resolved.joinToString("\\n"))
        check(prohibited.isEmpty()) {
            "Unapproved analytics, telemetry or crash-reporting dependency detected: ${prohibited.joinToString()}"
        }
    }
}

tasks.configureEach {
    if (name in setOf(
            "assembleDebug",
            "assembleDebugAndroidTest",
            "connectedDebugAndroidTest",
            "assembleRelease",
            "bundleRelease"
        )
    ) {
        dependsOn(verifyAndroidPrivacyDependencies)
    }
}

android {
    namespace = "com.vibesync.android"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.vibesyncNotepad.android"
        minSdk = 24
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
        // Debug variants always use Google's official test AdMob identifiers.
        manifestPlaceholders["admobAppId"] = googleTestAdmobAppId
        manifestPlaceholders["admobBannerUnitId"] = googleTestAdmobBannerUnitId
        manifestPlaceholders["playBillingPublicKey"] = playBillingPublicKey
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigningEnvironment) {
                storeFile = file(requireNotNull(releaseKeystorePath))
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
            manifestPlaceholders["admobAppId"] = admobAppId
            manifestPlaceholders["admobBannerUnitId"] = admobBannerUnitId
        }
    }
}

// Production release packaging remains strict by default. The explicitly opted-in
// test mode accepts only Google's exact test IDs and an empty Play Billing key.
val verifyProductionMonetization = tasks.register("verifyProductionMonetization") {
    group = "verification"
    description = "Checks production monetization configuration or the explicitly opted-in test-only release mode."
    doLast {
        if (allowTestAdsForRelease) {
            check(admobAppId == googleTestAdmobAppId) {
                "Test release requires Google's exact official test AdMob application ID."
            }
            check(admobBannerUnitId == googleTestAdmobBannerUnitId) {
                "Test release requires Google's exact official test AdMob banner unit ID."
            }
            check(playBillingPublicKey.isBlank()) {
                "Test release must leave the Play Billing public key blank; real purchase verification is unavailable."
            }
            logger.lifecycle("Explicit test-only monetization configuration accepted; Play Billing purchase verification is unavailable.")
        } else {
            check(admobAppId.isNotBlank() && !admobAppId.startsWith("ca-app-pub-3940256099942544")) {
                "Set VIBESYNC_ADMOB_APP_ID or -PvibesyncAdmobAppId to the production AdMob app ID."
            }
            check(admobBannerUnitId.isNotBlank() && !admobBannerUnitId.startsWith("ca-app-pub-3940256099942544")) {
                "Set VIBESYNC_ADMOB_BANNER_UNIT_ID or -PvibesyncAdmobBannerUnitId to the production banner unit ID."
            }
            check(playBillingPublicKey.isNotBlank()) {
                "Set VIBESYNC_PLAY_BILLING_PUBLIC_KEY or -PvibesyncPlayBillingPublicKey to the Play Console license public key."
            }
        }
    }
}

// These release package/validation tasks fail with an actionable message before AGP
// attempts to sign. No debug or Android instrumentation task depends on this check.
tasks.configureEach {
    if (name in setOf(
            "validateSigningRelease",
            "packageRelease",
            "assembleRelease",
            "bundleRelease"
        )
    ) {
        dependsOn(verifyReleaseSigning)
    }
}

tasks.configureEach {
    if (name in setOf("packageRelease", "assembleRelease", "bundleRelease")) {
        dependsOn(verifyProductionMonetization)
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.res?.addGeneratedSourceDirectory(
            copyBrandingLauncherIcons,
            Copy::getDestinationDirectory
        )
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.sqlite)
    implementation(libs.sqlcipher.android)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.work.runtime.ktx)
    androidTestImplementation(libs.sqlcipher.android)
    // Shared typography exports Material 3 Typography, and width tests use Foundation Box.
    // Keep these UI dependencies scoped to instrumentation tests rather than production.
    androidTestImplementation(compose.foundation)
    androidTestImplementation(compose.material3)
    // Expose the AndroidX Typography API to instrumentation sources that inspect shared type slots.
    androidTestImplementation("androidx.compose.material3:material3:1.4.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4-android:1.13.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.13.0")
}
