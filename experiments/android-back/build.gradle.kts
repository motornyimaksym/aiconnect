// Standalone reproduction using AGP's built-in Kotlin support.
plugins { id("com.android.application") version "9.0.0" }
// Keep generated reports in the workspace directory already ignored by ESLint.
layout.buildDirectory.set(layout.projectDirectory.dir(".tmp/build"))

android {
  namespace = "demo.back"
  compileSdk = 36
  defaultConfig {
    minSdk = 31
    targetSdk = 36
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }
}

dependencies {
  implementation("androidx.activity:activity:1.9.3")
  androidTestImplementation("androidx.test:runner:1.6.2")
  androidTestImplementation("androidx.test:core:1.6.1")
  androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
  testImplementation("junit:junit:4.13.2")
  androidTestImplementation("junit:junit:4.13.2")
}
