package me.blzr.gda.apply

import me.blzr.gda.structure.Services
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ApplyMovesTest {
    private fun File.put(path: String, text: String) = resolve(path).apply { parentFile.mkdirs(); writeText(text) }

    /** :core holds a drawing package whose renderer is a registered service; the move takes the package to a new :draw. */
    private fun build(root: File): ApplyMoves.Checkout {
        root.put("settings.gradle", "include 'core', 'app'\n")
        root.put("core/build.gradle", "plugins {\n    id 'java-library'\n}\n\ndependencies {\n    api 'org.example:lib:1.0'\n}\n")
        root.put("app/build.gradle", "plugins {\n    id 'application'\n}\n\ndependencies {\n    implementation project(':core')\n}\n")
        root.put("core/src/main/java/com/example/core/Base.java", "package com.example.core; public class Base {}")
        root.put("core/src/main/java/com/example/draw/Pen.java", "package com.example.draw; public class Pen {}")
        root.put("core/src/main/java/com/example/draw/Ink.java", "package com.example.draw; public class Ink {}")
        root.put("core/src/test/java/com/example/draw/PenTest.java", "package com.example.draw; class PenTest {}")
        root.put("core/src/main/resources/com/example/draw/palette.txt", "red")
        root.put("core/src/main/resources/META-INF/services/com.example.core.Renderer", "# renderers\ncom.example.draw.Pen\n")
        root.put("core/src/main/java/module-info.java", "module example.core {\n    exports com.example.core;\n    exports com.example.draw;\n}\n")
        return ApplyMoves.Checkout(
            root,
            mapOf(":core" to root.resolve("core"), ":app" to root.resolve("app")),
            mapOf(":core" to mapOf(
                "com.example.core.Base" to "com/example/core/Base.java",
                "com.example.draw.Pen" to "com/example/draw/Pen.java",
                "com.example.draw.Ink" to "com/example/draw/Ink.java",
            )),
            setOf(":app"),
            listOf(Services.Provider(":core", "com.example.core.Renderer", "com.example.draw.Pen")),
        )
    }

    @Test
    fun `moves a package into a new module with its tests, resources, registration and build lines (D189)`(@TempDir root: File) {
        val checkout = build(root)
        val move = ApplyMoves.Move(mapOf("com.example.draw.Pen" to ":core", "com.example.draw.Ink" to ":core"), ":draw", created = true)
        val plan = ApplyMoves.plan(checkout, listOf(move), setOf(":draw" to ":core", ":core" to ":draw"), emptySet())
        val log = ApplyMoves.execute(checkout, plan)

        assertTrue(root.resolve("draw/src/main/java/com/example/draw/Pen.java").isFile, log.joinToString("\n"))
        assertTrue(root.resolve("draw/src/main/java/com/example/draw/Ink.java").isFile)
        assertTrue(root.resolve("draw/src/test/java/com/example/draw/PenTest.java").isFile, "the package's tests move with it")
        assertTrue(root.resolve("draw/src/main/resources/com/example/draw/palette.txt").isFile, "and its resources")
        assertFalse(root.resolve("core/src/main/java/com/example/draw/Pen.java").exists())
        assertTrue(root.resolve("core/src/main/java/com/example/core/Base.java").isFile, "what stays, stays")
        assertEquals("include 'core', 'app'\ninclude 'draw'\n", root.resolve("settings.gradle").readText())
        val draw = root.resolve("draw/build.gradle").readText()
        assertTrue("id 'java-library'" in draw && "api project(':core')" in draw, draw)
        assertTrue("    api project(':draw')\n" in root.resolve("core/build.gradle").readText(), "the old module keeps its users' view (api)")
        assertFalse(root.resolve("core/src/main/resources/META-INF/services/com.example.core.Renderer").exists(), "every provider it lists moved")
        assertEquals("# renderers\ncom.example.draw.Pen\n", root.resolve("draw/src/main/resources/META-INF/services/com.example.core.Renderer").readText(),
            "the whole file moves, its header too")
        assertTrue(plan.checklist.any { "exports com.example.draw;" in it }, plan.checklist.joinToString("\n"))
        assertTrue(plan.checklist.any { it.startsWith("New module :draw") })
    }

    @Test
    fun `leaves a package that would split, and a file holding classes that stay, to a person`(@TempDir root: File) {
        val checkout = build(root)
        val plan = ApplyMoves.plan(checkout, listOf(ApplyMoves.Move(mapOf("com.example.draw.Pen" to ":core"), ":app", created = false)), setOf(":app" to ":core"), emptySet())

        assertTrue(plan.ops.any { it is ApplyMoves.MoveFile && it.from.name == "Pen.java" })
        assertFalse(plan.ops.any { it is ApplyMoves.MoveFile && it.from.name == "PenTest.java" }, "the package stays partly: its tests stay")
        assertTrue(plan.checklist.any { "Package `com.example.draw` stays partly in :core" in it })
        // An application's dependency is `implementation`; the arc already declared isn't added twice.
        ApplyMoves.execute(checkout, plan)
        assertEquals(1, Regex("project\\(':core'\\)").findAll(root.resolve("app/build.gradle").readText()).count())
    }

    @Test
    fun `moves one provider's line when the registration lists others that stay`(@TempDir root: File) {
        val checkout = build(root)
        root.put("core/src/main/resources/META-INF/services/com.example.core.Renderer", "# renderers\ncom.example.draw.Pen\ncom.example.core.Base\n")
        val move = ApplyMoves.Move(mapOf("com.example.draw.Pen" to ":core", "com.example.draw.Ink" to ":core"), ":draw", created = true)
        ApplyMoves.execute(checkout, ApplyMoves.plan(checkout, listOf(move), setOf(":draw" to ":core"), emptySet()))

        assertEquals("# renderers\ncom.example.core.Base\n", root.resolve("core/src/main/resources/META-INF/services/com.example.core.Renderer").readText())
        assertEquals("com.example.draw.Pen\n", root.resolve("draw/src/main/resources/META-INF/services/com.example.core.Renderer").readText())
    }

    @Test
    fun `takes a file's second class along, and tests in packages with no main class under a root that leaves whole (R167)`(@TempDir root: File) {
        val base = build(root)
        root.put("core/src/test/java/com/example/draw/extra/ExtraTest.java", "package com.example.draw.extra; class ExtraTest {}")
        root.put("core/src/test/java/com/example/core/BaseTest.java", "package com.example.core; class BaseTest {}")
        // `Tip` is a second top-level class in Pen.java, left out of the move.
        val checkout = ApplyMoves.Checkout(root, base.moduleDirs, mapOf(":core" to base.sources.getValue(":core") + ("com.example.draw.Tip" to "com/example/draw/Pen.java")),
            base.applications, base.providers)
        val move = ApplyMoves.Move(mapOf("com.example.draw.Pen" to ":core", "com.example.draw.Ink" to ":core"), ":draw", created = true)
        val plan = ApplyMoves.plan(checkout, listOf(move), setOf(":draw" to ":core"), emptySet())
        ApplyMoves.execute(checkout, plan)

        assertTrue(root.resolve("draw/src/main/java/com/example/draw/Pen.java").isFile, plan.checklist.joinToString("\n"))
        assertTrue(plan.checklist.any { "moves with `Tip`" in it })
        assertTrue(plan.checklist.none { "stays partly" in it }, "the package leaves whole with Tip")
        assertTrue(root.resolve("draw/src/test/java/com/example/draw/PenTest.java").isFile)
        assertTrue(root.resolve("draw/src/test/java/com/example/draw/extra/ExtraTest.java").isFile, "a test package under the root, with no main class")
        assertTrue(root.resolve("core/src/test/java/com/example/core/BaseTest.java").isFile, "tests of what stays, stay")
        assertTrue(plan.checklist.any { "api project(':draw')" in it && "SL5" in it }, "the compatibility edge, for a person to decide")
    }

    @Test
    fun `adds a dependency to the first top-level block, or a new block`() {
        assertEquals("plugins {}\n\ndependencies {\n    api project(':x')\n    implementation 'a:b:1'\n}\n",
            ApplyMoves.addDependency("plugins {}\n\ndependencies {\n    implementation 'a:b:1'\n}\n", "api project(':x')"))
        assertEquals("plugins {}\n\ndependencies {\n    api project(':x')\n}\n", ApplyMoves.addDependency("plugins {}\n", "api project(':x')"))
        assertEquals("plugins {\n    id 'java'\n}", ApplyMoves.pluginsBlock("// c\nplugins {\n    id 'java'\n}\nrest {}"))
    }
}
