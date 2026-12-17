import org.gradle.api.tasks.Copy

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose.compiler)
}

val copyBrandingLauncherIcons = tasks.register<Copy>("copyBrandingLauncherIcons") {
    from(rootProject.file("branding/android")) {
        include("mipmap-*/*.png")
    }
    destinationDirectory.set(layout.buildDirectory.dir("generated/branding/res"))
}

android {
    namespace = "com.vibesync.android"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.vibesync.android"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
    androidTestImplementation(libs.sqlcipher.android)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4-android:1.13.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.13.0")
}
