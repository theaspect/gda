package me.blzr.gda.python

import me.blzr.gda.mcp.Json
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** One `import` or `from … import` statement of a file, as `read_python.py` reports it (D146). */
data class PyImport(
    /** `import` or `from`. */
    val kind: String,
    /** The module named; null for `from . import x`. */
    val module: String?,
    /** Leading dots of a relative import; 0 for an absolute one. */
    val level: Int,
    /** A `from` import's names and their aliases. */
    val names: List<Pair<String, String?>>,
    /** An `import a.b as c` alias. */
    val alias: String?,
    val line: Int,
    /** Inside `if TYPE_CHECKING:`: needed by the type checker, not at run time. */
    val typeOnly: Boolean,
    /** Inside a function or class body. */
    val local: Boolean,
)

data class PyClass(val name: String, val bases: List<String>, val decorators: List<String>, val line: Int)

data class PyFunction(val name: String, val decorators: List<String>, val line: Int)

/** What one Python file declares and imports. [module] is dotted; a package's `__init__.py` is `pkg.__init__`. */
data class PyFile(
    val path: String,
    val module: String,
    val isPackage: Boolean,
    val error: String? = null,
    val imports: List<PyImport> = emptyList(),
    val classes: List<PyClass> = emptyList(),
    val functions: List<PyFunction> = emptyList(),
    val names: List<String> = emptyList(),
    val main: Boolean = false,
    /** Loads of each name in the file. */
    val uses: Map<String, Int> = emptyMap(),
    /** Occurrences of each dotted attribute chain (`store.blocks.Block`). */
    val chains: Map<String, Int> = emptyMap(),
    /** Per top-level function or class (`""`: module-level code), its [uses] (PY16: a file split into parts). */
    val defUses: Map<String, Map<String, Int>> = emptyMap(),
    /** Per top-level function or class, its [chains]. `"@a/b"`: a module-level dict's entry at keys a, b (PY22). */
    val defChains: Map<String, Map<String, Int>> = emptyMap(),
    /** Per top-level function or name, its tuples of two strings or more as `a/b`: a command line kept as data (PY22). */
    val stringPaths: Map<String, List<String>> = emptyMap(),
    /** Per top-level function, its body statements: first and last line, the names each loads or imports (PY21). */
    val defStatements: Map<String, List<Triple<Int, Int, List<String>>>> = emptyMap(),
)

/** The files under one root directory, [module] names relative to it. */
data class PyRoot(val root: String, val files: List<PyFile>)

/**
 * Parses Python sources without running them (D146). One script, `read_python.py`, does the parsing whichever runs
 * it: [SystemPython] today, a GraalPy runner if gda is distributed without a Python. Its JSON is the contract.
 */
interface PythonParser {
    fun parse(roots: List<File>): List<PyRoot>
}

/** Runs `read_python.py` on the machine's Python (`python -I`: isolated, no site packages or environment). */
class SystemPython(private val executable: String = find() ?: "python") : PythonParser {
    override fun parse(roots: List<File>): List<PyRoot> {
        if (roots.isEmpty()) return emptyList()
        val script = File.createTempFile("gda-read_python", ".py").apply { deleteOnExit() }
        javaClass.getResourceAsStream(SCRIPT).use { input ->
            requireNotNull(input) { "$SCRIPT is missing from gda's resources" }
            script.outputStream().use { input.copyTo(it) }
        }
        val errors = File.createTempFile("gda-read_python", ".err").apply { deleteOnExit() }
        val process = try {
            ProcessBuilder(listOf(executable, "-I", script.path) + roots.map { it.path })
                .redirectError(errors)
                .start()
        } catch (e: IOException) {
            throw IllegalStateException("Python not found ('$executable'): install it or set python.executable in the run", e)
        }
        val output = process.inputStream.readBytes().toString(Charsets.UTF_8)
        check(process.waitFor(10, TimeUnit.MINUTES)) { "read_python.py did not finish in 10 minutes" }
        check(process.exitValue() == 0) { "read_python.py failed (${process.exitValue()}): ${errors.readText().trim()}" }
        return PythonJson.roots(Json.parse(output))
    }

    companion object {
        const val SCRIPT = "/me/blzr/gda/python/read_python.py"

        /**
         * The first of `python3`, `python` that runs a Python 3, or null. Linux often has no `python`; on Windows
         * `python3` can be a stub that only opens the store, so each is tried, not taken by name.
         */
        fun find(): String? = listOf("python3", "python").firstOrNull { candidate ->
            try {
                val process = ProcessBuilder(candidate, "-c", "import sys; sys.exit(0 if sys.version_info[0] == 3 else 1)")
                    .redirectErrorStream(true).start()
                process.inputStream.readBytes()
                process.waitFor(1, TimeUnit.MINUTES) && process.exitValue() == 0
            } catch (_: IOException) {
                false
            }
        }
    }
}

/** `read_python.py`'s JSON into [PyRoot]s. */
object PythonJson {
    fun roots(parsed: Any?): List<PyRoot> = list(map(parsed)["roots"]).map { root ->
        val r = map(root)
        PyRoot(r["root"] as String, list(r["files"]).map { file(map(it)) })
    }

    private fun file(f: Map<String, Any?>) = PyFile(
        path = f["path"] as String,
        module = f["module"] as String,
        isPackage = f["package"] == true,
        error = f["error"] as String?,
        imports = list(f["imports"]).map { i ->
            val m = map(i)
            PyImport(
                kind = m["kind"] as String,
                module = m["module"] as String?,
                level = (m["level"] as Number).toInt(),
                names = list(m["names"]).map { pair -> list(pair).let { it[0] as String to it[1] as String? } },
                alias = m["alias"] as String?,
                line = (m["line"] as Number).toInt(),
                typeOnly = m["typeOnly"] == true,
                local = m["local"] == true,
            )
        },
        classes = list(f["classes"]).map { c ->
            val m = map(c)
            PyClass(m["name"] as String, strings(m["bases"]), strings(m["decorators"]), (m["line"] as Number).toInt())
        },
        functions = list(f["functions"]).map { fn ->
            val m = map(fn)
            PyFunction(m["name"] as String, strings(m["decorators"]), (m["line"] as Number).toInt())
        },
        names = strings(f["names"]),
        main = f["main"] == true,
        uses = counts(f["uses"]),
        chains = counts(f["chains"]),
        defUses = map(f["defUses"]).mapValues { counts(it.value) },
        defChains = map(f["defChains"]).mapValues { counts(it.value) },
        stringPaths = map(f["stringPaths"]).mapValues { strings(it.value) },
        defStatements = map(f["defStatements"]).mapValues { (_, rows) ->
            list(rows).map { row -> list(row).let { Triple((it[0] as Number).toInt(), (it[1] as Number).toInt(), strings(it[2])) } }
        },
    )

    @Suppress("UNCHECKED_CAST")
    private fun map(value: Any?): Map<String, Any?> = value as? Map<String, Any?> ?: emptyMap()
    private fun list(value: Any?): List<Any?> = value as? List<Any?> ?: emptyList()
    private fun strings(value: Any?): List<String> = list(value).map { it as String }
    private fun counts(value: Any?): Map<String, Int> = map(value).mapValues { (it.value as Number).toInt() }
}
