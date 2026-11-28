plugins {
    alias(libs.plugins.android.application)
}

// CI sets SWOP_BUILD_SHA (the commit the test release points at, which for a pull
// request is its head, not the merge commit actually checked out) and
// SWOP_BUILD_SOURCE ("main", "pr-52" or "branch"). Local builds fall back to git.
val buildSha: String = (providers.environmentVariable("SWOP_BUILD_SHA").orNull?.takeIf { it.isNotBlank() }
    ?: try {
        providers.exec {
            commandLine("git", "rev-parse", "HEAD")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim()
    } catch (e: Exception) {
        ""
    }).lowercase().filter { it in '0'..'9' || it in 'a'..'f' }
val buildSource: String = (providers.environmentVariable("SWOP_BUILD_SOURCE").orNull ?: "local")
    .filter { it.isLetterOrDigit() || it == '-' }.ifEmpty { "local" }

android {
    namespace = "uk.daviduk.swop"
    compileSdk = 37

    defaultConfig {
        applicationId = "uk.daviduk.swop"
        minSdk = 30
        targetSdk = 36
        versionCode = 2
        versionName = "1.0.0"

        // In-app updater (docs/UPDATES.md). On by default; build with
        // -Pswop.updater=false for a store build that must not update itself.
        // Even when built in, it stays switched off until the user turns it on.
        buildConfigField("boolean", "UPDATER", providers.gradleProperty("swop.updater").orElse("true").get())
        // Which commit and channel a build came from, so the updater can tell whether
        // a test build is newer. Release builds leave both empty so they stay
        // reproducible (F-Droid rebuilds them and compares byte for byte).
        buildConfigField("String", "BUILD_SHA", "\"\"")
        buildConfigField("String", "BUILD_SOURCE", "\"release\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            buildConfigField("String", "BUILD_SHA", "\"$buildSha\"")
            buildConfigField("String", "BUILD_SOURCE", "\"$buildSource\"")
            // Play Protect blocks the app as harmful when a debuggable build also has a
            // Quick Settings tile or widget and READ_PHONE_STATE (bisected on the phone,
            // see docs/PLAY_PROTECT.md). Test APKs are installed on real phones, so keep
            // them non-debuggable like a release. Re-enable locally to attach a debugger.
            isDebuggable = false
            // Shrink test builds exactly like a release, so what is tested on the
            // phone is what ships. Without this the APK is about 12 MB, nearly all
            // of it unused AndroidX and Material code; with it, about a fifth.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }

    // F-Droid: do not embed the Google-signed dependency metadata blob.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    compileOnly(project(":hidden-api"))
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.hiddenapibypass)
    // Material 3 components for the main screen (Apache-2.0, Google Maven).
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    testImplementation(libs.junit)
}
