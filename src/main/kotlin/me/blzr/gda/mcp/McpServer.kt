package me.blzr.gda.mcp

import me.blzr.gda.structure.Assessments
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * gda as an MCP server (F7, D118): JSON-RPC 2.0 requests in, replies out, one message per line on stdio. [handle] is a
 * pure function of one request (a parsed JSON object) to its reply, or null for a notification, so it is testable
 * without a process.
 *
 * Safety (CLAUDE.md): analyzing a project runs its build scripts. Every path a tool takes must resolve under one of
 * [allowed], the run directories of trusted targets.
 */
class McpServer(allowed: List<File>, private val runner: Runner = ProcessRunner) {
    private val allowed = allowed.map { it.canonicalFile }

    /** Starts gda runs; a seam so tests don't start JVMs. */
    interface Runner {
        /** Starts `gda` with [args], its output to [log]. */
        fun start(args: List<String>, log: File): Process
    }

    /** Starts a child JVM with this one's java, class path and gda's main class. */
    object ProcessRunner : Runner {
        override fun start(args: List<String>, log: File): Process {
            val java = File(System.getProperty("java.home"), "bin/java").path
            val command = listOf(java, "-cp", System.getProperty("java.class.path"), MAIN_CLASS) + args
            return ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log).start()
        }
    }

    /** One run started by [gda_run]. */
    class Run(val id: String, val process: Process, val log: File, val args: List<String>)

    private val runs = ConcurrentHashMap<String, Run>()
    private val nextId = AtomicInteger(1)

    /** Thrown by a tool for a reply with `isError`. */
    class ToolError(message: String) : RuntimeException(message)

    fun handle(request: Map<String, Any?>): Map<String, Any?>? {
        val id = request["id"]
        val method = request["method"] as? String ?: return error(id, -32600, "Invalid request: no method")
        // A notification (no id) gets no reply.
        if (!request.containsKey("id")) return null
        val params = request["params"] as? Map<*, *> ?: emptyMap<String, Any?>()
        return when (method) {
            "initialize" -> result(id, initialize(params))
            "ping" -> result(id, emptyMap<String, Any?>())
            "tools/list" -> result(id, mapOf("tools" to TOOLS))
            "tools/call" -> result(id, call(params))
            else -> error(id, -32601, "Method not found: $method")
        }
    }

    /** Parses one line and handles it; a malformed line gets a parse error. */
    fun handleLine(line: String): String? {
        val request = try {
            Json.parse(line)
        } catch (e: Json.ParseException) {
            return Json.write(error(null, -32700, "Parse error: ${e.message}"))
        }
        @Suppress("UNCHECKED_CAST")
        val map = request as? Map<String, Any?> ?: return Json.write(error(null, -32600, "Invalid request: not an object"))
        return handle(map)?.let(Json::write)
    }

    private fun initialize(params: Map<*, *>): Map<String, Any?> {
        val asked = params["protocolVersion"] as? String
        return mapOf(
            "protocolVersion" to if (asked in VERSIONS) asked else VERSIONS.first(),
            "capabilities" to mapOf("tools" to emptyMap<String, Any?>()),
            "serverInfo" to mapOf("name" to "gda", "version" to VERSION),
        )
    }

    private fun call(params: Map<*, *>): Map<String, Any?> {
        val name = params["name"] as? String ?: return text("No tool name", error = true)
        val args = params["arguments"] as? Map<*, *> ?: emptyMap<String, Any?>()
        return try {
            text(
                when (name) {
                    "gda_run" -> run(args)
                    "gda_status" -> status(args)
                    "gda_stop" -> stop(args)
                    "gda_report" -> report(args)
                    "gda_assessments" -> assessments(args)
                    else -> throw ToolError("Unknown tool: $name")
                },
            )
        } catch (e: ToolError) {
            text(e.message ?: "error", error = true)
        }
    }

    /** A path argument, required to resolve under an allowed directory. */
    private fun path(args: Map<*, *>, key: String, required: Boolean = true): File? {
        val value = args[key] as? String
        if (value == null) {
            if (required) throw ToolError("Missing argument: $key")
            return null
        }
        val file = File(value).canonicalFile
        if (allowed.none { file.path == it.path || file.path.startsWith(it.path + File.separator) }) {
            throw ToolError("$key is outside the allowed directories (${allowed.joinToString()}): $file. gda runs the target's build scripts; only trusted run directories are allowed (--allow).")
        }
        return file
    }

    private fun run(args: Map<*, *>): String {
        val config = path(args, "config")!!
        if (!config.isFile) throw ToolError("No such config: $config")
        val report = path(args, "report", required = false)
        val baseline = path(args, "baseline", required = false)
        val command = mutableListOf("analyze", "optimize", "--config", config.path)
        (args["maxMoves"] as? Number)?.let { command += listOf("--max-moves", it.toLong().toString()) }
        report?.let { command += listOf("--report", it.path) }
        if (args["metrics"] == true) command += "--metrics"
        baseline?.let { command += listOf("--baseline", it.path) }
        val log = File((report ?: config).path.substringBeforeLast('.') + ".log")
        val id = "run-${nextId.getAndIncrement()}"
        val process = runner.start(command, log)
        runs[id] = Run(id, process, log, command)
        return "Started $id: gda ${command.joinToString(" ")}\nLog: $log\nAsk gda_status for progress; a run takes minutes."
    }

    private fun runOf(args: Map<*, *>): Run {
        val id = args["run"] as? String ?: throw ToolError("Missing argument: run")
        return runs[id] ?: throw ToolError("No run $id (known: ${runs.keys.sorted().joinToString().ifEmpty { "none" }})")
    }

    private fun status(args: Map<*, *>): String {
        val run = runOf(args)
        val lines = if (run.log.isFile) run.log.readLines() else emptyList()
        val state = if (run.process.isAlive) "running" else "exited with code ${run.process.exitValue()}"
        val report = lines.lastOrNull { it.startsWith("Report:") }?.removePrefix("Report:")?.trim()
        return buildString {
            appendLine("${run.id}: $state")
            report?.let { appendLine("Report: $it") }
            appendLine("Last lines of ${run.log}:")
            lines.takeLast(15).forEach { appendLine(it) }
        }
    }

    private fun stop(args: Map<*, *>): String {
        val run = runOf(args)
        // A stray JVM keeps writing into the same log and report (CLAUDE.md): its descendants go too.
        run.process.descendants().forEach { it.destroyForcibly() }
        run.process.destroyForcibly()
        return "${run.id} stopped"
    }

    private fun report(args: Map<*, *>): String {
        val file = path(args, "report")!!
        if (!file.isFile) throw ToolError("No such report: $file")
        return section(file.readLines(), args["section"] as? String)
    }

    private fun assessments(args: Map<*, *>): String {
        val report = path(args, "report")!!
        if (!report.isFile) throw ToolError("No such report: $report")
        val target = File(report.parentFile, "assessments.tsv")
        val run = report.name.substringBefore('-').substringBefore('.')
        val text = report.readText()
        val entries = Assessments.harvest(text, run)
        val completed = Assessments.completed(Assessments.load(target), text)
        Assessments.append(target, entries + completed)
        return "Recorded ${entries.size} verdicts from $run in $target; completed ${completed.size} earlier ones with their move"
    }

    private fun text(text: String, error: Boolean = false) = mapOf(
        "content" to listOf(mapOf("type" to "text", "text" to text)),
        "isError" to error,
    )

    private fun result(id: Any?, result: Any?) = mapOf("jsonrpc" to "2.0", "id" to id, "result" to result)

    private fun error(id: Any?, code: Int, message: String) =
        mapOf("jsonrpc" to "2.0", "id" to id, "error" to mapOf("code" to code, "message" to message))

    companion object {
        const val MAIN_CLASS = "me.blzr.gda.cli.MainKt"
        const val VERSION = "0.1.0"

        /** Protocol versions understood, the default first. */
        val VERSIONS = listOf("2025-06-18", "2025-03-26", "2024-11-05")

        /**
         * A report's `## ` sections: without [section], their headings with line counts; with it, the section whose
         * heading matches (case-insensitive, a prefix allowed), up to the next `## ` heading.
         */
        fun section(lines: List<String>, section: String?): String {
            val starts = lines.indices.filter { lines[it].startsWith("## ") }
            if (section == null) {
                return starts.mapIndexed { i, start ->
                    val end = starts.getOrElse(i + 1) { lines.size }
                    "${lines[start].removePrefix("## ")} (${end - start} lines)"
                }.joinToString("\n").ifEmpty { "No sections" }
            }
            val wanted = section.lowercase().removePrefix("## ").trim()
            val start = starts.firstOrNull { lines[it].removePrefix("## ").trim().lowercase() == wanted }
                ?: starts.firstOrNull { lines[it].removePrefix("## ").trim().lowercase().startsWith(wanted) }
                ?: throw ToolError("No section '$section'; sections: ${starts.joinToString { lines[it].removePrefix("## ") }}")
            val end = starts.firstOrNull { it > start } ?: lines.size
            return lines.subList(start, end).joinToString("\n").trimEnd()
        }

        private fun schema(properties: Map<String, Map<String, String>>, required: List<String>) =
            mapOf("type" to "object", "properties" to properties, "required" to required)

        private fun prop(type: String, description: String) = mapOf("type" to type, "description" to description)

        val TOOLS = listOf(
            mapOf(
                "name" to "gda_run",
                "description" to "Start a gda structure run (`analyze optimize`) on a run configuration in the background; returns a run id. A run takes minutes: poll gda_status.",
                "inputSchema" to schema(
                    mapOf(
                        "config" to prop("string", "The run's .properties file, under an allowed directory"),
                        "maxMoves" to prop("integer", "Moves to plan; 0 for the start alone"),
                        "report" to prop("string", "Report file (default: next to the config)"),
                        "metrics" to prop("boolean", "Plain metrics instead of a plan"),
                        "baseline" to prop("string", "A metrics file to compare with"),
                    ),
                    listOf("config"),
                ),
            ),
            mapOf(
                "name" to "gda_status",
                "description" to "A run's state, its last log lines, and its report once written.",
                "inputSchema" to schema(mapOf("run" to prop("string", "The id gda_run returned")), listOf("run")),
            ),
            mapOf(
                "name" to "gda_stop",
                "description" to "Stop a run and its child processes.",
                "inputSchema" to schema(mapOf("run" to prop("string", "The id gda_run returned")), listOf("run")),
            ),
            mapOf(
                "name" to "gda_report",
                "description" to "List a report's sections, or read one section (heading match, case-insensitive, prefix allowed).",
                "inputSchema" to schema(
                    mapOf("report" to prop("string", "The report file"), "section" to prop("string", "A section heading")),
                    listOf("report"),
                ),
            ),
            mapOf(
                "name" to "gda_assessments",
                "description" to "Record an assessed report's verdicts in assessments.tsv next to it, so later runs skip the moves judged.",
                "inputSchema" to schema(mapOf("report" to prop("string", "The assessed report")), listOf("report")),
            ),
        )
    }
}
