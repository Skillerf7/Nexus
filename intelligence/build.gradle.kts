plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.nexus.intelligence"
    compileSdk = 35
    defaultConfig { minSdk = 33; consumerProguardFiles("consumer-rules.pro") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    testOptions {
        // Agent-Core-Tests laufen als reine JVM-Unit-Tests; Android-Stubs liefern Default-Werte.
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":database"))
    implementation(project(":localai"))
    // Tool-Implementierungen (Device, Notes, Projects) – Agent Core greift nur über Tool-Schnittstelle zu
    implementation(project(":device"))
    implementation(project(":knowledge"))
    implementation(project(":projects"))
    implementation(project(":lifecontext"))
    implementation(project(":browser"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.timber)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    testImplementation(libs.kotlinx.coroutines.test)
}
