package me.blzr.gda.extractor

import me.blzr.gda.model.BuildModel
import me.blzr.gda.model.Component
import me.blzr.gda.model.ConfigurationGraph
import me.blzr.gda.model.ProjectInfo
import org.gradle.tooling.BuildAction
import org.gradle.tooling.BuildController
import org.gradle.tooling.GradleConnector
import java.io.File
import java.io.Serializable

/**
 * Extracts the resolved dependency graphs of a Gradle build through the Tooling API.
 *
 * It injects `gda-init.gradle` as an init script and does not change any file of the target project. The build runs
 * with the target's own Gradle wrapper, and runs the target's build scripts: only analyze projects you trust.
 */
class DependencyExtractor {
    /**
     * [configurations] limits extraction to these configuration names; empty means all resolvable ones. [artifacts]
     * also reports each project's compileClasspath jars and declared annotation processors (D046).
     */
    fun extract(projectDir: File, configurations: List<String> = emptyList(), artifacts: Boolean = false): BuildModel {
        require(projectDir.isDirectory) { "Not a directory: $projectDir" }
        val invalid = configurations.filterNot { it.matches(CONFIGURATION_NAME) }
        require(invalid.isEmpty()) { "Invalid configuration names: $invalid" }

        val initScript = writeInitScript()
        try {
            val raw = GradleConnector.newConnector()
                .forProjectDirectory(projectDir)
                .connect()
                .use { connection ->
                    connection.action(ExtractionAction())
                        .withArguments(
                            "--init-script", initScript.absolutePath,
                            "-Pgda.configurations=${configurations.joinToString(",")}",
                            "-Pgda.artifacts=$artifacts",
                        )
                        .run()
                }
            return parseBuild(raw)
        } finally {
            initScript.delete()
        }
    }

    /**
     * Compiles the main classes of [projectPaths] by running their `classes` tasks (and `testClasses` with [tests]),
     * so their bytecode can be read. Up-to-date projects cost only Gradle's up-to-date check. This runs the target's
     * build: trust it.
     */
    fun compile(projectDir: File, projectPaths: Collection<String>, tests: Boolean = false) {
        require(projectDir.isDirectory) { "Not a directory: $projectDir" }
        if (projectPaths.isEmpty()) return
        val names = if (tests) listOf("classes", "testClasses") else listOf("classes")
        val tasks = projectPaths.flatMap { path -> names.map { if (path == ":") ":$it" else "$path:$it" } }
        GradleConnector.newConnector()
            .forProjectDirectory(projectDir)
            .connect()
            // --continue compiles every project it can even when one fails, so one broken project doesn't stop a run.
            .use { connection -> connection.newBuild().forTasks(*tasks.toTypedArray()).withArguments("--continue").run() }
    }

    private fun writeInitScript(): File {
        val text = javaClass.getResource("gda-init.gradle")?.readText()
            ?: error("gda-init.gradle is missing from the classpath")
        // The .gradle extension makes Gradle read it as a Groovy script.
        return File.createTempFile("gda-init", ".gradle").apply {
            deleteOnExit()
            writeText(text)
        }
    }

    private companion object {
        val CONFIGURATION_NAME = Regex("[A-Za-z0-9_.-]+")
    }
}

/**
 * Runs inside the Gradle daemon: asks every project for the model `gda-init.gradle` registers.
 *
 * Serializable because the Tooling API sends it to the daemon; it returns JDK types only, which cross back as they are.
 */
private class ExtractionAction : BuildAction<Map<String, Any?>>, Serializable {
    override fun execute(controller: BuildController): Map<String, Any?> {
        val build = controller.buildModel
        val projects = build.projects.associate { project ->
            project.path to controller.getModel(project, Map::class.java)
        }
        return mapOf("rootName" to build.rootProject.name, "projects" to projects)
    }

    private companion object {
        private const val serialVersionUID = 1L
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Parsing the raw maps into the typed model. The shapes are documented in gda-init.gradle.
// ---------------------------------------------------------------------------------------------------------------------

private fun parseBuild(raw: Map<String, Any?>): BuildModel {
    val projects = raw.mapOf("projects").map { (path, project) -> parseProject(path, project.asMap()) }
    return BuildModel(
        rootName = raw["rootName"] as String,
        projects = projects.sortedBy { it.path },
    )
}

private fun parseProject(path: String, raw: Map<String, Any?>): ProjectInfo {
    val configurations = raw.mapOf("configurations").map { (name, graph) -> parseGraph(name, graph.asMap()) }
    val failures = raw.mapOf("failures").mapValues { (_, message) -> message as String }
    val classesDirs = (raw["classesDirs"] as List<*>? ?: emptyList<Any>()).map { File(it as String) }
    val testClassesDirs = (raw["testClassesDirs"] as List<*>? ?: emptyList<Any>()).map { File(it as String) }
    val testFixturesClassesDirs = (raw["testFixturesClassesDirs"] as List<*>? ?: emptyList<Any>()).map { File(it as String) }
    val artifacts = (raw["artifacts"] as Map<*, *>? ?: emptyMap<Any, Any>()).entries
        .associate { (id, file) -> id as String to File(file as String) }
    val processors = (raw["processors"] as List<*>? ?: emptyList<Any>()).map { it as String }.toSet()
    val deployable = raw["deployable"] as Boolean? ?: false
    val runtimeArtifacts = (raw["runtimeArtifacts"] as Map<*, *>? ?: emptyMap<Any, Any>()).entries
        .associate { (id, file) -> id as String to File(file as String) }
    return ProjectInfo(path, configurations.sortedBy { it.name }, failures, classesDirs, testClassesDirs, artifacts, processors, deployable, runtimeArtifacts, testFixturesClassesDirs)
}

private fun parseGraph(name: String, raw: Map<String, Any?>): ConfigurationGraph {
    val direct = (raw["direct"] as List<*>).map { parseComponent(it as String) }
    val edges = raw.mapOf("edges").entries.associate { (id, children) ->
        parseComponent(id) to (children as List<*>).map { parseComponent(it as String) }
    }
    return ConfigurationGraph(name, direct, edges)
}

private fun parseComponent(id: String): Component {
    if (id.startsWith("project:")) return Component.Project(id.removePrefix("project:"))

    val parts = id.removePrefix("module:").split(":", limit = 3)
    require(id.startsWith("module:") && parts.size == 3) { "Unexpected component id: $id" }
    return Component.External(group = parts[0], name = parts[1], version = parts[2])
}

private fun Any?.asMap(): Map<String, Any?> {
    require(this is Map<*, *>) { "Expected a map, got: $this" }
    return entries.associate { (key, value) -> key as String to value }
}

private fun Map<String, Any?>.mapOf(key: String): Map<String, Any?> = this[key].asMap()
