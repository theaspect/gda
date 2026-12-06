package me.blzr.gda.optimize

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Packages a module holds outside its own (Q23). */
class ModulePackagesTest {
    private val classesOf = mapOf(
        ":app" to listOf("com.example.app.Main", "com.example.app.web.Page", "com.example.app.web.Form", "com.example.lib.jobs.Runner"),
        ":lib" to listOf("com.example.lib.Core", "com.example.lib.jobs.Job", "com.example.lib.io.Reader", "com.example.app.report.Export"),
        ":mixed" to listOf("com.example.a.X", "com.example.b.Y"),
    )

    @Test
    fun `infers each module's own package from what most of its classes share`() {
        val own = ModulePackages.own(classesOf, emptyMap())

        assertEquals(mapOf(":app" to "com.example.app", ":lib" to "com.example.lib"), own)
        assertEquals("com.example.mixed", ModulePackages.own(classesOf, mapOf(":mixed" to "com.example.mixed"))[":mixed"])
    }

    @Test
    fun `finds adopted packages, the module they name, and the rename under the holder's package`() {
        val adopted = ModulePackages.adopted(classesOf, ModulePackages.own(classesOf, emptyMap()))

        assertEquals(
            listOf(
                ModulePackages.Adopted(":app", "com.example.lib.jobs", 1, ":lib", "com.example.app.jobs"),
                ModulePackages.Adopted(":lib", "com.example.app.report", 1, ":app", "com.example.lib.report"),
            ),
            adopted,
        )
    }
}
