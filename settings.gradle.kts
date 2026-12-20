pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "KharchaTracker"
include(":parser")
// `-PparserOnly` lets you run the pure-JVM parser tests without an Android SDK installed.
if (!providers.gradleProperty("parserOnly").isPresent) {
    include(":app")
}
