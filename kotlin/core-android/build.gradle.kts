plugins {
    id("com.xgglass.android.library")
    id("com.xgglass.maven-publish")
}

android {
    namespace = "com.xgglass.core.android"
}

dependencies {
    api(project(":core"))

    implementation(libs.tink.android)
    implementation(libs.kotlinx.coroutines.android)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    implementation("com.google.mlkit:object-detection:17.0.2")
    implementation("org.tensorflow:tensorflow-lite:2.16.1")
    implementation("com.google.mediapipe:tasks-vision:0.10.26")

    testImplementation("org.jetbrains.kotlin:kotlin-test")
    testImplementation(libs.junit4)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
