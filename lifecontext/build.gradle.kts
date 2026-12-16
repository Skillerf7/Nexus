plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.nexus.lifecontext"
    compileSdk = 35
    defaultConfig { minSdk = 33; consumerProguardFiles("consumer-rules.pro") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":database"))
    implementation(project(":settings"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.timber)
    // Lokale Objekterkennung (Offline, Modell im APK gebündelt)
    implementation(libs.mlkit.image.labeling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Auf der JVM sind die org.json-Klassen von Android nur Stubs -> echte Implementierung für Tests
    testImplementation(libs.org.json)
}
