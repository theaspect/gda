package me.blzr.gda.optimize

import java.io.File

/**
 * The moves of a run so far, one per line, so a long run can resume where it stopped: `level`, the nodes joined
 * by `|`, the target as `E:<id>` or `N:` before the target a new group goes under (`N:E::app` is a new group under
 * `:app`).
 */
object Checkpoint {
    fun save(file: File, moves: List<Relocate>) {
        file.parentFile?.mkdirs()
        val temporary = File(file.path + ".tmp")
        temporary.writeText(moves.joinToString("") { "${it.level}\t${it.nodes.joinToString("|")}\t${encode(it.target)}\n" })
        // Replace in one step, so an interrupted save never leaves half a checkpoint.
        temporary.copyTo(file, overwrite = true)
        temporary.delete()
    }

    fun load(file: File): List<Relocate> = file.readLines().filter { it.isNotBlank() }.map { line ->
        val (level, nodes, target) = line.split('\t')
        Relocate(nodes.split('|').toSet(), level.toInt(), decode(target))
    }

    private fun encode(target: Target): String = when (target) {
        is Target.Existing -> "E:${target.id}"
        is Target.New -> "N:${encode(target.under)}"
    }

    private fun decode(text: String): Target = when {
        text.startsWith("N:") -> Target.New(decode(text.removePrefix("N:")))
        text.startsWith("E:") -> Target.Existing(text.removePrefix("E:"))
        else -> error("Unexpected target in a checkpoint: $text")
    }
}
