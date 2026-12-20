plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val clueOrigin = providers.gradleProperty("SWARPLAY_CLUE_ORIGIN")
    .orElse(providers.environmentVariable("SWARPLAY_CLUE_ORIGIN")).orElse("").get().trimEnd('/')
require(clueOrigin.isEmpty() || Regex("https://[A-Za-z0-9-]+([.][A-Za-z0-9-]+)+").matches(clueOrigin)) {
    "Set SWARPLAY_CLUE_ORIGIN to a public HTTPS origin only."
}
val offlineRelease = providers.gradleProperty("SWARPLAY_OFFLINE_RELEASE").orNull == "true"
val checkClueOrigin by tasks.registering {
    doLast {
        check((offlineRelease && clueOrigin.isEmpty()) ||
            (!offlineRelease && clueOrigin.isNotEmpty() &&
                !clueOrigin.endsWith(".invalid",ignoreCase = true) &&
                !clueOrigin.endsWith(".localhost",ignoreCase = true))) {
            "Provide the public SWARPLAY_CLUE_ORIGIN or enable SWARPLAY_OFFLINE_RELEASE explicitly without an origin."
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(checkClueOrigin) }
android {
    namespace = "com.swarplay"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.swarplay"
        buildConfigField("String", "CLUE_ORIGIN", "\"${clueOrigin}\"")
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    androidResources {
        // Keep MediaPipe .task models uncompressed so AssetFileDescriptor / mmap loads cleanly.
        noCompress += "task"
    }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("com.google.mlkit:face-detection:16.1.7")
    implementation("com.google.mediapipe:tasks-vision:0.10.20")
    testImplementation("junit:junit:4.13.2")
}
