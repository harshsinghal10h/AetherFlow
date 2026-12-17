plugins {
    alias(libs.plugins.app)
    alias(libs.plugins.kotlin)
    alias(libs.plugins.compose)
}

android {
    namespace = "dev.aetherflow.launcher"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig {
        minSdk = 29
        applicationId = "dev.aetherflow.launcher"
        targetSdk = 35
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        versionCode = 2
        versionName = "0.2.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.compose.foundation:foundation:1.7.6")
    implementation("androidx.compose.animation:animation:1.7.6")
    implementation("androidx.compose.material:material-icons-core:1.7.6")
    implementation("androidx.activity:activity-compose:1.10.0")
    testImplementation("org.json:json:20240303")
    implementation("androidx.window:window:1.3.0")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4:1.7.6")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.7.6")
    implementation(project(":core-rust-bridge"))
    implementation(project(":core-data"))
    implementation(project(":core-design-system"))
    implementation(project(":core-liquid-glass"))
    implementation(project(":core-sakuga"))
    implementation(project(":feature-flow-mode"))
    implementation(project(":feature-canvas-mode"))
    implementation(project(":feature-drawer-folders"))
    implementation(project(":feature-search-cards"))
    implementation(project(":feature-wellbeing-triage"))
    implementation(project(":feature-settings-studio"))
}

val buildRustCore by tasks.registering(Exec::class) {
    workingDir(rootProject.file("rust-core"))
    inputs.files(rootProject.fileTree("rust-core/src"),rootProject.file("rust-core/Cargo.toml"),rootProject.file("rust-core/Cargo.lock"))
    outputs.dir(file("src/main/jniLibs"))
    commandLine("cargo", "ndk", "--platform", "29", "-t", "arm64-v8a", "-t", "armeabi-v7a", "-t", "x86_64",
        "-o", "../app/src/main/jniLibs", "build", "--locked", "--release")
}
tasks.named("preBuild") { dependsOn(buildRustCore) }

val hostCore by tasks.registering(Exec::class) {
    workingDir(rootProject.file("rust-core"))
    commandLine("cargo", "build", "--locked")
}
tasks.withType<Test>().configureEach {
    dependsOn(hostCore)
    // Native JNI libraries are scoped to the Android test class loader.
    forkEvery = 1
    systemProperty("java.library.path", rootProject.file("rust-core/target/debug").absolutePath)
    System.getProperties().stringPropertyNames().filter { it.startsWith("robolectric.") || it.contains("proxyHost") || it.contains("proxyPort") || it.endsWith("trustStore") }.forEach { systemProperty(it, System.getProperty(it)) }
}
