plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "uk.daviduk.swop"
    compileSdk = 37

    defaultConfig {
        applicationId = "uk.daviduk.swop"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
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
