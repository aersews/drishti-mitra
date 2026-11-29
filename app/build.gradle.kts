plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

android {
  namespace = "org.drishtimitra.app"
  compileSdk { version = release(36) }

  defaultConfig {
    applicationId = "org.drishtimitra.app"
    minSdk = 26
    targetSdk = 36
    versionCode = 2
    versionName = "2.0.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    vectorDrawables { useSupportLibrary = true }
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      isShrinkResources = false
      proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro"
      )
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      signingConfig = signingConfigs.getByName("debugConfig")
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
    // The TFLite runtime needs to open the model with AssetManager.openFd().
    noCompress += "tflite"
  }

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
    }
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

// Robolectric writes its download lock and Android runtime jars under user.home.
// Keep that inside the build directory so CI and sandboxed builds are reproducible,
// and use the container's pre-cached android-all jar when available offline.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
  systemProperty(
    "user.home",
    layout.buildDirectory.dir("test-home").get().asFile.absolutePath
  )
  val preCachedRobolectricDir = file(
    "/home/appuser/.m2/repository/org/robolectric/android-all-instrumented/16-robolectric-13921718-i7"
  )
  if (preCachedRobolectricDir.isDirectory) {
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", preCachedRobolectricDir.absolutePath)
  }
}

// Pin Kotlin stdlib/reflect to match AGP 9.1.1's embedded Kotlin 2.2 compiler so
// litertlm-android:0.19.1 (whose POM declares kotlin-reflect:2.4.0) compiles cleanly.
configurations.configureEach {
  resolutionStrategy.force(
    "org.jetbrains.kotlin:kotlin-stdlib:2.2.21",
    "org.jetbrains.kotlin:kotlin-stdlib-jdk7:2.2.21",
    "org.jetbrains.kotlin:kotlin-stdlib-jdk8:2.2.21",
    "org.jetbrains.kotlin:kotlin-reflect:2.2.21",
    "org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2",
    "org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2",
    "org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.10.2"
  )
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
  compilerOptions {
    freeCompilerArgs.add("-Xskip-metadata-version-check")
  }
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)

  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)

  implementation(libs.kotlinx.coroutines.android)

  // On-device object detection. The models are bundled in app/src/main/assets.
  implementation("com.google.mediapipe:tasks-vision:0.10.35")
  implementation(libs.litert)

  // On-device vision-language model runtime (LiteRT-LM Kotlin API).
  implementation(libs.litertlm.android)

  // Bundled, 100% offline on-device OCR for both Devanagari (Hindi) and Latin (English) scripts.
  implementation(libs.mlkit.text.recognition.devanagari)

  testImplementation(platform(libs.androidx.compose.bom))
  testImplementation(libs.junit)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.androidx.test.core)
  testImplementation(libs.robolectric)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.kotlinx.coroutines.test)

  debugImplementation(libs.androidx.compose.ui.tooling)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
}

