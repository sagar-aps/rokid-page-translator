import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// The key that signs published versions lives outside the repo. Without it (a clone, CI) the release
// build is signed with the local debug key and cannot update a published install.
val signing = File(System.getProperty("user.home"), ".config/rokid-page-translator/signing.properties")
    .takeIf(File::exists)?.let { file -> Properties().apply { file.inputStream().use(::load) } }

android {
    namespace = "com.sagar.pagetranslator"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.sagar.pagetranslator"
        minSdk = 29
        targetSdk = 32 // the glasses run Android 12 (API 32)
        versionCode = 10
        versionName = "0.6.1"
        buildConfigField("boolean", "SPEED_TEST", "false")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The glasses are arm64. For the x86_64 emulator: -Pabi=x86_64
        ndk { abiFilters += (project.findProperty("abi") as String? ?: "arm64-v8a") }
    }
    buildFeatures { buildConfig = true }
    signingConfigs {
        if (signing != null) create("published") {
            storeFile = file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("storePassword")
        }
    }
    buildTypes {
        release { // what goes on the glasses: a third of the debug build's code
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("published") ?: signingConfigs["debug"]
        }
        create("bench") { // the release plus a menu row that times PaddleOCR on the glasses (issue #3)
            initWith(getByName("release"))
            matchingFallbacks += "release"
            buildConfigField("boolean", "SPEED_TEST", "true")
            proguardFile("bench-rules.pro")
        }
    }
    // Compressed native libraries: a much smaller file to send through Hi Rokid.
    packaging { jniLibs.useLegacyPackaging = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { disable += setOf("ExpiredTargetSdkVersion", "OldTargetApi", "GradleDependency", "AndroidGradlePluginVersion", "ChromeOsAbiSupport", "DataExtractionRules") }
}

kotlin { compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 } }

dependencies {
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    val camerax = "1.4.2"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    // Bundled models: they work without Google Play services.
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    implementation("com.google.mlkit:text-recognition-japanese:16.0.1")
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")
    implementation("com.google.mlkit:text-recognition-devanagari:16.0.1")
    implementation("com.google.mlkit:language-id:17.0.6")
    // Language packs (~30 MB each) download once, then work offline.
    implementation("com.google.mlkit:translate:17.0.3")

    // Firefox's offline translation for Android, arm64 only: github.com/yinvoke/foxlet-translate v0.5.0 (MIT, models MPL-2.0).
    // The release file, sha256 checked: not on Maven Central yet.
    implementation(files("libs/foxlet-v0.5.0.aar"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    "benchImplementation"("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.exifinterface:exifinterface:1.3.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
