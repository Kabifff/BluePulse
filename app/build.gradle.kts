import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing: put a keystore.properties file in the project root (never commit it),
// or set the BLUEPULSE_KEYSTORE_* environment variables in CI. Without either, release builds come
// out unsigned, as F-Droid needs (it signs the builds it makes itself).
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(prop: String, env: String): String? =
    keystoreProps.getProperty(prop) ?: System.getenv(env)

android {
    namespace = "com.stpaulmesh.bluepulse"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.stpaulmesh.bluepulse"
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = "1.7.0"
    }

    val storePath = signingValue("storeFile", "BLUEPULSE_KEYSTORE_FILE")
    signingConfigs {
        if (storePath != null) {
            create("release") {
                storeFile = rootProject.file(storePath)
                storePassword = signingValue("storePassword", "BLUEPULSE_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "BLUEPULSE_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "BLUEPULSE_KEY_PASSWORD")
            }
        }
    }

    // Two builds:
    //  github: the APK on GitHub Releases, with the opt-in self-updater.
    //  store:  for F-Droid and Google Play, which deliver updates themselves. The updater code and
    //          the INTERNET / REQUEST_INSTALL_PACKAGES permissions are left out entirely.
    flavorDimensions += "distribution"
    productFlavors {
        create("github") {
            dimension = "distribution"
            buildConfigField("String", "UPDATE_REPO", "\"Kabifff/BluePulse\"")
        }
        create("store") {
            dimension = "distribution"
            buildConfigField("String", "UPDATE_REPO", "\"\"")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    // F-Droid rejects the encrypted list of dependencies that Android Studio adds to APKs.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    sourceSets {
        getByName("main").assets.srcDir(rootProject.file("shared"))
    }
    lint {
        abortOnError = false
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Store screenshots: ./gradlew :app:testStoreDebugUnitTest --tests '*StoreScreenshots*' -Pbp.shots
        // Left out of ordinary test runs, so they don't start Robolectric.
        unitTests.all {
            it.systemProperty("bp.shots", if (project.hasProperty("bp.shots")) "on" else "off")
            it.maxHeapSize = "2g"
            if (!project.hasProperty("bp.shots")) it.exclude("**/StoreScreenshots*")
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.glance:glance-appwidget:1.1.1")

    testImplementation("junit:junit:4.13.2")
    // Store screenshots (StoreScreenshots), drawn on the computer with Robolectric.
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
