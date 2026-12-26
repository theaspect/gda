// Versions, their trust analyses and decisions: depbook (.depbook/, .claude/skills/depbook).
plugins {
    kotlin("jvm") version "2.5.0"
    application
}

group = "me.blzr.gda"
version = "0.1.0"

kotlin {
    jvmToolchain(21)
}

repositories {
    mavenCentral()
    // The Tooling API is not on Maven Central; take only it from Gradle's repository.
    exclusiveContent {
        forRepository {
            maven("https://repo.gradle.org/gradle/libs-releases")
        }
        filter {
            includeModule("org.gradle", "gradle-tooling-api")
        }
    }
}

dependencies {
    implementation("com.github.ajalt.clikt:clikt-core:5.2.1")
    implementation("org.gradle:gradle-tooling-api:9.9.4")
    implementation("org.ow2.asm:asm:9.10.1")
    implementation("org.ow2.asm:asm-analysis:9.10.1")

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    applicationName = "gda"
    mainClass = "me.blzr.gda.cli.MainKt"
}

// The build's own commit, for a report's reproduction section (RS2, D187): a rerun names the gda that made it.
val gdaVersion = tasks.register("gdaVersion") {
    val out = layout.buildDirectory.dir("generated/version")
    val number = project.version.toString()
    val commit = providers.exec { commandLine("git", "rev-parse", "HEAD"); isIgnoreExitValue = true }.standardOutput.asText.map { it.trim() }
    val dirty = providers.exec { commandLine("git", "status", "--porcelain", "--untracked-files=no"); isIgnoreExitValue = true }
        .standardOutput.asText.map { it.isNotBlank() }
    inputs.property("version", number)
    inputs.property("commit", commit)
    inputs.property("dirty", dirty)
    outputs.dir(out)
    doLast {
        val file = out.get().file("me/blzr/gda/version.properties").asFile
        file.parentFile.mkdirs()
        file.writeText("version=$number\ncommit=${commit.get()}\ndirty=${dirty.get()}\n")
    }
}
sourceSets.main { resources.srcDir(gdaVersion) }
// The settings' reference, so a report names the decisions behind each key (D188).
tasks.processResources { from("docs/RUN-CONFIGURATION.md") { into("me/blzr/gda") } }

// The license travels with the release zip (Apache License 2.0 requires it with every copy).
distributions {
    main {
        contents {
            from("LICENSE")
        }
    }
}

tasks.test {
    useJUnitPlatform {
        excludeTags("experiment")
    }
}

// Research experiments (.claude/specs/60-research): slow, print their results, assert nothing.
tasks.register<Test>("experiment") {
    description = "Runs the research experiments."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeTags("experiment")
    }
    testLogging.showStandardStreams = true
    outputs.upToDateWhen { false }
}
