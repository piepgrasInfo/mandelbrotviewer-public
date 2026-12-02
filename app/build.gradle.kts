plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

import java.util.Properties

// Release signing is configured only when keystore.properties exists, so a fresh
// clone (and CI) can still build debug without the signing material.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val hasReleaseSigning = keystorePropertiesFile.exists()

android {
    namespace = "info.piepgras.mandelbrotviewer"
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
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.all {
            // RenderSamplesTest writes PNGs of the fractal for a human to look at, which
            // is the only way to review a renderer. It is skipped unless asked for:
            //   ./gradlew :app:testDebugUnitTest --tests '*RenderSamplesTest*' -Pmandelbrot.samples=true
            it.systemProperty(
                "mandelbrot.samples",
                providers.gradleProperty("mandelbrot.samples").getOrElse("false"),
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

// AppPermissionsTest reads the source and merged manifests from these properties. The
// source manifest is a declared input: without that, adding a permission leaves the test
// task UP-TO-DATE and the test that exists for exactly that change never runs.
// MathArticlesTest likewise reads the bundled document assets.
tasks.withType<Test>().configureEach {
    systemProperty("app.sourceManifest", file("src/main/AndroidManifest.xml").absolutePath)
    systemProperty("app.buildDir", layout.buildDirectory.get().asFile.absolutePath)
    systemProperty("app.assets", file("src/main/assets").absolutePath)
    systemProperty("app.repoRoot", rootProject.projectDir.absolutePath)
    inputs.file("src/main/AndroidManifest.xml")
    inputs.dir("src/main/assets")
    // The in-app Licence document is generated from these two, and LicenceDocumentTest
    // holds it to them - declared so an edit to either is not answered UP-TO-DATE.
    inputs.files(rootProject.file("LICENSE"), rootProject.file("THIRD-PARTY-NOTICES.md"))
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.viewmodel.savedstate)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    debugImplementation(libs.compose.ui.test.manifest)
}
