plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

import java.util.Properties

// Release signing is configured only when keystore.properties exists, so a fresh
// clone (and CI) can still build debug without the signing material.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val hasReleaseSigning = keystorePropertiesFile.exists()

android {
    // The code, resources and the R class live in :shared under info.piepgras.mandelbrotviewer;
    // this shell takes a namespace of its own (the applicationId stays info.piepgras.mandelbrotviewer).
    namespace = "info.piepgras.mandelbrotviewer.app"
    // The test APK's package as before the split.
    testNamespace = "info.piepgras.mandelbrotviewer.test"
    compileSdk = 37

    defaultConfig {
        applicationId = "info.piepgras.mandelbrotviewer"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "1.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            val keystoreProperties = Properties().apply {
                load(keystorePropertiesFile.inputStream())
            }
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile")!!)
                storePassword = keystoreProperties.getProperty("storePassword")!!
                keyAlias = keystoreProperties.getProperty("keyAlias")!!
                keyPassword = keystoreProperties.getProperty("keyPassword")!!
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    bundle {
        language {
            // The app switches locale in-app, so every language has to be in the
            // installed base APK rather than split out on demand.
            enableSplit = false
        }
    }

    buildFeatures {
        compose = true
    }

    // :app:lintDebug also lints :shared, where all the code now is, so the one documented lint
    // command still covers everything and its 0-error rule still means what it says.
    lint {
        checkDependencies = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

// The JVM tests moved to :shared with the code (:shared:testAndroidHostTest); the properties
// they read are set in shared/build.gradle.kts.

dependencies {
    implementation(project(":shared"))
    implementation(platform(libs.compose.bom))
    debugImplementation(libs.compose.ui.tooling)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    debugImplementation(libs.compose.ui.test.manifest)
}
