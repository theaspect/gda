package me.blzr.gda.model

import java.io.File

/** The resolved dependency graphs of every project in a Gradle build. */
data class BuildModel(
    val rootName: String,
    val projects: List<ProjectInfo>,
)

/**
 * One Gradle project (`:`, `:app`, ...) and its resolvable configurations.
 *
 * [failures] maps each configuration that failed to resolve to the error message. [classesDirs] are the main source
 * set's class output directories, empty for a project without a java plugin; they may not exist until compiled.
 */
data class ProjectInfo(
    val path: String,
    val configurations: List<ConfigurationGraph>,
    val failures: Map<String, String>,
    val classesDirs: List<File> = emptyList(),
    /** The test source set's class output directories, likewise. */
    val testClassesDirs: List<File> = emptyList(),
    /** compileClasspath's external jars by component id (`module:g:a:v`), when asked for. */
    val artifacts: Map<String, File> = emptyMap(),
    /** Declared annotation processors (`kapt`, `annotationProcessor`) as `group:name`, when asked for. */
    val processors: Set<String> = emptySet(),
    /** Whether the project applies the application or war plugin, or Grails: an application that ships. */
    val deployable: Boolean = false,
    /** A deployable project's runtimeClasspath external jars by component id, when asked for (L1). */
    val runtimeArtifacts: Map<String, File> = emptyMap(),
    /** The testFixtures source set's class output directories (java-test-fixtures), likewise (Q4). */
    val testFixturesClassesDirs: List<File> = emptyList(),
)

/**
 * The resolution result of one configuration, such as `compileClasspath`.
 *
 * [direct] holds the declared dependencies. [edges] maps every resolved component to the components it depends on,
 * so the graph keeps its full transitive depth and any cycles.
 */
data class ConfigurationGraph(
    val name: String,
    val direct: List<Component>,
    val edges: Map<Component, List<Component>>,
) {
    /** Every component reachable from [direct], each once. */
    val all: Set<Component> get() = edges.keys + direct
}

/** A node in a resolution graph: an external module or another project of the same build. */
sealed interface Component {
    data class External(val group: String, val name: String, val version: String) : Component {
        override fun toString() = "$group:$name:$version"
    }

    data class Project(val path: String) : Component {
        override fun toString() = "project $path"
    }
}
