plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.robit.id"
    compileSdk = 36

    val autoVersionCode = providers.gradleProperty("robitVersionCode").orNull?.toIntOrNull() ?: 4
    val autoVersionName = providers.gradleProperty("robitVersionName").orNull ?: "1.0.4"

    defaultConfig {
        applicationId = "com.robit.id"
        minSdk = 29
        targetSdk = 35
        versionCode = autoVersionCode
        versionName = autoVersionName
    }

    signingConfigs {
        create("robit") {
            storeFile = file("robit.p12")
            storeType = "pkcs12"
            storePassword = "robitapp"
            keyAlias = "robit"
            keyPassword = "robitapp"
        }
    }

    flavorDimensions += "tier"
    productFlavors {
        create("lite") {
            dimension = "tier"
            isDefault = true
        }
        create("full") {
            dimension = "tier"
            ndk { abiFilters += listOf("arm64-v8a") }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("robit")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("robit")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":tepi"))
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.animation:animation")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.health.connect:connect-client:1.1.0-alpha07")
    // Full flavor adds on-device translation (arm64-v8a only, keeps Lite APK lightweight)
    "fullImplementation"("com.google.mlkit:translate:17.0.3")
    "fullImplementation"("com.google.mlkit:language-id:17.0.6")
}
