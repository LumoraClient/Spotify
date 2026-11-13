dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "lumora-spotify"

// Public Lumora API 1.8.0 as source (from the Lumora Addon Template), so the project builds without any external
// repository. At runtime the Lumora client provides the API; it is not put into the addon jar.
include(":lumora-api")
// The Spotify addon.
include(":addon")
