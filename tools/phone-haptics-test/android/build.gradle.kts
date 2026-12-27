/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

// One module, plain Android and Kotlin, no libraries: see the README one folder up.
plugins {
  id("com.android.application") version "8.9.1"
  id("org.jetbrains.kotlin.android") version "2.0.21"
}

android {
  namespace = "io.github.basslet.phonehapticstest"
  compileSdk = 36

  defaultConfig {
    applicationId = "io.github.basslet.phonehapticstest"
    minSdk = 31
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  kotlinOptions { jvmTarget = "17" }
}
