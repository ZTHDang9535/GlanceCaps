import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.robit.id"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    val autoVersionCode = providers.gradleProperty("robitVersionCode").orNull?.toIntOrNull() ?: 17
    val autoVersionName = providers.gradleProperty("robitVersionName").orNull ?: "1.1.0"

    defaultConfig {
        applicationId = "com.robit.id"
        minSdk = 29
        targetSdk = 35
        versionCode = autoVersionCode
        versionName = autoVersionName
    }

    androidResources {
        localeFilters += listOf("id", "en")
    }

    val keystorePropsFile = rootProject.file("keystore.properties")
    val keystoreProps = Properties().apply {
        if (keystorePropsFile.exists()) {
            keystorePropsFile.inputStream().use { load(it) }
        }
    }

    val ksPath = System.getenv("ROBIT_KEYSTORE_PATH")
        ?: keystoreProps.getProperty("storeFile")
    val ksPassword = System.getenv("ROBIT_KEYSTORE_PASSWORD")
        ?: keystoreProps.getProperty("storePassword")
    val ksAlias = System.getenv("ROBIT_KEY_ALIAS")
        ?: keystoreProps.getProperty("keyAlias")
    val ksKeyPassword = System.getenv("ROBIT_KEY_PASSWORD")
        ?: keystoreProps.getProperty("keyPassword")
    val hasReleaseSigning = !ksPath.isNullOrBlank() &&
        !ksPassword.isNullOrBlank() &&
        !ksAlias.isNullOrBlank() &&
        !ksKeyPassword.isNullOrBlank() &&
        file(ksPath).exists()

    signingConfigs {
        if (hasReleaseSigning) {
            create("robit") {
                storeFile = file(ksPath!!)
                storeType = "pkcs12"
                storePassword = ksPassword
                keyAlias = ksAlias
                keyPassword = ksKeyPassword
            }
        }
    }

    flavorDimensions += "tier"
    productFlavors {
        create("lite") {
            dimension = "tier"
            isDefault = true
            buildConfigField("boolean", "HYPER_ONLY", "true")
        }
        create("full") {
            dimension = "tier"
            ndk { abiFilters += listOf("arm64-v8a") }
            buildConfigField("boolean", "HYPER_ONLY", "false")
        }
    }

    buildTypes {
        debug {
            // Gunakan debug keystore bawaan Android
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("robit")
            }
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
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    "fullImplementation"(project(":tepi"))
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
    implementation("top.yukonga.miuix.kmp:miuix-ui:0.9.5-rc06")
    implementation("top.yukonga.miuix.kmp:miuix-blur:0.9.5-rc06")
    implementation("top.yukonga.miuix.kmp:miuix-glass:0.9.5-rc06")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.health.connect:connect-client:1.1.0-alpha07")
    testImplementation("junit:junit:4.13.2")
    // ML Kit on-device translation is declared exclusively in :tepi fullImplementation
}
