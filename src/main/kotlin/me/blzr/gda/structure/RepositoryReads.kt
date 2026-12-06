package me.blzr.gda.structure

import me.blzr.gda.model.Component
import me.blzr.gda.model.ProjectInfo

/**
 * The team's other repositories, read with the target (D087): builds of their own, one importing some of the target's
 * modules as published artifacts. Their projects are named after the repository (`:api` of `other` is `other:api`)
 * and their source files likewise (`other:com/x/Foo.kt`), so nothing collides with the target's.
 */
object RepositoryReads {
    /**
     * The target's projects whose artifacts [project] resolves on its compile classpath: an artifact named like a
     * target project's last path segment, of [group] when given.
     */
    fun imports(project: ProjectInfo, target: List<String>, group: String?): Set<String> {
        val byName = target.filter { it != ":" }.associateBy { it.substringAfterLast(':') }
        val resolved = project.configurations.filter { it.name == "compileClasspath" }
            .flatMap { graph -> graph.all + graph.edges.values.flatten() }
            .filterIsInstance<Component.External>()
            .map { it.group to it.name }
        // A cached read keeps no graphs, only the jars' ids (`module:group:name:version`).
        val jars = project.artifacts.keys.mapNotNull { id -> id.split(':').takeIf { it.size >= 3 && it[0] == "module" }?.let { it[1] to it[2] } }
        return (resolved + jars).filter { (g, _) -> group == null || g == group }.mapNotNull { (_, name) -> byName[name] }.toSet()
    }

    /** [read] of repository [name], renamed; each project depends on the target's projects it imports too. */
    fun prefixed(name: String, read: StructureCache.Read, target: List<String>, group: String?): StructureCache.Read {
        fun path(project: String) = name + project
        val imports = read.projects.associate { it.path to imports(it, target, group) }
        return StructureCache.Read(
            projects = read.projects.map { it.copy(path = path(it.path)) },
            bytecode = read.bytecode.entries.associate { (project, code) ->
                path(project) to code.copy(sources = code.sources.mapValues { "$name:${it.value}" })
            },
            dependsOn = read.dependsOn.entries.associate { (project, deps) ->
                path(project) to deps.map(::path).toSet() + imports[project].orEmpty()
            },
            libraries = read.libraries,
            testUses = read.testUses.mapKeys { path(it.key) },
            testProjects = read.testProjects.map(::path).toSet(),
            testReferences = read.testReferences.mapKeys { path(it.key) },
        )
    }

    /** The target's modules [read] (prefixed) imports. */
    fun importedBy(read: StructureCache.Read, target: List<String>): Set<String> =
        read.dependsOn.values.flatten().filter { it in target }.toSet()

    /**
     * The target's read with the others'. A class one of the builds compiles is not a library class, though another
     * build gets it from a jar: the target's published modules are its own projects here.
     */
    fun merge(target: StructureCache.Read, others: List<StructureCache.Read>): StructureCache.Read {
        if (others.isEmpty()) return target
        val all = listOf(target) + others
        val built = all.flatMapTo(HashSet()) { read -> read.bytecode.values.flatMap { it.classes } }
        return StructureCache.Read(
            projects = all.flatMap { it.projects },
            bytecode = all.fold(emptyMap()) { merged, read -> merged + read.bytecode },
            dependsOn = all.fold(emptyMap()) { merged, read -> merged + read.dependsOn },
            libraries = StructureCache.LibraryData(
                size = all.fold(emptyMap()) { merged, read -> merged + read.libraries.size },
                classArtifact = all.fold(emptyMap<String, String>()) { merged, read -> merged + read.libraries.classArtifact }
                    .filterKeys { it !in built },
                dependsOn = all.fold(emptyMap()) { merged, read -> merged + read.libraries.dependsOn },
            ),
            testUses = all.fold(emptyMap()) { merged, read -> merged + read.testUses },
            testProjects = all.flatMapTo(HashSet()) { it.testProjects },
            testReferences = all.fold(emptyMap()) { merged, read -> merged + read.testReferences },
        )
    }
}
