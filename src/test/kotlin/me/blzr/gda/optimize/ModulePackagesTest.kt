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
        val own = ModulePackages.own(classesOf, emptyMap(), share = 0.6)

        assertEquals(mapOf(":app" to "com.example.app", ":lib" to "com.example.lib"), own)
        // At the default 90% a module whose classes split across packages has none of its own.
        assertEquals(emptyMap<String, String>(), ModulePackages.own(mapOf(":x" to listOf("com.example.m.a.X", "com.example.m.b.Y", "com.example.other.Z")), emptyMap()))
        assertEquals("com.example.mixed", ModulePackages.own(classesOf, mapOf(":mixed" to "com.example.mixed"))[":mixed"])
    }

    @Test
    fun `finds adopted packages, the module they name, and the rename under the holder's package`() {
        val adopted = ModulePackages.adopted(classesOf, ModulePackages.own(classesOf, emptyMap(), share = 0.6))

        assertEquals(
            listOf(
                ModulePackages.Adopted(":app", "com.example.lib.jobs", 1, ":lib", "com.example.app.jobs"),
                ModulePackages.Adopted(":lib", "com.example.app.report", 1, ":app", "com.example.lib.report"),
            ),
            adopted,
        )
    }

    @Test
    fun `takes a package named after its module, at the project's depth, and proposes one for a module living in another's`() {
        val classes = mapOf(
            ":app-web" to listOf("com.example.appweb.Main", "com.example.appweb.page.Home"),
            ":lib-web" to listOf("com.example.appweb.service.Render", "com.example.appweb.service.Cache", "com.example.appweb.repo.Store"),
            ":lib-jobs" to listOf("com.example.jobs.queue.Runner", "com.example.jobs.queue.Job"),
        )
        val own = ModulePackages.own(classes, emptyMap(), depth = 3)

        assertEquals(mapOf(":app-web" to "com.example.appweb", ":lib-jobs" to "com.example.jobs"), own)
        val adopted = ModulePackages.adopted(classes, own)
        assertEquals(
            listOf(
                ModulePackages.Adopted(":lib-web", "com.example.appweb.service", 2, ":app-web", "com.example.web.service", proposed = true),
                ModulePackages.Adopted(":lib-web", "com.example.appweb.repo", 1, ":app-web", "com.example.web.repo", proposed = true),
            ),
            adopted,
        )
    }

    @Test
    fun `takes a package named after its module however deep, and a prefix several modules share as nobody's`() {
        val classes = mapOf(
            ":lib-zeta" to listOf("com.example.vendor.zeta.Client", "com.example.vendor.zeta.Sync"),
            ":lib-acme" to listOf("com.example.vendor.acme.Client"),
            ":lib-core" to listOf("com.example.vendor.Shared", "com.example.vendor.x.A"),
            ":lib-misc" to listOf("com.example.vendor.Y", "com.example.vendor.z.B"),
        )
        val own = ModulePackages.own(classes, emptyMap(), depth = 3)

        assertEquals(mapOf(":lib-zeta" to "com.example.vendor.zeta", ":lib-acme" to "com.example.vendor.acme"), own)
    }

    @Test
    fun `leaves a vendor's package alone wherever it lives`() {
        val classes = mapOf(
            ":rules" to listOf("com.example.dsl.Parser", "com.example.dsl.Rule", "com.example.vendor.acme.Fields", "com.example.app.report.Line"),
            ":lib-acme" to listOf("com.example.vendor.acme.Client"),
            ":app" to listOf("com.example.app.Main"),
        )
        val own = ModulePackages.own(classes, emptyMap(), depth = 3)

        assertEquals(listOf("com.example.app.report"), ModulePackages.adopted(classes, own, setOf("acme")).map { it.pkg })
    }

    @Test
    fun `reads a module's name over several segments`() {
        val classes = mapOf(
            ":app-web" to listOf("com.example.appweb.Main"),
            ":app-web-api" to listOf("com.example.appweb.api.Dto", "com.example.appweb.api.job.Request"),
        )

        assertEquals("com.example.appweb.api", ModulePackages.own(classes, emptyMap(), depth = 3)[":app-web-api"])
        assertEquals(emptyList<ModulePackages.Adopted>(), ModulePackages.adopted(classes, ModulePackages.own(classes, emptyMap(), depth = 3)))
    }
}
