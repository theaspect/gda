package me.blzr.gda.mcp

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The MCP server's request handling (D118), without a process. */
class McpServerTest {
    @TempDir
    lateinit var dir: File

    private val runs get() = File(dir, "runs").apply { mkdirs() }

    private fun server(runner: McpServer.Runner = McpServer.ProcessRunner) = McpServer(listOf(runs), runner)

    private fun call(server: McpServer, tool: String, args: Map<String, Any?>) =
        server.handle(mapOf("jsonrpc" to "2.0", "id" to 3, "method" to "tools/call", "params" to mapOf("name" to tool, "arguments" to args)))!!["result"] as Map<*, *>

    private fun text(result: Map<*, *>) = ((result["content"] as List<*>).single() as Map<*, *>)["text"] as String

    @Test
    fun `initializes, lists its tools, ignores notifications`() {
        val server = server()
        val init = server.handle(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "initialize", "params" to mapOf("protocolVersion" to "2025-03-26")))!!
        val result = init["result"] as Map<*, *>
        assertEquals("2025-03-26", result["protocolVersion"])
        assertEquals("gda", (result["serverInfo"] as Map<*, *>)["name"])
        assertNull(server.handle(mapOf("jsonrpc" to "2.0", "method" to "notifications/initialized")))
        val tools = (server.handle(mapOf("jsonrpc" to "2.0", "id" to 2, "method" to "tools/list"))!!["result"] as Map<*, *>)["tools"] as List<*>
        assertEquals(listOf("gda_run", "gda_status", "gda_stop", "gda_report", "gda_assessments"), tools.map { (it as Map<*, *>)["name"] })
        val unknownVersion = server.handle(mapOf("jsonrpc" to "2.0", "id" to 9, "method" to "initialize", "params" to mapOf("protocolVersion" to "1999-01-01")))!!
        assertEquals("2025-06-18", (unknownVersion["result"] as Map<*, *>)["protocolVersion"])
    }

    @Test
    fun `reads a report's sections`() {
        val report = File(runs, "R001.report.md").apply { writeText("# Title\n\n## Moves\n\none\ntwo\n\n## Metrics\n\nthree\n") }
        val server = server()
        assertEquals("Moves (5 lines)\nMetrics (3 lines)", text(call(server, "gda_report", mapOf("report" to report.path))))
        assertEquals("## Metrics\n\nthree", text(call(server, "gda_report", mapOf("report" to report.path, "section" to "met"))))
        val missing = call(server, "gda_report", mapOf("report" to report.path, "section" to "nothing"))
        assertEquals(true, missing["isError"])
    }

    @Test
    fun `refuses paths outside the allowed directories`() {
        val outside = File(dir, "elsewhere.report.md").apply { writeText("## A\n") }
        val result = call(server(), "gda_report", mapOf("report" to outside.path))
        assertEquals(true, result["isError"])
        assertTrue("outside the allowed directories" in text(result), text(result))
        val sneaky = call(server(), "gda_report", mapOf("report" to File(dir, "runs/../elsewhere.report.md").path))
        assertEquals(true, sneaky["isError"])
    }

    @Test
    fun `starts a run without blocking and reports its status`() {
        val config = File(runs, "R002.properties").apply { writeText("project = .\n") }
        var started: List<String>? = null
        val runner = object : McpServer.Runner {
            override fun start(args: List<String>, log: File): Process {
                started = args
                log.writeText("[t] reading\nReport: R002.report.md\n")
                return ProcessBuilder("java", "-version").redirectErrorStream(true).redirectOutput(File(dir, "java.out")).start().also { it.waitFor() }
            }
        }
        val server = server(runner)
        val run = text(call(server, "gda_run", mapOf("config" to config.path, "maxMoves" to 0L)))
        assertTrue(run.startsWith("Started run-1"), run)
        assertEquals(listOf("analyze", "optimize", "--config", config.canonicalPath, "--max-moves", "0"), started)
        val status = text(call(server, "gda_status", mapOf("run" to "run-1")))
        assertTrue("exited with code 0" in status && "Report: R002.report.md" in status, status)
        assertEquals(true, call(server, "gda_status", mapOf("run" to "run-9"))["isError"])
    }

    @Test
    fun `answers unknown methods and malformed lines with errors`() {
        val server = server()
        val unknown = server.handle(mapOf("jsonrpc" to "2.0", "id" to 5, "method" to "resources/list"))!!
        assertEquals(-32601L, ((unknown["error"] as Map<*, *>)["code"] as Number).toLong())
        val malformed = Json.parse(server.handleLine("{not json")!!) as Map<*, *>
        assertEquals(-32700L, (malformed["error"] as Map<*, *>)["code"])
        assertTrue(server.handleLine("""{"jsonrpc":"2.0","id":"a","method":"ping"}""")!!.contains("\"result\":{}"))
    }
}
