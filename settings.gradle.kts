pluginManagement {
    repositories {
        // Resolve Kotlin plugin markers through their published Gradle Plugin Portal coordinates.
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "VibeSync"
include(":shared", ":apps:android", ":apps:desktop")
