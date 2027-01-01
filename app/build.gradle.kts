plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val appVersionName: String = (project.findProperty("omniread.version") as String?) ?: "0.1.0-bootstrap"
val appVersionCode: Int = ((project.findProperty("omniread.versionCode") as String?) ?: "1000").toInt()

// Deterministic signing: env vars are injected by CI (release.yml) from GitHub Secrets.
// Local builds without secrets stay unsigned; debug builds use the Android debug key.
val ksPath: String? = System.getenv("OMNIREAD_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
val ksPass: String? = System.getenv("OMNIREAD_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
val ksAlias: String? = System.getenv("OMNIREAD_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val ksKeyPass: String? = System.getenv("OMNIREAD_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
val hasReleaseSigning: Boolean = ksPath != null && ksPass != null && ksAlias != null && ksKeyPass != null && file(ksPath).exists()

android {
    namespace = "com.omniread.app"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.omniread.app"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        vectorDrawables { useSupportLibrary = true }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(ksPath!!)
                storePassword = ksPass
                keyAlias = ksAlias
                keyPassword = ksKeyPass
                // v1 (JAR) + v2: v1 lets keytool -printcert -jarfile verify the APK signer independently of apksigner's text output.
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    flavorDimensions += "edition"
    productFlavors {
        create("full") {
            dimension = "edition"
            resValue("string", "flavor_label", "Full")
        }
        create("einkLite") {
            dimension = "edition"
            applicationIdSuffix = ".eink"
            versionNameSuffix = "-eink"
            resValue("string", "flavor_label", "E-Ink Lite")
        }
        create("universal") {
            dimension = "edition"
            applicationIdSuffix = ".universal"
            versionNameSuffix = "-universal"
            resValue("string", "flavor_label", "Universal")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core:updater"))
    implementation(project(":core:eink-engine"))
    implementation(project(":core:utility-engine"))
    implementation(project(":core:reader-engine"))
    implementation(project(":core:catalog-engine"))
    implementation(project(":core:translate-engine"))
    implementation(project(":core:ai-engine"))
    implementation(project(":core:database"))
    implementation(project(":core:search-engine"))
    implementation(project(":core:auth-sync"))
    implementation(project(":core:quote-cards"))
    implementation(project(":core:hidden-shelf"))
    implementation(project(":core:tts-engine"))
    implementation(project(":core:stt-engine"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.glance)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.biometric)
    implementation(libs.sqlcipher.android)
    implementation(libs.androidx.sqlite.core)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
