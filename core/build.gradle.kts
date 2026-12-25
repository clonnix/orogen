plugins {
    id("orogen-base")
}

tasks.register<JavaExec>("planetMaps") {
    description = "Paints maps of a planet. Choose another one with -Pseed=5."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "io.github.clonnix.orogen.planet.PlanetMaps"
    args(layout.buildDirectory.dir("planet").get().asFile.path, providers.gradleProperty("seed").getOrElse("1"))
}
