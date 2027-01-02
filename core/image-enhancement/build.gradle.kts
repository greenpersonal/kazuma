plugins {
    alias(mihonx.plugins.android.library)
    alias(mihonx.plugins.spotless)
}

android {
    namespace = "mihon.core.enhancement"

    // With newer NDKs the C++ library defines what hash_shim.cpp does
    ndkVersion = "28.2.13676358"

    defaultConfig {
        ndk {
            // 32-bit devices lack the memory and speed for this
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                arguments += "-DNCNN_CACHE_DIR=${layout.buildDirectory.dir("ncnn").get().asFile}"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}

dependencies {
    implementation(libs.bundles.kotlinx.coroutines)

    testImplementation(libs.bundles.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}
