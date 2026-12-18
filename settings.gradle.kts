pluginManagement {
    repositories {
        // Prefer Google's Maven Central mirror before repository fallbacks to avoid Central throttling.
        maven {
            name = "mavenCentralMirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        // Resolve Kotlin plugin markers through their published Gradle Plugin Portal coordinates.
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // Prefer Google's Maven Central mirror; missing artifacts fall through to the repositories below.
        maven {
            name = "mavenCentralMirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "VibeSync"
include(":shared", ":apps:android")
