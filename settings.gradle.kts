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
        // Google Home APIs SDK: downloaded by hand from developers.home.google.com (see GOOGLE_HOME_SETUP.md).
        maven {
            url = uri(rootDir.resolve("home-sdk"))
            content { includeGroup("com.google.android.gms") }
        }
    }
}

rootProject.name = "Nightstand"
include(":app")
