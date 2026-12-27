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

rootProject.name = "Aurefin"

include(
    ":app-desktop",
    ":app-android",
    ":app-shared",
    ":core:designsystem",
    ":core:jellyfin",
    ":core:database",
    ":core:image",
    ":core:player-api",
    ":core:player-mpv",
    ":core:player-android",
    ":feature:login",
    ":feature:home",
    ":feature:library",
    ":feature:detail",
    ":feature:player",
    ":feature:settings",
    ":feature:favorites",
    ":feature:search",
    ":feature:person",
    ":feature:downloads",
)
