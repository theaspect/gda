package me.blzr.gda.cli

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.CoreCliktCommand
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.file
import me.blzr.gda.mcp.McpServer

/** `gda mcp`: gda as an MCP server on stdio (D118). Replies go to stdout; anything else to stderr. */
class McpCommand : CoreCliktCommand(name = "mcp") {
    private val allow by option("--allow", help = "A directory whose configs and reports the tools may use (repeatable). Only run directories of trusted targets: a run executes the target's build scripts.")
        .file(mustExist = true, canBeFile = false).multiple(required = true)

    override fun help(context: Context) = "Serve gda's runs and reports as MCP tools on stdio (JSON-RPC, one message per line)."

    override fun run() {
        val server = McpServer(allow)
        System.err.println("gda mcp: serving; allowed: ${allow.joinToString()}")
        val out = System.out
        System.`in`.bufferedReader().lineSequence().filter { it.isNotBlank() }.forEach { line ->
            val reply = try {
                server.handleLine(line)
            } catch (e: Exception) {
                System.err.println("gda mcp: ${e.message}")
                null
            }
            if (reply != null) {
                out.println(reply)
                out.flush()
            }
        }
    }
}
