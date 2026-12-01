plugins {
    java
    id("com.gradleup.shadow") version "8.3.5"
}

// Project repositories replace the settings ones, so all three are listed.
repositories {
    maven(uri("https://repo.runelite.net")) {
        content { includeGroupAndSubgroups("net.runelite") }
    }
    maven(uri("https://jitpack.io")) {
        content { includeGroupAndSubgroups("com.github.TeamNewPipe") }
    }
    mavenCentral {
        content { excludeGroupAndSubgroups("net.runelite") }
    }
}

// NewPipe Extractor needs Java 17 (RuneLite Mobile runs Java 17; desktop RuneLite needs its Java 17 build).
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
}

dependencies {
    compileOnly("net.runelite:client:${property("runelite.release")}")
    compileOnly(libs.guice.core)
    compileOnly(libs.javax.inject)
    compileOnly(libs.slf4j.api)
    compileOnly(libs.findbugs)

    // YouTube search/download (GPL-3.0) and AAC decoding (public domain), bundled into the jar.
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")
    implementation("de.sfuhrm:jaad:0.8.7")
}

tasks.jar {
    archiveClassifier.set("thin")
    finalizedBy(tasks.shadowJar)
}

tasks.shadowJar {
    archiveFileName.set("musicplayer.jar")
    archiveClassifier.set("")
    // RuneLite ships its own (older) protobuf; keep the bundled libraries private to this plugin.
    val lib = "net.runelite.musicplayer.lib"
    relocate("com.google.protobuf", "$lib.protobuf")
    relocate("org.jsoup", "$lib.jsoup")
    relocate("org.mozilla", "$lib.mozilla")
    relocate("com.grack.nanojson", "$lib.nanojson")
    relocate("org.schabi.newpipe", "$lib.newpipe")
    relocate("net.sourceforge.jaad", "$lib.jaad")
    relocate("javax.annotation", "$lib.jsr305")
    mergeServiceFiles()
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/versions/**", "module-info.class")
}

tasks.register<Copy>("installPlugin") {
    group = "application"
    description = "Install the Music Player plugin into RuneLite's sideloaded plugins directory"
    dependsOn(tasks.shadowJar)
    from(tasks.shadowJar)
    into(File(System.getProperty("user.home"), ".runelite/sideloaded-plugins"))
}
