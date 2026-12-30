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
rootProject.name = "JellyTV"
include(":app")
// The music engine: https://github.com/ReD9541/KikuEngine, cloned into the same folder as JellyTV.
includeBuild(listOf("../KikuEngine/android", "../../apps/KikuEngine/android").firstOrNull { file(it).isDirectory }
    ?: error("JellyTV needs KikuEngine next to it: git clone https://github.com/ReD9541/KikuEngine.git ../KikuEngine"))
