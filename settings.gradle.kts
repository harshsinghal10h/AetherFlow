pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories {
        google { content { includeGroupByRegex("androidx.*"); includeGroupByRegex("com[.]android.*"); includeGroupByRegex("com[.]google[.]android.*"); includeGroup("com.google.testing.platform") } }
        mavenCentral()
    }
}
rootProject.name = "aetherflow-launcher"
include(":core-rust-bridge", ":core-data", ":core-design-system", ":core-liquid-glass", ":core-sakuga", ":feature-flow-mode", ":feature-canvas-mode", ":feature-drawer-folders", ":feature-search-cards", ":feature-wellbeing-triage", ":feature-settings-studio", ":app")
