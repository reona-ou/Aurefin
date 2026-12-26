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
    ":core:designsystem",
    ":core:jellyfin",
    ":core:database",
    ":core:image",
    ":core:player-mpv",
    ":feature:login",
    ":feature:home",
    ":feature:library",
    ":feature:detail",
    ":feature:player",
)
