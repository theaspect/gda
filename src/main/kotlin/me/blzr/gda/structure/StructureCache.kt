package me.blzr.gda.structure

import me.blzr.gda.model.ProjectInfo
import java.io.File

/**
 * The projects and bytecode a structure run read, saved so the next run skips Gradle and ASM: the classes rarely
 * change between experiments. Kept under gda's own directory, never in the target project (R002).
 *
 * One tab-separated record per line, after a `V version` header: `P path classesDirs` (`|`-separated),
 * `C path class`, `R path fromClass fromMember toClass toMember kind generated count`, `A path class annotation`,
 * `M path class` (a class with a `main` method), `K path class` (a class holding only constants), `D path project`
 * (a project it depends on through `compileClasspath`, transitively). A file of another version is stale:
 * [isCurrent] says so.
 */
object StructureCache {
    /** Raised whenever the records change, so an older cache is read again instead of misread. */
    const val VERSION = 4

    val directory = File(System.getProperty("user.home"), ".gda/cache")

    /** The cache file for [projectDir] read with [include]. */
    fun fileFor(projectDir: File, include: String?): File {
        val name = projectDir.absoluteFile.normalize().path.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_')
        val suffix = include?.replace(Regex("[^A-Za-z0-9]+"), "_")?.trim('_') ?: "all"
        return File(directory, "$name--$suffix.tsv")
    }

    /** Whether [file] exists and was written in this version's format. */
    fun isCurrent(file: File): Boolean =
        file.isFile && file.bufferedReader().use { it.readLine() } == "V\t$VERSION"

    /** Everything read from a build: its projects, their bytecode, and which projects each depends on. */
    data class Read(
        val projects: List<ProjectInfo>,
        val bytecode: Map<String, Bytecode>,
        val dependsOn: Map<String, Set<String>>,
    ) {
        /** The projects outside [include] and what it depends on; empty without an [include]. */
        fun outOfScope(include: String?): Set<String> {
            if (include == null) return emptySet()
            require(projects.any { it.path == include }) { "No project $include" }
            return projects.map { it.path }.toSet() - dependsOn[include].orEmpty() - include
        }
    }

    fun save(file: File, read: Read) {
        val (projects, bytecode, dependsOn) = read
        file.parentFile.mkdirs()
        file.bufferedWriter().use { out ->
            out.appendLine("V\t$VERSION")
            for (project in projects) {
                val path = project.path
                out.appendLine("P\t$path\t${project.classesDirs.joinToString("|") { it.path }}")
                val read = bytecode[path] ?: continue
                for (cls in read.classes) out.appendLine("C\t$path\t$cls")
                for (r in read.references) {
                    out.appendLine("R\t$path\t${r.fromClass}\t${r.fromMember}\t${r.toClass}\t${r.toMember}\t${r.kind}\t${r.generated}\t${r.count}")
                }
                for ((cls, names) in read.annotations) for (name in names) out.appendLine("A\t$path\t$cls\t$name")
                for (cls in read.mains) out.appendLine("M\t$path\t$cls")
                for (cls in read.constantHolders) out.appendLine("K\t$path\t$cls")
                for (project in dependsOn[path].orEmpty()) out.appendLine("D\t$path\t$project")
            }
        }
    }

    fun load(file: File): Read {
        require(isCurrent(file)) { "$file is not a version $VERSION cache" }
        val projects = mutableListOf<ProjectInfo>()
        val classes = mutableMapOf<String, MutableSet<String>>()
        val references = mutableMapOf<String, MutableList<Reference>>()
        val annotations = mutableMapOf<String, MutableMap<String, MutableSet<String>>>()
        val mains = mutableMapOf<String, MutableSet<String>>()
        val holders = mutableMapOf<String, MutableSet<String>>()
        val dependsOn = mutableMapOf<String, MutableSet<String>>()
        file.bufferedReader().useLines { lines ->
            for (line in lines) {
                val f = line.split('\t')
                when (f[0]) {
                    "V" -> continue
                    "P" -> projects += ProjectInfo(f[1], emptyList(), emptyMap(),
                        f[2].split('|').filter { it.isNotEmpty() }.map(::File))
                    "C" -> classes.getOrPut(f[1]) { mutableSetOf() } += f[2]
                    "R" -> references.getOrPut(f[1]) { mutableListOf() } +=
                        Reference(f[2], f[3], f[4], f[5], ReferenceKind.valueOf(f[6]), f[7].toBoolean(), f[8].toInt())
                    "A" -> annotations.getOrPut(f[1]) { mutableMapOf() }.getOrPut(f[2]) { mutableSetOf() } += f[3]
                    "M" -> mains.getOrPut(f[1]) { mutableSetOf() } += f[2]
                    "K" -> holders.getOrPut(f[1]) { mutableSetOf() } += f[2]
                    "D" -> dependsOn.getOrPut(f[1]) { mutableSetOf() } += f[2]
                    else -> error("Unexpected record in $file: $line")
                }
            }
        }
        val bytecode = projects.associate { project ->
            val path = project.path
            path to Bytecode(
                classes[path].orEmpty(), references[path].orEmpty(), annotations[path].orEmpty(), mains[path].orEmpty(),
                holders[path].orEmpty(),
            )
        }
        return Read(projects, bytecode, dependsOn)
    }
}
