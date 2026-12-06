import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Release signing comes from env vars (set by CI from GitHub secrets, or exported locally).
// Without HISAB_KEYSTORE_PATH the release build is left unsigned instead of failing.
val releaseKeystore: String? = System.getenv("HISAB_KEYSTORE_PATH")

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    // iOS: a static framework that iosApp/ embeds. `export` makes the shared module's
    // interfaces (PeerDiscovery, CryptoProvider…) visible to Swift so iOS can implement them.
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
            export(project(":shared"))
            export(project(":mela"))
        }
    }

    compilerOptions {
        optIn.add("kotlin.time.ExperimentalTime")
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":shared"))
            api(project(":mela"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(libs.compose.material.icons.core)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.qrose)
            implementation(libs.kotlinx.datetime)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.core.ktx)
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.play.services.nearby)
            implementation(libs.play.services.code.scanner)
            implementation(compose.preview)
        }
    }
}

android {
    namespace = "com.yogeshpaliyal.hisab"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.yogeshpaliyal.hisab"
        minSdk = 26
        targetSdk = 36
        // Bumped by the "Release" GitHub workflow; don't edit by hand unless you mean it.
        versionCode = 4
        versionName = "0.2.1"
        // The commit this was built from (set by GitHub Actions); debug builds use it to
        // know whether a newer "Latest master" build exists. Empty for local builds.
        buildConfigField("String", "GIT_SHA", "\"${System.getenv("GITHUB_SHA").orEmpty()}\"")
    }

    signingConfigs {
        // Committed on purpose so every machine and CI build signs debug APKs with the same
        // key, which lets new builds install over old ones. Never use it for Play releases.
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("HISAB_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("HISAB_KEY_ALIAS")
                keyPassword = System.getenv("HISAB_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // Debug installs next to the release app: its own package and name.
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // play-services-nearby before 19.5 requires it.
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
}
