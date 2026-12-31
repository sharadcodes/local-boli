import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing: keystore.properties (see CONTRIBUTING.md) or the same names as environment variables.
val signing = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use(::load)
}
fun signing(name: String): String? = signing.getProperty(name) ?: System.getenv(name)?.takeIf { it.isNotBlank() }

// The tag of a release sets its version: v1.2.3 becomes 1.2.3 with code 10203, so that phones see it as newer.
val version = System.getenv("RELEASE_VERSION")?.takeIf { it.isNotBlank() } ?: "0.1.0"
val versionNumbers = version.split(".").map(String::toInt).also { n -> check(n.size == 3 && n.drop(1).all { it in 0..99 }) { "Not a version like 1.2.3: $version" } }

android {
    namespace = "in.sharadraj.localboli"
    compileSdk = 36

    defaultConfig {
        applicationId = "in.sharadraj.localboli"
        minSdk = 28
        targetSdk = 36
        versionCode = versionNumbers.let { (major, minor, patch) -> major * 10000 + minor * 100 + patch }
        versionName = version
        // The Play Store updates its own apps and forbids others to: build for it with -Pplay.
        buildConfigField("boolean", "UPDATE_CHECK", (!project.hasProperty("play")).toString())
        // Lets emulators without a microphone be tested: see "Testing" in CONTRIBUTING.md.
        buildConfigField("boolean", "TEST_CLIP", project.hasProperty("testClip").toString())
    }

    signingConfigs {
        signing("KEYSTORE_FILE")?.let { path ->
            create("release") {
                storeFile = rootProject.file(path)
                storePassword = signing("KEYSTORE_PASSWORD")
                keyAlias = signing("KEY_ALIAS") ?: "localboli"
                keyPassword = signing("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    // One APK for phones, and one that also runs on emulators and Chromebooks.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }

    // Lists the translations in Android's own settings for the app.
    androidResources { generateLocaleConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Compressed libraries: a much smaller download.
    packaging { jniLibs { useLegacyPackaging = true } }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)
    testImplementation(libs.junit)
}

// A build without the speech engine would install and then fail on the first tap.
val checkInputs = tasks.register("checkPreparedFiles") {
    val libs = file("src/main/jniLibs")
    doLast {
        if (libs.listFiles().isNullOrEmpty()) throw GradleException("Speech engines are missing. Run scripts/build-native.sh")
    }
}
tasks.matching { it.name.startsWith("package") && (it.name.endsWith("Release") || it.name.endsWith("Debug")) }.configureEach { dependsOn(checkInputs) }
