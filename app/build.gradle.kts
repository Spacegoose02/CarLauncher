import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.spacegoose.carlauncher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.spacegoose.carlauncher"
        // Android 8.0+: covers older head units (many run Android 10/11) and current tablets
        minSdk = 26
        targetSdk = 35
        // The release workflow passes these (-PversionName=0.2.0 -PversionCode=<run number>); local builds use the defaults.
        versionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: "0.1.0"
    }

    // A fixed signing key for releases, so each one installs over the last and the in-app updater accepts it.
    // CI writes the key from the repository's secrets (see .github/workflows/release.yml); without them the
    // release APK is signed with the debug key, as before.
    val releaseKeystore = System.getenv("RELEASE_KEYSTORE_FILE")?.let(::file)?.takeIf { it.exists() }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")?.takeIf { it.isNotEmpty() } ?: System.getenv("RELEASE_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // Shrunk and optimised: a smaller APK that starts faster when the car comes on.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // The release key when CI has it, otherwise the debug key, so the APK still installs by sideloading.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        // Robolectric (the screenshot tests) needs the merged resources: fonts, themes, strings.
        unitTests.isIncludeAndroidResources = true
    }
}

// The screenshot tests (app/src/test/.../screenshots) draw the real cards with made-up data and save PNGs for the
// docs. They only run when asked: ./gradlew testDebugUnitTest -Pscreenshots
tasks.withType<Test>().configureEach {
    if (project.hasProperty("screenshots")) {
        filter { includeTestsMatching("com.spacegoose.carlauncher.screenshots.*") }
        systemProperty("roborazzi.test.record", "true")
        systemProperty("screenshots.dir", rootProject.file("docs/screenshots").absolutePath)
        testLogging {
            events("passed", "failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    } else {
        exclude("**/screenshots/**")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    // MediaBrowserCompat / MediaControllerCompat: talks to Wavelength's MediaBrowserService
    implementation("androidx.media:media:1.7.0")
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("androidx.webkit:webkit:1.12.1")
    // Layouts (and later themes) as portable JSON, so they can come from a file or a config server
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    // OpenStreetMap map in the map box, drawn by the launcher itself
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    // Offline maps for no-signal areas: Mapsforge .map files drawn on the device
    implementation("org.osmdroid:osmdroid-mapsforge:6.1.20")
    // Lets the launcher ask for a freeform window (ActivityOptions.setLaunchWindowingMode is a hidden API)
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")

    // Installs the startup profiles that Compose and AndroidX ship, so a sideloaded APK starts fast from the
    // first launch instead of after the system has watched it run for a few days.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    // USB OBD-II cables: drivers for the FTDI, CH340, CP210x, PL2303 and CDC serial chips they use.
    implementation("com.github.mik3y:usb-serial-for-android:3.9.0")
    // The My car card's photo: Google's on-device subject segmentation cuts the car out of its background
    // (through Play services; without them the launcher falls back to a simple cut-out of its own).
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    implementation("com.google.android.gms:play-services-base:18.5.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    // Trouble codes explained in plain words by Claude, with the person's own API key.
    implementation("com.anthropic:anthropic-java:3.24.0")
    // QR codes for the update screen (scan to read the release notes on a phone). Apache 2.0.
    implementation("com.google.zxing:core:3.5.3")

    testImplementation("junit:junit:4.13.2")

    // Screenshots for the docs (Roborazzi 1.60: later ones need Kotlin 2.3): Robolectric draws the Compose UI on the JVM and Roborazzi saves it as a PNG.
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.60.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.60.0")
}
