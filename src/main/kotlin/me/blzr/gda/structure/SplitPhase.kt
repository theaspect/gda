package me.blzr.gda.structure

/**
 * PY21: a function to split by its statements (Split Phase, https://refactoring.com/catalog/splitPhase.html). A part
 * split off by an upward import (D159) moves whole; when only some of its function's statements use that import and
 * the others use the file's own members that stay, the change is a split of the function: the statements using the
 * import go beside the module it reaches, the rest stays with the members it uses. R122's assessment: a data folder's
 * summary read its folder's facts and the model catalog; only the models list should leave the store.
 */
object SplitPhase {
    /** A top-level function's body statement: its lines, the project's files it reaches, the file's own names it reads. */
    data class Statement(val line: Int, val end: Int, val targets: Set<String>, val own: Set<String>)

    /** In [file], [function]'s statements at [upLines] reach [module] (a layer up); those at [otherLines] read [stays]. */
    data class Phase(val file: String, val function: String, val module: String, val upLines: List<IntRange>, val otherLines: List<IntRange>, val stays: Set<String>)

    /**
     * For each import split ([ImportSplits.find]), its parts' functions whose statements divide so. [statements]: file →
     * function → its body statements; [moduleOf]: a file's module.
     */
    fun find(
        splits: Map<String, ImportSplits.Split>,
        statements: Map<String, Map<String, List<Statement>>>,
        moduleOf: (String) -> String?,
    ): List<Phase> = splits.flatMap { (file, split) ->
        split.groups.drop(1).zip(split.to).flatMap { (part, module) ->
            val left = split.groups.first()
            part.mapNotNull { function ->
                val body = statements[file]?.get(function) ?: return@mapNotNull null
                val (up, other) = body.partition { s -> s.targets.any { moduleOf(it) == module } }
                val functions = statements[file].orEmpty()
                val stays = other.flatMap { it.own }.filter { it !in part && (it in left || it !in functions) }.toSet()
                if (up.isEmpty() || other.isEmpty() || stays.isEmpty()) null
                else Phase(file, function, module, up.map { it.line..it.end }, other.map { it.line..it.end }, stays)
            }
        }
    }

    fun lines(ranges: List<IntRange>): String = ranges.joinToString(", ") { if (it.first == it.last) "${it.first}" else "${it.first}-${it.last}" }

    /** The line for a move of [atoms]: the phases of the functions its parts hold. */
    fun line(phases: List<Phase>, atoms: Collection<String>): String? {
        val files = atoms.map { StructureAdapter.classOf(it) }.toSet()
        val mine = phases.filter { it.file in files }
        if (mine.isEmpty()) return null
        return mine.joinToString(" ") { p ->
            "Split Phase (PY21): in `${p.function}`, only lines ${lines(p.upLines)} use ${p.module}; lines ${lines(p.otherLines)} read the file's " +
                "${p.stays.sorted().joinToString { "`$it`" }}, which stay: split the function and move only those lines (https://refactoring.com/catalog/splitPhase.html)."
        }
    }

    fun section(phases: List<Phase>): String = buildString {
        if (phases.isEmpty()) return ""
        appendLine("## Functions to split by their statements")
        appendLine()
        appendLine(
            "A function split off for its one upward import (D159) whose other statements read the file's own members (PY21): " +
                "the change is a split of the function, the statements using the import beside the module it reaches " +
                "([Split Phase](https://refactoring.com/catalog/splitPhase.html)), whether or not a move takes the part.",
        )
        appendLine()
        appendLine("| File | Function | Reaches | Lines using it | Other lines | They read |")
        appendLine("| --- | --- | --- | --- | --- | --- |")
        for (p in phases.sortedWith(compareBy({ it.file }, { it.function }))) {
            appendLine("| `${p.file}` | `${p.function}` | ${p.module} | ${lines(p.upLines)} | ${lines(p.otherLines)} | ${p.stays.sorted().joinToString { "`$it`" }} |")
        }
        appendLine()
    }
}
