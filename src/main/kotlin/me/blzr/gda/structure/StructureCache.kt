package me.blzr.gda.structure

import me.blzr.gda.model.ProjectInfo
import java.io.File

/**
 * The projects and bytecode a structure run read, saved so the next run skips Gradle and ASM: the classes rarely
 * change between experiments. Kept under gda's own directory, never in the target project (R002).
 *
 * One tab-separated record per line: `P path classesDirs` (`|`-separated), `C path class`,
 * `R path fromClass fromMember toClass toMember kind generated count`.
 */
object StructureCache {
    val directory = File(System.getProperty("user.home"), ".gda/cache")

    /** The cache file for [projectDir] read with [include]. */
    fun fileFor(projectDir: File, include: String?): File {
        val name = projectDir.absoluteFile.normalize().path.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_')
        val suffix = include?.replace(Regex("[^A-Za-z0-9]+"), "_")?.trim('_') ?: "all"
        return File(directory, "$name--$suffix.tsv")
    }

    fun save(file: File, projects: List<ProjectInfo>, bytecode: Map<String, Bytecode>) {
        file.parentFile.mkdirs()
        file.bufferedWriter().use { out ->
            for (project in projects) {
                out.appendLine("P\t${project.path}\t${project.classesDirs.joinToString("|") { it.path }}")
                val read = bytecode[project.path] ?: continue
                for (cls in read.classes) out.appendLine("C\t${project.path}\t$cls")
                for (r in read.references) {
                    out.appendLine("R\t${project.path}\t${r.fromClass}\t${r.fromMember}\t${r.toClass}\t${r.toMember}\t${r.kind}\t${r.generated}\t${r.count}")
                }
            }
        }
    }

    fun load(file: File): Pair<List<ProjectInfo>, Map<String, Bytecode>> {
        val projects = mutableListOf<ProjectInfo>()
        val classes = mutableMapOf<String, MutableSet<String>>()
        val references = mutableMapOf<String, MutableList<Reference>>()
        file.bufferedReader().useLines { lines ->
            for (line in lines) {
                val f = line.split('\t')
                when (f[0]) {
                    "P" -> projects += ProjectInfo(f[1], emptyList(), emptyMap(),
                        f[2].split('|').filter { it.isNotEmpty() }.map(::File))
                    "C" -> classes.getOrPut(f[1]) { mutableSetOf() } += f[2]
                    "R" -> references.getOrPut(f[1]) { mutableListOf() } +=
                        Reference(f[2], f[3], f[4], f[5], ReferenceKind.valueOf(f[6]), f[7].toBoolean(), f[8].toInt())
                    else -> error("Unexpected record in $file: $line")
                }
            }
        }
        val bytecode = projects.associate { project ->
            project.path to Bytecode(classes[project.path].orEmpty(), references[project.path].orEmpty())
        }
        return projects to bytecode
    }
}
