import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

// Dev-only secrets from the git-ignored local.properties.
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "com.learn.deutsch"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.learn.deutsch"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Native code (ML Kit translate ~16 MB, LiteRT-LM ~22 MB) is copied once per CPU type.
        // arm64-v8a: practically every phone since 2019 (LiteRT-LM has no 32-bit ARM build).
        // x86_64: Intel Chromebooks and Intel emulators. One APK: Android Studio's Run puts only
        // the connected device's type in it, and Play sends each phone only its own from the
        // app bundle. Only a command-line/universal APK carries both (~87 MB release).
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        // The app UI is only in English and German (AppLocale.options); drop libraries' other translations.
        androidResources { localeFilters += listOf("en", "de") }
        buildConfigField("String", "GROQ_API_KEY", "\"\"")
        buildConfigField("String", "OPENROUTER_API_KEY", "\"\"")
        buildConfigField("String", "YOUTUBE_API_KEY", "\"\"")
    }

    buildTypes {
        // groq.apiKey in local.properties makes Groq the default AI tutor in debug builds only:
        // anything in BuildConfig can be read back out of the APK, so release builds never get it.
        debug {
            buildConfigField("String", "GROQ_API_KEY", "\"${localProps.getProperty("groq.apiKey", "")}\"")
            // Each key from local.properties, else from ~/.gradle/gradle.properties or -P<name>=…
            val secret = { name: String -> localProps.getProperty(name) ?: providers.gradleProperty(name).orNull.orEmpty() }
            // openrouter.apiKey: the second AI, used when the first fails (debug builds only, as above).
            buildConfigField("String", "OPENROUTER_API_KEY", "\"${secret("openrouter.apiKey")}\"")
            // youtube.apiKey: YouTube Data API v3 search for the Videos tab (debug builds only, as above).
            buildConfigField("String", "YOUTUBE_API_KEY", "\"${secret("youtube.apiKey")}\"")
            testProguardFiles("test-proguard-rules.pro")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
        
        release {
            optimization {
                enable = true
                isMinifyEnabled = true
                isShrinkResources = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        // -PliveAi=true runs ProofreadLiveTest against the real AI (skipped otherwise: tests stay offline).
        val liveAi = providers.gradleProperty("liveAi").getOrElse("")
        unitTests.all { it.systemProperty("liveAi", liveAi) }
    }
}

dependencies {
    // The Compose BOM sets the versions for the app and for androidTest, whose ui-test-junit4 has
    // no version of its own (without it: "Could not find ui-test-junit4:"). Added to both in one
    // statement, so the IDE doesn't warn "declared multiple times".
    listOf("implementation", "androidTestImplementation").forEach { add(it, platform(libs.androidx.compose.bom)) }
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.navsuite)
    implementation(libs.androidx.compose.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    // ponytail: Hilt 2.61 bundles a kotlin-metadata-jvm that can't read Kotlin 2.5 classes; drop once Hilt catches up.
    ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:${libs.versions.kotlin.get()}")
    implementation(libs.hilt.viewmodel.compose)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.okhttp)
    implementation(libs.serialization.json)
    implementation(libs.datastore.preferences)
    implementation(libs.glance.appwidget)
    implementation(libs.mlkit.translate)
    // Whiteboard: German handwriting (de-DE) to text, on the device (model downloaded once).
    implementation(libs.mlkit.ink)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.coroutines.play.services)
    implementation(libs.litertlm)
    implementation(libs.youtube.player)
    // Hören: background audio with a media notification and headset controls.
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.work.runtime)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
