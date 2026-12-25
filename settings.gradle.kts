rootProject.name = "orogen"

pluginManagement {
    repositories {
        maven("https://maven.neoforged.net/releases/")
        mavenCentral()
        gradlePluginPortal()
    }
}

include("core")
include("neoforge")
