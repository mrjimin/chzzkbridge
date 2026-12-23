pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "chzzkbridge"

include("common", "core", "velocity", "paper", "mod")
