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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "NEXUS"

include(":app")
include(":core")
include(":ui")
include(":database")
include(":settings")
include(":device")
include(":knowledge")
include(":projects")
include(":automation")
include(":files")
include(":network")
include(":intelligence")
include(":localai")
include(":security")
include(":plugins")
include(":lifecontext")
include(":browser")
