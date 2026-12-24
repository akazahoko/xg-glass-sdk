val metaGithubToken = (
    providers.gradleProperty("github_token").orNull
        ?: providers.environmentVariable("GITHUB_TOKEN").orNull
        ?: ""
).trim()
val hasMetaDatAccess = metaGithubToken.isNotEmpty()

pluginManagement {
    // Provide xg.glass build logic (RayNeo host generator + wiring plugin)
    // Replaced by xg-glass init: ../xg-glass-sdk/build-logic
    includeBuild("../../build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
}

dependencyResolutionManagement {
    // Prefer settings repositories so Flutter/Rokid/Android deps resolve consistently.
    // (Flutter's plugin may add project-level repos; Gradle will warn but settings repos win.)
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        google()
        mavenCentral()
        val frameFlutterAarRepo = file("../../third_party/frame/frame_module/build/host/outputs/repo")
        if (frameFlutterAarRepo.exists()) {
            maven { url = uri(frameFlutterAarRepo) }
        }
        maven { url = uri("https://storage.googleapis.com/download.flutter.io") }
        // Keep Rokid repo scoped; it does not necessarily proxy all AndroidX artifacts.
        exclusiveContent {
            forRepository {
                maven { url = uri("https://maven.rokid.com/repository/maven-public/") }
            }
            filter {
                includeGroupByRegex("com\\.rokid(\\..+)?")
            }
        }
        if (hasMetaDatAccess) {
            exclusiveContent {
                forRepository {
                    maven {
                        url = uri("https://maven.pkg.github.com/facebook/meta-wearables-dat-android")
                        credentials {
                            username = ""
                            password = metaGithubToken
                        }
                    }
                }
                filter {
                    includeGroupByRegex("com\\.meta\\.wearable(\\..+)?")
                }
            }
        }
    }
}

rootProject.name = "blind-helper"
include(":app")
include(":xgglass_app_logic")

// Use the xg.glass SDK as a composite build (no publishing step required).
// Replaced by xg-glass init: ../xg-glass-sdk
includeBuild("../..") {
    dependencySubstitution {
        substitute(module("io.github.hkust-spark:xgglass-app-contract")).using(project(":app-contract"))
        substitute(module("io.github.hkust-spark:xgglass-core")).using(project(":core"))
        substitute(module("io.github.hkust-spark:xgglass-core-android")).using(project(":core-android"))
        substitute(module("io.github.hkust-spark:xgglass-device-rokid")).using(project(":device-rokid"))
        substitute(module("io.github.hkust-spark:xgglass-device-simulator")).using(project(":device-simulator"))
    }
}
