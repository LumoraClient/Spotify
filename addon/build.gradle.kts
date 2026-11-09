// Lumora Spotify: one Lumora addon jar for every Minecraft version the Lumora client supports (1.8.9 to 26.3).
// It only uses the public Lumora API, no Minecraft or Fabric classes and no bundled libraries.
// Install: copy addon/build/libs/LumoraSpotify-<version>.jar into %APPDATA%\LumoraClient\addons and install it in
// the Lumora hub under General > Addons.
plugins {
    `java-library`
}

version = providers.gradleProperty("spotify.version").get()

base {
    archivesName.set("LumoraSpotify")
}

dependencies {
    // provided at runtime by the Lumora client
    compileOnly(project(":lumora-api"))
    testImplementation(project(":lumora-api"))
    // Minecraft provides Gson; 1.8.9 and 1.12.2 ship 2.2.4, so the code compiles against that version
    compileOnly("com.google.code.gson:gson:2.2.4")
    testImplementation("com.google.code.gson:gson:2.2.4")

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    withSourcesJar()
}

tasks.test {
    useJUnitPlatform()
}

tasks.processResources {
    val v = project.version.toString()
    inputs.property("version", v)
    filesMatching("lumora-addon.json") {
        expand("version" to v)
    }
}

tasks.jar {
    from(rootProject.file("LICENSE")) { rename { "LICENSE_lumora-spotify" } }
}
