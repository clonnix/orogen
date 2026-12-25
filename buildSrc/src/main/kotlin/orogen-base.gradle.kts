plugins {
    id("java-library")
}

group = "io.github.clonnix.orogen"
version = BuildConfig.version()

base {
    archivesName = "orogen-${project.name}"
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release = 21
        options.compilerArgs.add("-Xlint:deprecation,unchecked")
    }

    withType<Test>().configureEach {
        useJUnitPlatform()
    }
}
