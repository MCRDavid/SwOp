// Compile-time stubs for hidden Android framework classes.
// The app depends on this module with compileOnly, so nothing here ships in the APK.
// At runtime the real classes from the device's framework are used.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "uk.daviduk.swop.hiddenapi"
    compileSdk = 36

    defaultConfig {
        minSdk = 30
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
