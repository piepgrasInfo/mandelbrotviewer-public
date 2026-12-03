import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Everything the Android and iOS apps share: the fractal engine, the export queue, the view model
// and the whole Compose UI. :app is the Android application around it (manifest, launcher icons,
// backup rules, R8 rules, the instrumented tests); iosApp/ the iOS one, which links the Shared
// framework this module builds (static, so the app ships one binary).
//
// While the port is under way, code that is still Android-only lives in androidMain; it moves to
// commonMain as it stops needing Android. The namespace is the app's own, so R stays
// info.piepgras.mandelbrotviewer.R for the code that moved here (:app took a namespace of its own).
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    // Lint for a multiplatform library comes from this plugin; without it nothing analyses the
    // Android code at all (app's checkDependencies does not reach into a KMP module either).
    alias(libs.plugins.android.lint)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "info.piepgras.mandelbrotviewer"
        compileSdk = 37
        minSdk = 26
        // The JVM unit tests that used to live in app/src/test: :shared:testAndroidHostTest.
        withHostTest {
            isIncludeAndroidResources = true
        }
        androidResources { enable = true }
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    // Device and Apple-silicon Simulator only: GitHub's macOS runners are arm64.
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    compilerOptions {
        // expect/actual classes (BigDecimal and friends) are Beta in Kotlin 2.x.
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.cmp.runtime)
            api(libs.cmp.foundation)
            api(libs.cmp.ui)
            api(libs.cmp.ui.backhandler)
            api(libs.cmp.material3)
            api(libs.cmp.components.resources)
            api(libs.cmp.material.icons.extended)
            api(libs.lifecycle.viewmodel.compose.multiplatform)
            api(libs.lifecycle.runtime.compose.multiplatform)
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.serialization.json)
        }
        androidMain.dependencies {
            implementation(project.dependencies.platform(libs.compose.bom))
            api(libs.compose.ui)
            api(libs.compose.ui.graphics)
            api(libs.compose.ui.tooling.preview)
            api(libs.compose.material3)
            api(libs.compose.material.icons.extended)
            api(libs.core.ktx)
            api(libs.activity.compose)
            api(libs.lifecycle.runtime.ktx)
            api(libs.lifecycle.runtime.compose)
            api(libs.lifecycle.viewmodel.compose)
            api(libs.lifecycle.viewmodel.savedstate)
            api(libs.kotlinx.coroutines.android)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "info.piepgras.mandelbrotviewer.resources"
}

// :shared:iosSimulatorArm64Test boots a Simulator by name. The runner image decides which exist;
// the iOS workflow passes the one it uses (IOS_SIMULATOR), and the default is its current choice.
tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest>().configureEach {
    device.set(providers.environmentVariable("IOS_SIMULATOR").orElse("iPhone 17"))
}

// Tests that read files of the project rather than classes (see each property's test).
val appDir = rootProject.layout.projectDirectory.dir("app")
tasks.withType<Test>().configureEach {
    // RenderSamplesTest writes PNGs of the fractal for a human to look at, which is the only way
    // to review a renderer. It is skipped unless asked for:
    //   ./gradlew :shared:testAndroidHostTest --tests '*RenderSamplesTest*' -Pmandelbrot.samples=true
    systemProperty("mandelbrot.samples", providers.gradleProperty("mandelbrot.samples").getOrElse("false"))
    // AppPermissionsTest reads the app's source and merged manifests. The source manifest is a
    // declared input: without that, adding a permission leaves the test task UP-TO-DATE and the
    // test that exists for exactly that change never runs.
    systemProperty("app.sourceManifest", appDir.file("src/main/AndroidManifest.xml").asFile.absolutePath)
    systemProperty("app.buildDir", appDir.dir("build").asFile.absolutePath)
    systemProperty("app.buildType", "debug")
    inputs.file(appDir.file("src/main/AndroidManifest.xml"))
    // MathArticlesTest reads the bundled articles and figures (common to both apps),
    // LicenceDocumentTest the Android build's legal documents.
    systemProperty("app.assets", file("src/commonMain/composeResources/files").absolutePath)
    systemProperty("app.androidFiles", file("src/androidMain/composeResources/files").absolutePath)
    systemProperty("app.repoRoot", rootProject.projectDir.absolutePath)
    inputs.dir("src/commonMain/composeResources/files")
    inputs.dir("src/androidMain/composeResources/files")
    // AndroidStringsTest compares the Android string twins with the Compose resources.
    systemProperty("shared.src", file("src").absolutePath)
    inputs.dir("src/androidMain/res")
    inputs.dir("src/commonMain/composeResources")
    // PlatformWordingTest holds the iPhone's bundled documents to legal/ios.
    inputs.dir("src/iosMain/composeResources")
    // ...and reads the iPhone's Kotlin for the strings it shows.
    inputs.dir("src/iosMain/kotlin")
    inputs.dir(rootProject.file("legal/ios"))
    // The in-app Licence document is generated from these two, and LicenceDocumentTest holds it
    // to them - declared so an edit to either is not answered UP-TO-DATE.
    inputs.files(rootProject.file("LICENSE"), rootProject.file("THIRD-PARTY-NOTICES.md"))
}
