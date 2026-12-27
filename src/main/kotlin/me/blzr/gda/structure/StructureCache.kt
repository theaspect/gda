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
 * (a project it depends on through `compileClasspath`, transitively), `Q path processor` (a declared annotation
 * processor), `J path library` (on its compileClasspath), `W path` (the project deploys), `U path class count`
 * (its tests use a class), `S path class shape` (interface, enum, data, abstract), `O path class source` (its
 * source file), `XP path fromClass toClass exposure` (a reference in the API, M8 b), `CB path class bytes` (its class files' size, D201), `Z path` (the project has tests), and for the external libraries (D046): `L library size`, `X class library` (only classes the projects
 * refer to), `G library dependency`. A file of another version is stale: [isCurrent] says so.
 */
object StructureCache {
    /** Raised whenever the records change, so an older cache is read again instead of misread. */
    const val VERSION = 37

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
    /** The external libraries: classes in each, which library holds each referenced class, what each depends on. */
    data class LibraryData(
        val size: Map<String, Int> = emptyMap(),
        val classArtifact: Map<String, String> = emptyMap(),
        val dependsOn: Map<String, Set<String>> = emptyMap(),
    )

    data class Read(
        val projects: List<ProjectInfo>,
        val bytecode: Map<String, Bytecode>,
        val dependsOn: Map<String, Set<String>>,
        val libraries: LibraryData = LibraryData(),
        /** Per project: the classes its tests use, and how often. */
        val testUses: Map<String, Map<String, Int>> = emptyMap(),
        /** Projects with test classes. */
        val testProjects: Set<String> = emptySet(),
        /** Per project: its tests' member-level references to build classes, for a split's scope (M1). */
        val testReferences: Map<String, List<SplitScope.TestReference>> = emptyMap(),
        /** Per project: its test classes' call idioms into the target's classes (F5). */
        val testIdioms: Map<String, List<CallIdioms.Idioms>> = emptyMap(),
        /** Per project: which of its test classes are test fixtures (`testFixtures`), shared with other projects' tests (Q4). */
        val testFixtures: Map<String, Set<String>> = emptyMap(),
        /** Python only, never cached (a Python project is read each run): file → function → its statements (PY21). */
        val statements: Map<String, Map<String, List<SplitPhase.Statement>>> = emptyMap(),
    ) {
        /** The projects outside [include] and what it depends on; empty without an [include]. */
        fun outOfScope(include: String?): Set<String> {
            if (include == null) return emptySet()
            require(projects.any { it.path == include }) { "No project $include" }
            return projects.map { it.path }.toSet() - dependsOn[include].orEmpty() - include
        }
    }

    private fun encode(i: CallIdioms.Idioms) =
        "${i.cls}\t${i.calls.entries.joinToString(";") { "${it.key}=${it.value}" }}\t${i.runs.entries.joinToString(";") { "${it.key}=${it.value}" }}"

    private fun decode(f: List<String>) = CallIdioms.Idioms(
        f[2],
        f[3].split(';').filter { it.isNotEmpty() }.associate { it.substringBeforeLast('=') to it.substringAfterLast('=').toInt() },
        f[4].split(';').filter { it.isNotEmpty() }.associate { it.substringBeforeLast('=') to it.substringAfterLast('=').toInt() },
    )

