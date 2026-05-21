plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

fun configString(name: String, defaultValue: String): String {
  val value =
    providers.gradleProperty(name).orElse(providers.environmentVariable(name)).orElse(defaultValue).get()
  return "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""
}

android {
    namespace = "com.listenai.localparlor"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.listenai.localparlor"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "LOCAL_MODEL_DIR", configString("LOCAL_MODEL_DIR", ""))
        buildConfigField("String", "DEFAULT_MODEL_FILE_NAME", configString("DEFAULT_MODEL_FILE_NAME", "gemma-4-E2B-it.litertlm"))
        buildConfigField(
          "String",
          "DEFAULT_MODEL_URL",
          configString("DEFAULT_MODEL_URL", "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm"),
        )
        buildConfigField("String", "DEFAULT_TTS_VOICE_NAME", configString("DEFAULT_TTS_VOICE_NAME", ""))
        buildConfigField("String", "TTS_VOICE_DESCRIPTION", configString("TTS_VOICE_DESCRIPTION", "年轻女性，普通话标准，声音清晰自然，音色稳定，语速适中。"))
        buildConfigField("String", "TTS_REFERENCE_AUDIO", configString("TTS_REFERENCE_AUDIO", ""))
        buildConfigField("String", "TTS_REFERENCE_TEXT", configString("TTS_REFERENCE_TEXT", ""))
        ndk {
          abiFilters += "arm64-v8a"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
      compose = true
      aidl = false
      buildConfig = true
      shaders = false
    }

    packaging {
      resources {
        excludes += "/META-INF/{AL2.0,LGPL2.1}"
      }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.kotlinx.coroutines.android)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.foundation)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.material.icons.extended)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.litertlm)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)
  implementation(libs.androidx.work.runtime.ktx)
}
