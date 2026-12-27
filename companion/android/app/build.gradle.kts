/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.android)
  alias(libs.plugins.kotlin.compose)
}

// The MIT license asks for its notice in every copy, so the APK carries LICENSE as an asset.
// Beside it go the clips both apps ship.
val sharedAssets = layout.buildDirectory.dir("generated/sharedAssets")
val copyAssets = tasks.register<Sync>("copyAssets") {
  from(rootDir.resolve("../../LICENSE"))
  from(rootDir.resolve("../shared/clips")) { into("clips") }
  into(sharedAssets)
}
// The desktop's font, under the name a resource may have. Its licence is in the assets.
val fontResources = layout.buildDirectory.dir("generated/fontResources")
val copyFont = tasks.register<Sync>("copyFont") {
  from(rootDir.resolve("../../frontend/src/fonts/Inter-VariableFont_opsz,wght.ttf")) {
    into("font")
    rename { "inter.ttf" }
  }
  into(fontResources)
}
tasks.named("preBuild") { dependsOn(copyAssets, copyFont) }

android {
  namespace = "io.github.basslet.hapticsstudio"
  compileSdk = 36

  sourceSets["main"].assets.srcDir(sharedAssets)
  sourceSets["main"].res.srcDir(fontResources)
  sourceSets["test"].resources.srcDir(rootDir.resolve("../shared/expected"))

  defaultConfig {
    applicationId = "io.github.basslet.hapticsstudio.companion"
    minSdk = 31
    targetSdk = 36
    // The release workflow passes its run number, so each release installs over the one before.
    versionCode = project.findProperty("versionCode")?.toString()?.toInt() ?: 1
    versionName = "1.0.0"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  buildTypes {
    debug {
      enableUnitTestCoverage = true
    }
    release {
      isMinifyEnabled = false
      proguardFiles(
          getDefaultProguardFile("proguard-android-optimize.txt"),
          "proguard-rules.pro",
      )
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  kotlinOptions {
    jvmTarget = "17"
    allWarningsAsErrors = true
  }

  lint {
    warningsAsErrors = true
    // These turn red by themselves when someone else publishes a version.
    disable += listOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable", "OldTargetApi")
  }

  testOptions {
    // What the tests read as assets is what goes into the APK.
    unitTests.all {
      it.inputs.files(copyAssets)
      it.inputs.dir("src/main/assets")
      // The tests of the words read them from the file.
      it.inputs.file("src/main/res/values/strings.xml")
      it.systemProperty("assetsDir", sharedAssets.get().asFile.path)
      it.systemProperty("expectedDir", rootDir.resolve("../shared/expected").path)
      // What the app links, for the test of the licences.
      val linked =
          configurations.named("releaseRuntimeClasspath").map { classpath ->
            classpath.incoming.resolutionResult.allComponents
                .mapNotNull { component -> component.id as? ModuleComponentIdentifier }
                .joinToString(",") { id -> "${id.group}:${id.module}" }
          }
      it.inputs.property("linked", linked)
      val test = it
      test.doFirst { test.systemProperty("linked", linked.get()) }
    }
  }

  buildFeatures {
    compose = true
    // The version on Settings is the build's.
    buildConfig = true
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.activity.compose)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.ui)
  implementation(libs.androidx.ui.graphics)
  implementation(libs.androidx.ui.tooling.preview)
  implementation(libs.androidx.material3)
  implementation(libs.androidx.material.icons.extended)
  // Android has its own org.json, which is the one that runs.
  implementation(libs.socket.io.client) { exclude(group = "org.json", module = "json") }
  debugImplementation(libs.androidx.ui.tooling)
  testImplementation(libs.junit)
  testImplementation(libs.json)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.junit)
}
