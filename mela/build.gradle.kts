import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Mela: phone-to-phone sync for small groups, with no server. A Kotlin Multiplatform library
// extracted from Hisab: an append-only event log with hybrid logical clocks, a gossip sync
// protocol, LAN (TCP + mDNS) and Google Nearby transports, encrypted files for syncing from
// afar, short invite links, and device approval. Apps bring their own event types.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    iosArm64()
    iosSimulatorArm64()

    compilerOptions {
        optIn.add("kotlin.uuid.ExperimentalUuidApi")
        optIn.add("kotlin.io.encoding.ExperimentalEncodingApi")
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.serialization.json)
            api(libs.ktor.network)
            api(libs.okio)
        }
        androidMain.dependencies {
            implementation(libs.play.services.nearby)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

android {
    namespace = "com.yogeshpaliyal.mela"
    compileSdk = 36
    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
