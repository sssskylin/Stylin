pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "closet"
includeBuild("services")
include("common")
include("proto")