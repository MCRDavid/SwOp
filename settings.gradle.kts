pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "SwOp"
include(":app")
include(":hidden-api")

// Raise vulnerable build tooling libraries to patched versions.
apply(from = "gradle/security-floors.settings.gradle.kts")
