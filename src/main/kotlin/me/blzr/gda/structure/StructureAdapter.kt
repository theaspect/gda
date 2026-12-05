package me.blzr.gda.structure

import me.blzr.gda.model.BuildModel
import me.blzr.gda.model.Component
import me.blzr.gda.model.ProjectInfo
import me.blzr.gda.optimize.Constraint
import me.blzr.gda.optimize.Edge
import me.blzr.gda.optimize.ExposureUnit
import me.blzr.gda.optimize.Group
import me.blzr.gda.optimize.Level
import me.blzr.gda.optimize.Member
import me.blzr.gda.optimize.Problem

/** How deep the optimizer looks (D037): modules only, or packages inside modules too. Atoms are classes either way. */
enum class Depth { MODULE, PACKAGE }

/** A [problem] built from a real build, with the facts needed to report on it. */
data class Structure(
    val problem: Problem,
    val modules: List<String>,
    val references: Int,
)

/**
 * Turns a Gradle build and its bytecode into an optimizer [Problem] (R014). Atoms are the top-level classes of the
 * selected projects; groups are packages (at [Depth.PACKAGE]), modules (Gradle projects) and the root; edges are the
 * references between those classes, weighted by their count. References to classes outside the selected projects are
 * dropped for now (Q24). The module graph must stay acyclic, as Gradle requires.
 */
object StructureAdapter {
    const val ROOT = "<root>"

    /**
     * [include] keeps one project and the projects it depends on through `compileClasspath`; null keeps every project.
     * [frozen] projects (vendor or generated code) keep their classes in place, and nothing moves into them.
     */
    fun selectProjects(build: BuildModel, include: String?): List<ProjectInfo> {
        if (include == null) return build.projects
        val root = requireNotNull(build.projects.find { it.path == include }) { "No project $include" }
        val graph = root.configurations.find { it.name == "compileClasspath" }
        val reached = graph?.all.orEmpty().filterIsInstance<Component.Project>().map { it.path }.toSet()
        return build.projects.filter { it.path == include || it.path in reached }
    }

    /** [skipGenerated] drops the references of classes generated for others (Micronaut's wrappers), not lambdas. */
    fun problem(
        projects: List<ProjectInfo>,
        bytecode: Map<String, Bytecode>,
        depth: Depth,
        frozen: Set<String>,
        skipGenerated: Boolean = true,
        pinned: Set<String> = emptySet(),
    ): Structure {
        val unknown = frozen - projects.map { it.path }.toSet()
        require(unknown.isEmpty()) { "Frozen projects not among the selected ones: $unknown" }
        val known = bytecode.values.flatMap { it.classes }.toSet()
        require(pinned.all { it in known }) { "Pinned classes not found: ${pinned - known}" }

        val atoms = linkedMapOf<String, String>()
        val groups = mutableListOf<Group>()
        val levels = mutableListOf(Level("class", ExposureUnit.MEMBER))
        if (depth == Depth.PACKAGE) levels += Level("package", ExposureUnit.ATOM)
        levels += Level("module", ExposureUnit.ATOM)
        levels += Level("project", ExposureUnit.ATOM)
        val moduleLevel = levels.indexOfFirst { it.name == "module" }
        groups += Group(ROOT, levels.lastIndex, null)

        for (project in projects) {
            groups += Group(project.path, moduleLevel, ROOT)
            for (cls in bytecode[project.path]?.classes.orEmpty().sorted()) {
                if (cls in atoms) continue // a class in two projects: the first one wins
                atoms[cls] = when (depth) {
                    Depth.MODULE -> project.path
                    Depth.PACKAGE -> packageGroup(project.path, cls).also { id ->
                        if (groups.none { it.id == id }) groups += Group(id, 1, project.path)
                    }
                }
            }
        }

        val weights = mutableMapOf<Pair<Member, Member>, Int>()
        for (reference in bytecode.values.flatMap { it.references }) {
            if (reference.fromClass !in atoms || reference.toClass !in atoms) continue
            if (reference.fromClass == reference.toClass) continue
            if (skipGenerated && reference.generated) continue
            val key = Member(reference.fromClass, reference.fromMember) to Member(reference.toClass, reference.toMember)
            weights.merge(key, reference.count, Int::plus)
        }
        val edges = weights.map { (members, weight) -> Edge(members.first, members.second, weight) }

        val constraints = buildList {
            add(Constraint.AcyclicAt(moduleLevel))
            // Freezing a module covers its packages and classes.
            if (frozen.isNotEmpty()) add(Constraint.Frozen(frozen))
            if (pinned.isNotEmpty()) add(Constraint.Pinned(pinned.filter { it in atoms }.toSet()))
        }
        val problem = Problem(levels, groups, atoms, edges, constraints)
        return Structure(problem, projects.map { it.path }, edges.sumOf { it.weight })
    }

    /** The package group of [cls] in [project]: the same package name in two projects is two groups. */
    fun packageGroup(project: String, cls: String) = "$project/${cls.substringBeforeLast('.', "<default>")}"
}
