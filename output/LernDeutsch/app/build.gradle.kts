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
    // Native code (ML Kit translate ~16 MB, LiteRT-LM ~22 MB) is copied once per CPU type.
    // arm64-v8a: practically every phone since 2019 (LiteRT-LM has no 32-bit ARM build).
    // x86_64: Intel Chromebooks and Intel emulators. One APK per CPU type (~41 MB instead of
    // ~87 MB for both); Play does the same from the app bundle, Android Studio's Run picks the
    // device's one. (Split APKs can't be combined with ndk.abiFilters, so the 32-bit ABIs are
    // dropped by the excludes below, which also cover the bundle.)
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }
    packaging {
        jniLibs.excludes += listOf("lib/armeabi-v7a/**", "lib/x86/**")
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
    // The Compose BOM sets the versions for the app and for androidTest, whose ui-test-junit4 has
    // no version of its own (without it: "Could not find ui-test-junit4:"). Added to both in one
    // statement, so the IDE doesn't warn "declared multiple times".
    listOf("implementation", "androidTestImplementation").forEach { add(it, platform(libs.androidx.compose.bom)) }
    implementation(libs.androidx.activity.compose)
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
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
