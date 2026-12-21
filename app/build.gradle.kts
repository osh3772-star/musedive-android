plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// MuseDive KR: CI passes GITHUB_RUN_NUMBER so every build installs over the previous one.
val run = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.toIntOrNull() ?: 0

android {
    // The code keeps upstream's namespace so upstream changes merge cleanly; only the installed app id differs.
    namespace = "gg.neighbor.musedive"
    compileSdk = 36

    defaultConfig {
        applicationId = "star.osh3772.musedive"
        // 26: notification channels, startForegroundService and continued gestures (DESIGN.md "SDK levels").
        minSdk = 26
        targetSdk = 36
        versionCode = 1000 + run
        versionName = "0.1.1-kr.$run"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // A fixed key from GitHub Secrets, so updates install over old versions and keep the pairing.
    val store = providers.environmentVariable("MUSEDIVE_STORE").orNull
    if (store != null) {
        signingConfigs.create("fixed") {
            storeFile = file(store)
            storeType = "pkcs12"
            storePassword = providers.environmentVariable("MUSEDIVE_PASSWORD").get()
            keyAlias = providers.environmentVariable("MUSEDIVE_ALIAS").orNull ?: "musephone"
            keyPassword = storePassword
        }
    }

    buildTypes {
        release {
            signingConfig = if (store != null) signingConfigs.getByName("fixed") else signingConfigs.getByName("debug")
            isMinifyEnabled = true
            vcsInfo.include = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        // Robolectric screenshot tests need the merged resources.
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":avatar"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)

    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
}

tasks.withType<Test>().configureEach {
    dependsOn(":avatar:buildHostPixel")
    inputs.files(rootProject.fileTree("avatar/build/host"))
    systemProperty("musedive.avatar.hostLibrary",
        rootProject.file("avatar/build/host/" + System.mapLibraryName("musepixel")).absolutePath)
}
