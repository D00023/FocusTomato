import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        FileInputStream(keystorePropertiesFile).use { load(it) }
    }
}

// 构建期「专属版」扩展目录（可选）。正式版不传该属性，只编 official flavor；
// 私有专属版通过 -PcustomEditionDir=<目录> 注入自己的 EditionHooks、资源与 assets，
// 这些内容不进入公共仓库。详见 EditionExtension.kt 的说明。
val customEditionDir: String? = providers.gradleProperty("customEditionDir").orNull

android {
    namespace = "com.focus.tomato"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.focus.tomato"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "1.2.8"
    }

    flavorDimensions += "edition"
    productFlavors {
        create("official") {
            dimension = "edition"
            isDefault = true
        }
        if (customEditionDir != null) {
            create("custom") {
                dimension = "edition"
            }
        }
    }

    sourceSets {
        val editionDir = customEditionDir?.let { rootProject.file(it) }
        if (editionDir != null) {
            getByName("custom") {
                java.srcDir(File(editionDir, "src/main/java"))
                res.srcDir(File(editionDir, "src/main/res"))
                assets.srcDir(File(editionDir, "src/main/assets"))
                val editionManifest = File(editionDir, "src/main/AndroidManifest.xml")
                if (editionManifest.exists()) manifest.srcFile(editionManifest)
            }
        }
    }

    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Release signing: use the dedicated release keystore when available;
            // otherwise fall back to the debug signing config so the release APK
            // stays installable (environment may forbid private-key material).
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-opt-in=kotlin.RequiresOptIn")
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/*.kotlin_module",
            )
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.01.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
