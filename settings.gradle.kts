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
rootProject.name = "yuanlai"
include(
    ":app",
    ":core:designsystem",
    ":core:model",
    ":core:common",
    ":core:database",
    ":core:network",
    ":data:repository",
)
