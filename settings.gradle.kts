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

rootProject.name = "OmniRead"

include(":app")
include(":core:updater")
include(":core:eink-engine")
include(":core:utility-engine")
include(":core:reader-engine")
// Further API modules are added with their iterations (see docs/ITERATION_LOG.md):
// :core:catalog-engine, :core:sync-engine, :core:tts-engine, :core:stt-engine,
// :core:translate-engine, :core:ai-engine, :core:database, :core:search-engine, :core:auth-sync
include(":core:catalog-engine")
include(":core:sync-engine")
include(":core:auth-sync")
include(":server:omnisync-server")
include(":core:tts-engine")
include(":core:stt-engine")
include(":core:ai-engine")
include(":core:translate-engine")
include(":core:database")
include(":core:search-engine")
include(":core:quote-cards")
include(":core:hidden-shelf")
