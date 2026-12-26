package me.blzr.gda

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The privacy hooks (scripts/hooks) run by a real git on made-up words: what they stop, what they let through. The words
 * come from a list of the test's own (PRIVATE_WORDS), never the machine's.
 */
class PrivacyHooksTest {
    @TempDir
    lateinit var dir: File

    private lateinit var repo: File
    private lateinit var words: File
    private val hooks = File("scripts/hooks").absoluteFile
    private val noreply = "1+someone@users.noreply.github.com"

    private data class Result(val code: Int, val output: String)

    private fun run(cwd: File, vararg command: String, input: String? = null): Result {
        val process = ProcessBuilder(*command).directory(cwd).redirectErrorStream(true).apply {
            environment()["PRIVATE_WORDS"] = words.path
            environment()["GIT_CONFIG_NOSYSTEM"] = "1"
        }.start()
        input?.let { process.outputStream.use { out -> out.write(it.toByteArray()) } } ?: process.outputStream.close()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor(2, TimeUnit.MINUTES))
        return Result(process.exitValue(), output)
    }

    private fun git(vararg args: String) = run(repo, "git", *args)

    private fun commit(file: String, text: String, message: String = "Add $file"): Result {
        repo.resolve(file).apply { parentFile.mkdirs() }.writeText(text)
        git("add", file)
        return git("commit", "-q", "-m", message)
    }

    private fun pythonWithTomllib() = listOf("python3", "python").any { python ->
        runCatching { ProcessBuilder(python, "-c", "import tomllib").start().waitFor(1, TimeUnit.MINUTES) }.getOrDefault(false) &&
            runCatching { ProcessBuilder(python, "-c", "import tomllib").start().waitFor() == 0 }.getOrDefault(false)
    }

    @BeforeEach
    fun setUp() {
        assumeTrue(pythonWithTomllib(), "no Python 3.11 or newer")
        words = dir.resolve("private-words.toml").apply {
            writeText("words = ['\\bzanzibar\\b', 'quokka-corp']\n\n[[allowed]]\nmatch = \"quokka-corp\"\npath = \"NOTICE\"\nreason = \"a made-up public name\"\n")
        }
        repo = dir.resolve("repo").apply { mkdirs() }
        git("init", "-q", "-b", "main")
        git("config", "user.name", "Someone")
        git("config", "user.email", noreply)
        git("config", "core.hooksPath", hooks.path.replace('\\', '/'))
    }

    @Test
    fun `lets a clean commit through`() {
        val result = commit("README.md", "A plain line.\n")
        assertEquals(0, result.code, result.output)
    }

    @Test
    fun `stops a private word in an added line, a file name or the message`() {
        assertNotEquals(0, commit("notes.md", "We met in Zanzibar.\n").code)
        git("reset", "-q")
        val name = commit("zanzibar/plan.md", "Nothing here.\n")
        assertNotEquals(0, name.code)
        assertTrue("zanzibar" in name.output.lowercase(), name.output)
        git("reset", "-q")
        val message = commit("other.md", "Nothing here.\n", message = "Notes from zanzibar")
        assertNotEquals(0, message.code)
        assertTrue("the message" in message.output, message.output)
    }

    @Test
    fun `stops an address that isn't GitHub's noreply one`() {
        git("config", "user.email", "someone@example.com")
        val result = commit("README.md", "A plain line.\n")
        assertNotEquals(0, result.code)
        assertTrue("someone@example.com" in result.output, result.output)
    }

    @Test
    fun `stops without the list, and lets a judged match through where it was judged`() {
        assertEquals(0, commit("NOTICE", "Made by quokka-corp.\n").code, "allowed in NOTICE")
        assertNotEquals(0, commit("ABOUT", "Made by quokka-corp.\n").code, "not allowed elsewhere")
        git("reset", "-q")
        words.delete()
        val result = commit("README.md", "A plain line.\n")
        assertNotEquals(0, result.code)
        assertTrue("no list of private words" in result.output, result.output)
    }

    @Test
    fun `pre-push stops a commit that skipped the other hooks`() {
        assertEquals(0, commit("README.md", "A plain line.\n").code)
        val remote = dir.resolve("remote.git")
        run(dir, "git", "init", "-q", "--bare", remote.path)
        git("remote", "add", "origin", remote.path.replace('\\', '/'))
        assertEquals(0, git("push", "-q", "origin", "main").code)
        repo.resolve("notes.md").writeText("We met in Zanzibar.\n")
        git("add", "notes.md")
        assertEquals(0, git("commit", "-q", "--no-verify", "-m", "Notes").code)
        val push = git("push", "-q", "origin", "main")
        assertNotEquals(0, push.code)
        assertTrue("zanzibar" in push.output.lowercase(), push.output)
    }
}
