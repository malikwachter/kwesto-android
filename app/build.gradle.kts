plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/**
 * Files from outside app/ that the app shows, copied into the APK's assets:
 * - the release notes from the F-Droid changelogs (fastlane/metadata/android/<locale>/changelogs/
 *   <versionCode>.txt), written once, shown by F-Droid, on GitHub and in the app, as
 *   changelogs/<language>/<versionCode>.txt
 * - the app's own license (LICENSE) as licenses/gpl-3.0.txt, for the "About" screen
 */
abstract class AppAssets : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val metadata: DirectoryProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val license: RegularFileProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun copy() {
        val target = output.get().asFile
        target.deleteRecursively()
        license.get().asFile.copyTo(target.resolve("licenses/gpl-3.0.txt"))
        metadata.get().asFile.listFiles().orEmpty().forEach { locale ->
            val language = locale.name.substringBefore("-")          // "de-DE" -> "de"
            locale.resolve("changelogs").listFiles { f -> f.name.endsWith(".txt") }.orEmpty().forEach {
                it.copyTo(target.resolve("changelogs/$language/${it.name}"), overwrite = true)
            }
        }
    }
}

val appAssets = tasks.register<AppAssets>("appAssets") {
    metadata.set(rootProject.layout.projectDirectory.dir("fastlane/metadata/android"))
    license.set(rootProject.layout.projectDirectory.file("LICENSE"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(appAssets, AppAssets::output)
    }
}

// Release signing: the release workflow writes the keystore from the repository secrets
// and passes its place and passwords as environment variables. Without them a release build
// stays unsigned (fine for a local check, not installable).
val keystorePath: String? = System.getenv("KWESTO_KEYSTORE")

android {
    namespace = "de.kwesto"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "de.kwesto"
        minSdk = 26
        targetSdk = 37
        // The version: change both for a new release, in the release branch (docs/development.md).
        // Written out, not computed, so F-Droid can read them. The release workflow checks that
        // the tag says the same: tag v1.2.3 = versionName "1.2.3" = versionCode 10203.
        versionCode = 1000
        versionName = "0.10.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"   // device tests, src/androidTest
        // Where the app's source code is (GPL): shown on the "About" screen. Set in gradle.properties.
        val sourceUrl = providers.gradleProperty("kwesto.sourceUrl").get()
        buildConfigField("String", "SOURCE_URL", "\"$sourceUrl\"")
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KWESTO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KWESTO_KEY_ALIAS")
                keyPassword = System.getenv("KWESTO_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"   // installable next to the release app
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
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

    androidResources {
        generateLocaleConfig = true   // lets Android offer the app's languages in its settings
    }

    dependenciesInfo {
        // No signed Google blob in the APK: F-Droid and reproducible builds don't want it.
        includeInApk = false
        includeInBundle = false
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        disable += "NewerVersionAvailable"   // versions are updated on purpose, see libs.versions.toml
        disable += "GradleDependency"
        disable += "AndroidGradlePluginVersion"
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.work)
    implementation(libs.androidx.glance)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.json)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.uiautomator)
}
