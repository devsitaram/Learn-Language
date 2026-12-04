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
        // x86_64: Intel Chromebooks and Intel emulators. Users don't pay for both: Play delivers
        // only the device's ABI from the app bundle, and Android Studio's Run builds only the
        // connected device's ABI. Only a universal APK (sideloading) carries both.
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        buildConfigField("String", "GROQ_API_KEY", "\"\"")
    }

    buildTypes {
        // groq.apiKey in local.properties makes Groq the default AI tutor in debug builds only:
        // anything in BuildConfig can be read back out of the APK, so release builds never get it.
        debug {
            buildConfigField("String", "GROQ_API_KEY", "\"${localProps.getProperty("groq.apiKey", "")}\"")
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
    }
}

dependencies {
    // The Compose BOM is needed twice: here for the app, and below for androidTest, whose
    // ui-test-junit4 has no version of its own (without it: "Could not find ui-test-junit4:").
    // The IDE's "declared multiple times" warning on these two lines is a false positive.
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.navsuite)
    implementation(libs.androidx.compose.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.viewmodel.compose)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.okhttp)
    implementation(libs.serialization.json)
    implementation(libs.datastore.preferences)
    implementation(libs.mlkit.translate)
    implementation(libs.coroutines.play.services)
    implementation(libs.litertlm)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