    fun save(file: File, read: Read) {
        val (projects, bytecode, dependsOn) = read
        val testUses = read.testUses
        val testProjects = read.testProjects
        val testReferences = read.testReferences
        val testIdioms = read.testIdioms
        val testFixtures = read.testFixtures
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
                for ((cls, shape) in read.shapes) for (kind in shape) out.appendLine("S\t$path\t$cls\t$kind")
                for ((cls, source) in read.sources) out.appendLine("O\t$path\t$cls\t$source")
                for ((cls, names) in read.members) for (name in names) out.appendLine("N\t$path\t$cls\t$name")
                for (f in read.flows) out.appendLine("F\t$path\t${f.fromClass}\t${f.fromMember}\t${f.toClass}\t${f.toMember}\t${f.argument}\t${f.type}\t${f.origin.encode()}")
                for ((key, params) in read.parameters) out.appendLine("H\t$path\t$key\t${params.joinToString(";")}")
                for (enum in read.enums) out.appendLine("E\t$path\t$enum")
                for ((enum, constants) in read.enumConstants) out.appendLine("EK\t$path\t$enum\t${constants.joinToString(",")}")
                for (c in read.classShapes) out.appendLine("CS\t$path\t${c.cls}\t${c.supertypes.joinToString(";")}\t${c.fields}\t${c.methods}\t${c.instructions}\t${c.statics}\t${c.noArgs}")
                for ((pair, level) in read.exposures) out.appendLine("XP\t$path\t${pair.first}\t${pair.second}\t$level")
                for ((cls, size) in read.classBytes) out.appendLine("CB\t$path\t$cls\t$size")
                for ((root, subs) in read.sealed) out.appendLine("SL\t$path\t$root\t${subs.joinToString(",")}")
                for (c in read.fields) out.appendLine("FD\t$path\t${c.cls}\t${c.supertypes.joinToString(";")}\t${c.fields.joinToString(";") { "${it.first}:${it.second}" }}")
                for (z in read.sizes) out.appendLine("B\t$path\t${z.cls}\t${z.methods}\t${z.instructions}\t${z.extends}")
                for (m in read.middleMen) out.appendLine("I\t$path\t${m.cls}\t${m.methods}\t${m.implements}\t${m.forwarding.entries.joinToString(";") { "${it.key}=${it.value}" }}")
                for (s in read.switches) out.appendLine("Y\t$path\t${s.cls}\t${s.member}\t${s.enum}\t${s.kind}\t${s.cases.joinToString(",")}")
                for (project in dependsOn[path].orEmpty()) out.appendLine("D\t$path\t$project")
                for (processor in project.processors) out.appendLine("Q\t$path\t$processor")
                for (library in project.artifacts.keys) out.appendLine("J\t$path\t$library")
                if (project.deployable) out.appendLine("W\t$path")
                for ((id, file) in project.runtimeArtifacts) out.appendLine("RA\t$path\t$id\t${file.path}")
                if (path in testProjects) out.appendLine("Z\t$path")
                for ((cls, count) in testUses[path].orEmpty()) out.appendLine("U\t$path\t$cls\t$count")
                for (i in testIdioms[path].orEmpty()) out.appendLine("TI\t$path\t${encode(i)}")
                for (c in bytecode[path]?.catalogue.orEmpty()) {
                    out.appendLine("CA\t$path\t${c.cls}\t${c.chains.entries.joinToString("|") { "${it.key}=${it.value}" }}\t${c.bodies.entries.joinToString("|") { "${it.key}=${it.value}" }}")
                }
                for (i in bytecode[path]?.idioms.orEmpty()) out.appendLine("CI\t$path\t${encode(i)}")
                for (t in testReferences[path].orEmpty()) out.appendLine("T\t$path\t${t.testClass}\t${t.toClass}\t${t.toMember}\t${t.count}")
                for (f in testFixtures[path].orEmpty()) out.appendLine("TF\t$path\t$f")
            }
            for ((library, size) in read.libraries.size) out.appendLine("L\t$library\t$size")
            for ((cls, library) in read.libraries.classArtifact) out.appendLine("X\t$cls\t$library")
            for ((library, deps) in read.libraries.dependsOn) for (dep in deps) out.appendLine("G\t$library\t$dep")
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
        val shapes = mutableMapOf<String, MutableMap<String, MutableSet<String>>>()
        val sources = mutableMapOf<String, MutableMap<String, String>>()
        val members = mutableMapOf<String, MutableMap<String, MutableSet<String>>>()
        val flows = mutableMapOf<String, MutableList<ValueFlow.Flow>>()
        val parameters = mutableMapOf<String, MutableMap<String, List<String>>>()
        val enums = mutableMapOf<String, MutableSet<String>>()
        val enumConstants = mutableMapOf<String, MutableMap<String, List<String>>>()
        val sealed = mutableMapOf<String, MutableMap<String, List<String>>>()
        val classShapes = mutableMapOf<String, MutableList<VariantShapes.ClassShape>>()
        val exposures = mutableMapOf<String, MutableMap<Pair<String, String>, Exposure>>()
        val classBytes = mutableMapOf<String, MutableMap<String, Long>>()
        val switches = mutableMapOf<String, MutableList<RepeatedSwitches.Site>>()
        val middleMen = mutableMapOf<String, MutableList<MiddleMen.Shape>>()
        val sizes = mutableMapOf<String, MutableList<InlineClasses.Size>>()
        val fields = mutableMapOf<String, MutableList<AlikeClasses.Fields>>()
        val testProjects = mutableSetOf<String>()
        val dependsOn = mutableMapOf<String, MutableSet<String>>()
        val processors = mutableMapOf<String, MutableSet<String>>()
        val classpaths = mutableMapOf<String, MutableSet<String>>()
        val deployables = mutableSetOf<String>()
        val runtimeArtifacts = mutableMapOf<String, MutableMap<String, File>>()
        val testUses = mutableMapOf<String, MutableMap<String, Int>>()
        val testReferences = mutableMapOf<String, MutableList<SplitScope.TestReference>>()
        val testFixtures = mutableMapOf<String, MutableSet<String>>()
        val testIdioms = mutableMapOf<String, MutableList<CallIdioms.Idioms>>()
        val idioms = mutableMapOf<String, MutableList<CallIdioms.Idioms>>()
        val catalogue = mutableMapOf<String, MutableList<Catalogue.Read>>()
        val librarySize = mutableMapOf<String, Int>()
        val classArtifact = mutableMapOf<String, String>()
        val libraryDeps = mutableMapOf<String, MutableSet<String>>()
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
                    "S" -> shapes.getOrPut(f[1]) { mutableMapOf() }.getOrPut(f[2]) { mutableSetOf() } += f[3]
                    "O" -> sources.getOrPut(f[1]) { mutableMapOf() }[f[2]] = f[3]
                    "N" -> members.getOrPut(f[1]) { mutableMapOf() }.getOrPut(f[2]) { mutableSetOf() } += f[3]
                    "F" -> flows.getOrPut(f[1]) { mutableListOf() } += ValueFlow.Flow(f[2], f[3], f[4], f[5], f[6].toInt(), f[7], ValueFlow.Origin.decode(f[8]))
                    "E" -> enums.getOrPut(f[1]) { mutableSetOf() } += f[2]
                    "CS" -> classShapes.getOrPut(f[1]) { mutableListOf() } += VariantShapes.ClassShape(f[2], f[3].split(';').filter { it.isNotEmpty() }, f[4].toInt(), f[5].toInt(), f[6].toInt(), f[7].toInt(), f[8].toBoolean())
                    "CB" -> classBytes.getOrPut(f[1]) { mutableMapOf() }[f[2]] = f[3].toLong()
                    "XP" -> exposures.getOrPut(f[1]) { mutableMapOf() }[f[2] to f[3]] = Exposure.valueOf(f[4])
                    "SL" -> sealed.getOrPut(f[1]) { mutableMapOf() }[f[2]] = f.getOrElse(3) { "" }.split(',').filter { it.isNotEmpty() }
                    "EK" -> enumConstants.getOrPut(f[1]) { mutableMapOf() }[f[2]] = f.getOrElse(3) { "" }.split(',').filter { it.isNotEmpty() }
                    "Y" -> switches.getOrPut(f[1]) { mutableListOf() } +=
                        RepeatedSwitches.Site(f[2], f[3], f[4], RepeatedSwitches.Kind.valueOf(f[5]), f[6].split(',').toSet())
                    "FD" -> fields.getOrPut(f[1]) { mutableListOf() } += AlikeClasses.Fields(
                        f[2], f[3].split(';').filter { it.isNotEmpty() },
                        f[4].split(';').filter { it.isNotEmpty() }.map { it.substringBefore(':') to it.substringAfter(':') },
                    )
                    "B" -> sizes.getOrPut(f[1]) { mutableListOf() } += InlineClasses.Size(f[2], f[3].toInt(), f[4].toInt(), f[5].toBoolean())
                    "I" -> middleMen.getOrPut(f[1]) { mutableListOf() } += MiddleMen.Shape(
                        f[2], f[3].toInt(), f[5].split(';').associate { it.substringBefore('=') to it.substringAfter('=').toInt() }, f[4].toBoolean(),
                    )
                    "H" -> parameters.getOrPut(f[1]) { mutableMapOf() }[f[2]] = f[3].split(';').filter { it.isNotEmpty() }
                    "Z" -> testProjects += f[1]
                    "D" -> dependsOn.getOrPut(f[1]) { mutableSetOf() } += f[2]
                    "Q" -> processors.getOrPut(f[1]) { mutableSetOf() } += f[2]
                    "J" -> classpaths.getOrPut(f[1]) { mutableSetOf() } += f[2]
                    "W" -> deployables += f[1]
                    "RA" -> runtimeArtifacts.getOrPut(f[1]) { mutableMapOf() }[f[2]] = File(f[3])
                    "U" -> testUses.getOrPut(f[1]) { mutableMapOf() }[f[2]] = f[3].toInt()
                    "TI" -> testIdioms.getOrPut(f[1]) { mutableListOf() } += decode(f)
                    "CA" -> catalogue.getOrPut(f[1]) { mutableListOf() } += Catalogue.Read(
                        f[2],
                        f[3].split('|').filter { it.isNotEmpty() }.associate { it.substringBeforeLast('=') to it.substringAfterLast('=').toInt() },
                        f[4].split('|').filter { it.isNotEmpty() }.associate { it.substringBeforeLast('=') to it.substringAfterLast('=') },
                    )
                    "CI" -> idioms.getOrPut(f[1]) { mutableListOf() } += decode(f)
                    "T" -> testReferences.getOrPut(f[1]) { mutableListOf() } += SplitScope.TestReference(f[2], f[3], f[4], f[5].toInt())
                    "TF" -> testFixtures.getOrPut(f[1]) { mutableSetOf() } += f[2]
                    "L" -> librarySize[f[1]] = f[2].toInt()
                    "X" -> classArtifact[f[1]] = f[2]
                    "G" -> libraryDeps.getOrPut(f[1]) { mutableSetOf() } += f[2]
                    else -> error("Unexpected record in $file: $line")
                }
            }
        }
        val bytecode = projects.associate { project ->
            val path = project.path
            path to Bytecode(
                classes[path].orEmpty(), references[path].orEmpty(), annotations[path].orEmpty(), mains[path].orEmpty(),
                holders[path].orEmpty(), shapes[path].orEmpty(), sources[path].orEmpty(), members[path].orEmpty(),
                flows[path].orEmpty(), parameters[path].orEmpty(), enums[path].orEmpty(), switches[path].orEmpty(),
                middleMen[path].orEmpty(), sizes[path].orEmpty(), fields[path].orEmpty(), idioms[path].orEmpty(), catalogue[path].orEmpty(),
                enumConstants[path].orEmpty(), sealed[path].orEmpty(), classShapes[path].orEmpty(), exposures[path].orEmpty(), classBytes[path].orEmpty(),
            )
        }
        val withProcessors = projects.map { project ->
            project.copy(
                processors = processors[project.path].orEmpty(),
                deployable = project.path in deployables,
                // Only the ids matter after reading; the files are not kept.
                artifacts = classpaths[project.path].orEmpty().associateWith { File("") },
                // Kept with their files: the report weighs them (L1).
                runtimeArtifacts = runtimeArtifacts[project.path].orEmpty(),
            )
        }
        return Read(withProcessors, bytecode, dependsOn, LibraryData(librarySize, classArtifact, libraryDeps), testUses, testProjects, testReferences, testIdioms, testFixtures)
    }
}
