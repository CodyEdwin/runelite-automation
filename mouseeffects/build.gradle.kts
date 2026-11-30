plugins {
    java
}

dependencies {
    compileOnly("net.runelite:client:${property("runelite.release")}")
    compileOnly(libs.guice.core)
    compileOnly(libs.javax.inject)
    compileOnly(libs.slf4j.api)
    compileOnly(libs.findbugs)

    testImplementation(libs.junit)
    testImplementation("net.runelite:client:${property("runelite.release")}")
}

tasks.jar {
    archiveFileName.set("mouseeffects.jar")
}

tasks.register<Copy>("installPlugin") {
    group = "application"
    description = "Install the Mouse Effects plugin into RuneLite's sideloaded plugins directory"
    dependsOn(tasks.jar)
    from(tasks.jar)
    into(File(System.getProperty("user.home"), ".runelite/sideloaded-plugins"))
}
