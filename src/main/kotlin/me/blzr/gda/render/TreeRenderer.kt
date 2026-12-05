package me.blzr.gda.render

import me.blzr.gda.model.BuildModel
import me.blzr.gda.model.Component
import me.blzr.gda.model.ProjectInfo

/**
 * Renders each project's dependencies as one tree, merged across its configurations (R005, R006).
 *
 * Each node is tagged with the configurations whose graph holds that parent -> child edge. A component whose subtree
 * this project's tree already printed is marked `(*)`; one already on the current path is marked `(cycle)`.
 */
class TreeRenderer(private val style: Style = Style.PLAIN) {
    fun render(build: BuildModel): String = build.projects.joinToString("\n") { render(it) }

    fun render(project: ProjectInfo): String = buildString {
        appendLine(style.project(project.path))
        val graph = MergedGraph(project)
        if (graph.roots.isEmpty()) {
            appendLine(style.dim("(no dependencies)"))
            return@buildString
        }
        val self = Component.Project(project.path)
        appendNodes(graph, graph.roots, prefix = "", path = setOf(self), expanded = mutableSetOf())
    }

    private fun StringBuilder.appendNodes(
        graph: MergedGraph,
        nodes: Map<Component, Set<String>>,
        prefix: String,
        path: Set<Component>,
        expanded: MutableSet<Component>,
    ) {
        for ((index, entry) in nodes.entries.withIndex()) {
            val (component, configurations) = entry
            val last = index == nodes.size - 1
            val children = graph.children[component].orEmpty()
            val marker = when {
                component in path -> " (cycle)"
                children.isNotEmpty() && component in expanded -> " (*)"
                else -> ""
            }

            val branch = if (last) "\\--- " else "+--- "
            val tags = "  [" + configurations.joinToString(", ") + "]"
            appendLine(prefix + branch + style.component(component) + style.dim(marker + tags))

            if (marker.isNotEmpty()) continue
            expanded += component
            val childPrefix = prefix + if (last) "     " else "|    "
            appendNodes(graph, children, childPrefix, path + component, expanded)
        }
    }
}

/**
 * A project's configuration graphs merged into one: each edge carries the (short) names of the configurations that
 * hold it. Order is first seen, configurations taken by name.
 */
private class MergedGraph(project: ProjectInfo) {
    val roots = LinkedHashMap<Component, MutableSet<String>>()
    val children = LinkedHashMap<Component, LinkedHashMap<Component, MutableSet<String>>>()

    init {
        for (graph in project.configurations) {
            val label = shortName(graph.name)
            for (component in graph.direct) {
                roots.getOrPut(component) { linkedSetOf() } += label
            }
            for ((parent, kids) in graph.edges) {
                val edges = children.getOrPut(parent) { LinkedHashMap() }
                for (kid in kids) {
                    edges.getOrPut(kid) { linkedSetOf() } += label
                }
            }
        }
    }
}

/** `compileClasspath` -> `compile`, `testRuntimeClasspath` -> `testRuntime`; other names stay as they are. */
internal fun shortName(configuration: String): String =
    configuration.removeSuffix("Classpath").ifEmpty { configuration }

/** Terminal styling: plain ANSI codes when [color] is on, the text as is otherwise. */
class Style(private val color: Boolean) {
    fun project(text: String) = paint(text, BOLD)

    fun component(component: Component) = when (component) {
        is Component.Project -> paint(component.toString(), CYAN)
        is Component.External -> component.toString()
    }

    fun dim(text: String) = paint(text, DIM)

    private fun paint(text: String, code: String): String {
        if (!color || text.isEmpty()) return text
        return "\u001B[${code}m$text\u001B[0m"
    }

    companion object {
        val PLAIN = Style(color = false)

        private const val BOLD = "1"
        private const val DIM = "2"
        private const val CYAN = "36"
    }
}
