import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

android {
    // viewBinding is enabled by default, no need to specify
}

// Device-specific local config (do NOT commit secrets).
// These BuildConfig fields are OPTIONAL fallbacks: users can now enter Rokid
// credentials at runtime via the in-app UI (recommended for end users).
// Developers who prefer build-time config can still set these in local.properties:
//   rokid.clientSecret=...
//   rokid.snRawName=sn_your_file_name_without_extension
val _localProps = Properties()
val _localPropsFile = rootProject.file("local.properties")
if (_localPropsFile.exists()) {
    _localPropsFile.inputStream().use { _localProps.load(it) }
}
val _sdkLocalProps = Properties()
val _sdkLocalPropsFile = File(rootDir, "../../local.properties")
if (_sdkLocalPropsFile.exists()) {
    _sdkLocalPropsFile.inputStream().use { _sdkLocalProps.load(it) }
}
fun _propOrEnv(key: String, envKey: String): String =
    (
        _localProps.getProperty(key)
            ?: _sdkLocalProps.getProperty(key)
            ?: System.getenv(envKey)
            ?: ""
    ).trim()
fun _escapeForBuildConfig(s: String): String =
    s.replace("\\", "\\\\").replace("\"", "\\\"")

val rokidClientSecret = _propOrEnv("rokid.clientSecret", "ROKID_CLIENT_SECRET")
val rokidSnRawName = _propOrEnv("rokid.snRawName", "ROKID_SN_RAW_NAME")
val metaGithubToken = (
    providers.gradleProperty("github_token").orNull
        ?: providers.environmentVariable("GITHUB_TOKEN").orNull
        ?: ""
).trim()
val hasMetaDatAccess = metaGithubToken.isNotEmpty()
val appMinSdk = if (hasMetaDatAccess) 29 else 28

android {
    namespace = "com.example.xgglassapp"
    compileSdk = 36

    defaultConfig {
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        
        buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
buildConfigField("boolean", "XG_SIMULATOR", "true")
buildConfigField("String", "XG_SIM_VIDEO_PATH", "\"\"")
        buildConfigField("boolean", "XG_SIMULATOR", "true")
        applicationId = "com.example.xgglassapp"
        minSdk = appMinSdk
        targetSdk = 34
        versionCode = 1
        versionName = "0.0.1"

        buildConfigField("String", "ROKID_CLIENT_SECRET", "\"${_escapeForBuildConfig(rokidClientSecret)}\"")
        buildConfigField("String", "ROKID_SN_RAW_NAME", "\"${_escapeForBuildConfig(rokidSnRawName)}\"")
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
    }

    // Keep APK size reasonable when Flutter is present (Frame integration).
    // Generate per-ABI APKs instead of one universal APK.
    splits {
        abi {
            isEnable = true
            reset()
            // Most real devices are arm64; keep armeabi-v7a for older 32-bit phones.
            // If you need to run on the Android emulator, add "x86_64" here.
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    buildTypes {
        debug { }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}


dependencies {
    implementation(libs.kotlinx.coroutines.android)

    // xg.glass SDK (explicit artifacts for production-sized generated apps)
    implementation("io.github.hkust-spark:xgglass-core:0.3.0")
    implementation("io.github.hkust-spark:xgglass-core-android:0.3.0")
    implementation("io.github.hkust-spark:xgglass-app-contract:0.3.0")
    implementation("io.github.hkust-spark:xgglass-device-rokid:0.3.0")
    implementation("io.github.hkust-spark:xgglass-device-simulator:0.3.0")

    // Shared developer logic module (implements UniversalAppEntry)
    implementation(project(":xgglass_app_logic"))

    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("com.google.android.material:material:1.12.0")

    // WorkManager for periodic background connectivity checks
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    
    // JSON parsing for API health worker
    implementation("com.google.code.gson:gson:2.10.1")
}
