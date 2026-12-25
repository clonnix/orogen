plugins {
    id("orogen-base")
    id("net.neoforged.moddev")
}

// A second mod that plays through the first one. Only used by the smokeTest run, never released.
val smokeTest: SourceSet by sourceSets.creating

dependencies {
    compileOnly(project(":core"))
    "smokeTestCompileOnly"(project(":core"))
    "smokeTestCompileOnly"(sourceSets.main.get().output)
}

neoForge {
    version = BuildConfig.NEOFORGE_VERSION
    addModdingDependenciesTo(smokeTest)
    addModdingDependenciesTo(sourceSets.test.get())

    val orogen = mods.create("orogen") {
        sourceSet(sourceSets.main.get())
        sourceSet(project(":core").sourceSets.main.get())
    }
    val orogenSmokeTest = mods.create("orogen_smoketest") {
        sourceSet(smokeTest)
    }

    runs {
        create("client") {
            client()
            loadedMods = setOf(orogen)
        }

        create("smokeTest") {
            client()
            sourceSet = smokeTest
            loadedMods = setOf(orogen, orogenSmokeTest)
            gameDirectory = layout.projectDirectory.dir("run/smoketest")
        }
    }
}

tasks {
    processResources {
        val properties = mapOf(
            "version" to project.version.toString(),
            "minecraft" to BuildConfig.MINECRAFT_VERSION,
        )
        inputs.properties(properties)

        filesMatching("META-INF/neoforge.mods.toml") {
            expand(properties)
        }
    }

    jar {
        // The updater recognizes the mod by this name.
        archiveFileName = "orogen-neoforge-${project.version}-mc${BuildConfig.MINECRAFT_VERSION}.jar"
        duplicatesStrategy = DuplicatesStrategy.FAIL
        destinationDirectory = rootProject.layout.buildDirectory.dir("mods")
        from(project(":core").sourceSets.main.get().output)
    }
}
