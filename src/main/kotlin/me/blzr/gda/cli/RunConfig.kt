package me.blzr.gda.cli

import me.blzr.gda.optimize.SizeMeasure
import me.blzr.gda.optimize.StructureCost
import me.blzr.gda.structure.Depth
import java.io.File
import java.util.Properties

/**
 * One `optimize` run, saved as a `.properties` file so it can be repeated and cited in the research journal
 * (`.claude/specs/60-research/runs/`). Command-line options override it. [project] is relative to the file.
 */
data class RunConfig(
    val project: File? = null,
    val include: String? = null,
    val freeze: List<String> = emptyList(),
    val depth: Depth = Depth.MODULE,
    val maxMoves: Int = 50,
    /** Drop the references of classes generated for others, such as Micronaut's wrappers (not lambdas). */
    val skipGenerated: Boolean = true,
    val cost: StructureCost = StructureCost(),
) {
    /** Every setting, one `key = value` per line, in the file's own format. */
    fun describe(): List<String> = buildList {
        project?.let { add("project = ${it.path.replace(File.separatorChar, '/')}") }
        include?.let { add("include = $it") }
        add("freeze = ${freeze.joinToString(",")}")
        add("depth = ${depth.name.lowercase()}")
        add("maxMoves = $maxMoves")
        add("skipGenerated = $skipGenerated")
        add("cost.levelBase = ${cost.levelBase}")
        add("cost.sizeBase = ${cost.sizeBase}")
        add("cost.lambda = ${cost.lambda}")
        add("cost.nodeWeight = ${cost.nodeWeight}")
        add("cost.sizeMeasure = ${cost.sizeMeasure.name.lowercase()}")
        add("cost.edgeWeight = ${cost.edgeWeight}")
        add("cost.modularityWeight = ${cost.modularityWeight}")
        add("cost.modularityBase = ${cost.modularityBase}")
        add("cost.resolution = ${cost.resolution}")
        add("cost.resolutionBase = ${cost.resolutionBase}")
    }

    companion object {
        private val COST_KEYS = listOf(
            "levelBase", "sizeBase", "lambda", "nodeWeight", "sizeMeasure", "edgeWeight", "modularityWeight",
            "modularityBase", "resolution", "resolutionBase",
        ).map { "cost.$it" }

        fun load(file: File): RunConfig {
            val properties = Properties().apply { file.reader().use(::load) }
            val known = setOf("project", "include", "freeze", "depth", "maxMoves", "skipGenerated") + COST_KEYS
            val unknown = properties.stringPropertyNames() - known
            require(unknown.isEmpty()) { "Unknown keys in $file: $unknown" }

            fun text(key: String) = properties.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
            fun number(key: String, default: Double) = text(key)?.toDouble() ?: default

            val defaults = StructureCost()
            return RunConfig(
                project = text("project")?.let { File(file.absoluteFile.parentFile, it).normalize() },
                include = text("include"),
                freeze = text("freeze")?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
                depth = text("depth")?.let { Depth.valueOf(it.uppercase()) } ?: Depth.MODULE,
                maxMoves = text("maxMoves")?.toInt() ?: 50,
                skipGenerated = text("skipGenerated")?.toBooleanStrict() ?: true,
                cost = StructureCost(
                    levelBase = number("cost.levelBase", defaults.levelBase),
                    sizeBase = number("cost.sizeBase", defaults.sizeBase),
                    lambda = number("cost.lambda", defaults.lambda),
                    nodeWeight = number("cost.nodeWeight", defaults.nodeWeight),
                    sizeMeasure = text("cost.sizeMeasure")?.let { SizeMeasure.valueOf(it.uppercase()) }
                        ?: defaults.sizeMeasure,
                    edgeWeight = number("cost.edgeWeight", defaults.edgeWeight),
                    modularityWeight = number("cost.modularityWeight", defaults.modularityWeight),
                    modularityBase = number("cost.modularityBase", defaults.modularityBase),
                    resolution = number("cost.resolution", defaults.resolution),
                    resolutionBase = number("cost.resolutionBase", defaults.resolutionBase),
                ),
            )
        }
    }
}
