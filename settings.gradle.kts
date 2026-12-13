val engineOnly = System.getenv("ENGINE_ONLY") != null
pluginManagement {
    repositories {
        if (System.getenv("ENGINE_ONLY") == null) google()
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("com.android.application") version "8.7.3"
        id("org.jetbrains.kotlin.android") version "2.1.0"
        id("org.jetbrains.kotlin.jvm") version "2.1.0"
        id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
        id("org.jetbrains.kotlin.plugin.serialization") version "2.1.0"
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (!engineOnly) google()
        mavenCentral()
    }
}
rootProject.name = "Barq"
include(":engine")
// ENGINE_ONLY=1 builds and tests the download engine without the Android SDK.
if (!engineOnly) include(":app")
