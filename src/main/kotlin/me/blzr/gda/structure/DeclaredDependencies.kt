package me.blzr.gda.structure

import java.io.File

/**
 * Declared against used project dependencies (D083, the original `recommend` requirement). Declarations come from the
 * build files (`implementation(project(":x"))`, `api(project(":x"))`, the Groovy forms): the configuration says whether
 * a dependency is exported. Uses come from the main bytecode: a class of one project referring to a class of another.
 */
object DeclaredDependencies {
    private val KOTLIN = Regex("""\b(\w+)\s*\(\s*project\(\s*(?:path\s*=\s*)?["'](:[^"']+)["']\s*\)""")
    private val GROOVY = Regex("""\b(\w+)\s+project\(\s*(?:path\s*:\s*)?["'](:[^"']+)["']\s*\)""")

    /** Main-code configurations: a test or annotation-processor dependency isn't checked against main bytecode. */
    private val MAIN = setOf("api", "implementation", "compileOnly", "compileOnlyApi", "runtimeOnly")

    /** Per project, the projects its build file declares, with their configurations. */
    fun declared(projectDir: File, projects: Collection<String>): Map<String, Map<String, Set<String>>> =
        projects.associateWith { path ->
            val dir = if (path == ":") projectDir else File(projectDir, path.removePrefix(":").replace(':', '/'))
            val text = listOf("build.gradle.kts", "build.gradle").map { File(dir, it) }.filter { it.isFile }.joinToString("\n") { it.readText() }
            (KOTLIN.findAll(text) + GROOVY.findAll(text)).map { it.groupValues[1] to it.groupValues[2] }
                .filter { (configuration, _) -> configuration in MAIN }
                .groupBy({ it.second }, { it.first }).mapValues { it.value.toSet() }
        }

    /** Per project, the other projects its main classes refer to, with how many references. */
    fun used(bytecode: Map<String, Bytecode>): Map<String, Map<String, Int>> {
        val owners = bytecode.flatMap { (project, read) -> read.classes.map { it to project } }.groupBy({ it.first }, { it.second })
        return bytecode.mapValues { (project, read) ->
            val counts = HashMap<String, Int>()
            for (r in read.references) {
                if (r.generated) continue
                val targets = owners[r.toClass] ?: continue
                // A class name the project defines itself is its own; one defined in several others is ambiguous.
                if (project in targets || targets.size != 1) continue
                counts.merge(targets.single(), r.count, Int::plus)
            }
            counts
        }
    }

    data class Finding(val project: String, val dependency: String, val kind: String, val detail: String)

    /**
     * Declared but unused (a runtime-only or reflective use would show as unused: check before removing), used but
     * not declared (it arrives through another module's `api`: declare it, so removing that one doesn't break this).
     */
    fun compare(declared: Map<String, Map<String, Set<String>>>, used: Map<String, Map<String, Int>>): List<Finding> = buildList {
        for ((project, deps) in declared) {
            val uses = used[project].orEmpty()
            for ((dep, configurations) in deps) {
                if (dep !in uses && "runtimeOnly" !in configurations) add(Finding(project, dep, "declared, unused", configurations.sorted().joinToString()))
            }
            for ((dep, count) in uses) if (dep !in deps) add(Finding(project, dep, "used, not declared", "$count references"))
        }
    }.sortedWith(compareBy({ it.kind }, { it.project }, { it.dependency }))

    fun section(findings: List<Finding>): String = buildString {
        if (findings.isEmpty()) return ""
        appendLine("## Declared and used project dependencies")
        appendLine()
        appendLine(
            "From the build files and the main bytecode (D083). *Declared, unused*: no main class refers to the module (a " +
                "runtime-only, reflective or resource use wouldn't show: check before removing). *Used, not declared*: it " +
                "arrives through another module's `api`; declare it, so removing that one doesn't break this.",
        )
        appendLine()
        appendLine("| Project | Dependency | Finding | Detail |")
        appendLine("| --- | --- | --- | --- |")
        for (f in findings) appendLine("| ${f.project} | ${f.dependency} | ${f.kind} | ${f.detail} |")
        appendLine()
    }
}
