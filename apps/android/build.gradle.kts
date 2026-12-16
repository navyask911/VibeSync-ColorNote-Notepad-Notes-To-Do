import org.gradle.api.tasks.Copy

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose.compiler)
}

val generatedBrandingResources = layout.buildDirectory.dir("generated/branding/res")
val copyBrandingLauncherIcons = tasks.register<Copy>("copyBrandingLauncherIcons") {
    from(rootProject.file("branding/android")) {
        include("mipmap-*/*.png")
    }
    into(generatedBrandingResources)
}

android {
    namespace = "com.vibesync.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.vibesync.android"
        minSdk = 23
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    sourceSets.getByName("main").res.srcDir(generatedBrandingResources)
}

tasks.named("preBuild").configure {
    dependsOn(copyBrandingLauncherIcons)
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.sqlite)
    implementation(libs.sqlcipher.android)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
