pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "VMOX PLAY"
include(":app")

val movEngineeBuild = listOf(
    file("../MOV-ENGINEE"),
    file("MOV-ENGINEE")
).firstOrNull { it.resolve("settings.gradle.kts").isFile }

if (movEngineeBuild != null) {
    includeBuild(movEngineeBuild) {
        dependencySubstitution {
            substitute(module("com.github.anonymous-01-ghost.MOV-ENGINEE:library-android"))
                .using(project(":library"))
        }
    }
}
