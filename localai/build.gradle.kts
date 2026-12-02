plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

// Native llama.cpp-Runtime (NDK/CMake). Abschaltbar mit -PnexusNative=false (z. B. für schnelle Unit-Test-Läufe);
// dann meldet die App ehrlich "kein KI-Backend".
val nativeEnabled = (project.findProperty("nexusNative") as String?) != "false"
val llamaTag = (project.findProperty("nexusLlamaTag") as String?) ?: "v1.0.0"

android {
    namespace = "com.nexus.localai"
    compileSdk = 35
    ndkVersion = "27.0.12077973"
    defaultConfig {
        minSdk = 33
        consumerProguardFiles("consumer-rules.pro")
        if (nativeEnabled) {
            ndk { abiFilters += listOf("arm64-v8a") } // Zielgerät Galaxy S22+ (arm64)
            externalNativeBuild {
                cmake {
                    arguments += listOf(
                        "-DANDROID_STL=c++_shared",
                        "-DCMAKE_BUILD_TYPE=Release", // auch im Debug-APK: ein Debug-Build der Runtime wäre unbenutzbar langsam
                        "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                        "-DLLAMA_CPP_TAG=$llamaTag"
                    )
                }
            }
        }
    }
    if (nativeEnabled) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.timber)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    testImplementation(libs.kotlinx.coroutines.test)
}
