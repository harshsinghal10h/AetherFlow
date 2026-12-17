plugins {
    alias(libs.plugins.library)
    alias(libs.plugins.kotlin)
}

android {
    namespace = "dev.aetherflow.corerustbridge"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig {
        minSdk = 29
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

val hostCore by tasks.registering(Exec::class) {
    workingDir(rootProject.file("rust-core"))
    commandLine("cargo", "build", "--locked")
}
tasks.withType<Test>().configureEach {
    dependsOn(hostCore)
    systemProperty("java.library.path", rootProject.file("rust-core/target/debug").absolutePath)
    System.getProperties().stringPropertyNames().filter { it.startsWith("robolectric.") || it.contains("proxyHost") || it.contains("proxyPort") || it.endsWith("trustStore") }.forEach { systemProperty(it, System.getProperty(it)) }
}
