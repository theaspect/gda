package me.blzr.gda.cli

import me.blzr.gda.optimize.SizeMeasure
import me.blzr.gda.optimize.StructureCost
import me.blzr.gda.structure.Depth
import me.blzr.gda.structure.EntryPoints
import me.blzr.gda.structure.Vendors
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Every weight and setting of a run can be saved and read back: none is lost or silently ignored. */
class RunConfigTest {
    @TempDir
    lateinit var dir: File

    /** Every setting away from its default. */
    private val everything = RunConfig(
        include = ":svc",
        freeze = listOf(":sdk", ":generated"),
        closed = listOf(":examples"),
        targetRepository = "https://example.com/alpha.git",
        targetCommit = "0123456789ab",
        pin = listOf("com.example.A", "com.example.B"),
        depth = Depth.PACKAGE,
        maxMoves = 7,
        minGain = 2.5,
        skipGenerated = false,
        checkpointEvery = 3,
        verifyEvery = 4,
        vendors = Vendors(
            keywords = sortedMapOf("vendora" to listOf("vendora", "maps"), "vendorb" to listOf("vendorb")),
            overrides = mapOf("com.example.Generic" to setOf("vendorb"), "com.example.Core" to emptySet()),
            allowed = setOf("vendora" to "vendorb"),
            fromContent = true,
        ),
        entry = EntryPoints(annotations = setOf("x.Controller"), supertypes = setOf("x.Handler"), classes = setOf("x.Main")),
        pinEntryPoints = false,
        applications = listOf(":svc", ":web"),
        wraps = setOf(":lambda" to ":svc"),
        threads = 5,
        pinUnplaceable = false,
        declaredDependencies = true,
        describeLibraries = true,
        apiModules = listOf(":svc-api"),
        layers = listOf(listOf(":core"), listOf(":store", ":jobs"), listOf(":web")),
        forbid = mapOf("core" to listOf("org.gradle", "kotlin.text.Regex")),
        historyDays = 180,
        historyUntil = "2026-12-07T11:00:00+07:00",
        historyMetric = "churn",
        teams = mapOf("alpha" to listOf("Ann", "bob@example.com"), "beta" to listOf("Cy")),
        coChangeMaxFiles = 9,
        coChangeMin = 3,
        taskPattern = "TASK-[0-9]+",
        fixPattern = "(?i)oops",
        pythonExecutable = "python3.12",
        deferredImportWeight = 0.25,
        typeOnlyImportWeight = 0.0,
        utilityFanIn = 4,
        compatibleMoves = true,
        pairPullCap = 3.0,
        pythonModules = mapOf("plugin" to listOf("com.example.plugin", "com.example.steps.ocr")),
        consumers = mapOf("other" to listOf("com.example.jobs.*", "com.example.Tool")),
        consumerModules = mapOf("other" to listOf(":shared", ":util")),
        consumerForbid = mapOf("other" to listOf("io.framework", "x.Bean")),
        consumerServices = mapOf("other" to listOf("x.Renderer")),
        consumerCopies = mapOf("other" to "../other"),
        repositories = mapOf("sibling" to "../sibling"),
        repositoryGroups = mapOf("sibling" to "com.example"),
        repositoryForbid = mapOf("sibling" to listOf("io.framework")),
        verifyTests = "all",
        packageDepth = 3,
        pinAnnotations = listOf("com.example.Entity"),
        splitClasses = true,
        splitVendors = true,
        splitInterfaces = true,
        extractContracts = true,
        services = true,
        guarded = listOf("*WriteApi"),
        modulePackages = mapOf(":shared" to "com.example.shared", ":app:web" to "com.example.web"),
        cost = StructureCost(
            levelBase = 3.0, sizeBase = 1.1, lambda = 0.2, nodeWeight = 2.0, sizeMeasure = SizeMeasure.JOINED,
            edgeWeight = 0.5, modularityWeight = 1.5, modularityBase = 1.2, resolution = 2.5, resolutionBase = 0.3,
            dependencyWeight = 11.0, misplacedWeight = 12.0, crossingWeight = 13.0, crossingArcWeight = 14.0,
            applicationArcWeight = 15.0, foreignEntryWeight = 16.0, draggedWeight = 17.0, contractWeight = 18.0,
            rebuildWeight = 19.0, libraryWeight = 0.06, processorWeight = 21.0, teamWeight = 22.0, consumerApplicationWeight = 23.0,
            consumerOutsideWeight = 24.0, consumerForbiddenWeight = 25.0,
            coChangeWeight = 26.0, featureScatterWeight = 27.0, newModuleWeight = 28.0, draggedBeanWeight = 29.0, foreignVendorWeight = 30.0, repositoryMoveWeight = 31.0, copyTieWeight = 32.0, missingLibraryWeight = 33.0, classSplitWeight = 34.0, splitScopeWeight = 35.0,
            libraryMBWeight = 36.0, subtreeTieWeight = 37.0, cycleWeight = 38.0, upwardWeight = 39.0, displacedWeight = 40.0, liftedWeight = 41.0,
            forbiddenImportWeight = 42.0, effectReadWeight = 43.0, effectWriteWeight = 44.0, splitPackageWeight = 45.0,
        ),
    )

    @Test
    fun `reads back every setting it writes`() {
        val file = File(dir, "run.properties").apply { writeText(everything.describe().joinToString("\n")) }

        assertEquals(everything, RunConfig.load(file))
    }

    @Test
    fun `documents every setting it writes in docs RUN-CONFIGURATION, which a report quotes (D188)`() {
        val rows = me.blzr.gda.report.SettingDocs.rows(File("docs/RUN-CONFIGURATION.md").readText())
        val undocumented = everything.describe().map { it.substringBefore(" =").trim() }.filter { key -> rows.none { it.first.matches(key) } }

        assertEquals(emptyList<String>(), undocumented)
    }

    @Test
    fun `writes every setting, so a saved run shows them all`() {
        val keys = everything.describe().map { it.substringBefore(" =") }.toSet()

        // Every constructor parameter of the run and of the cost appears, except the project path (absent here).
        // Java reflection over the data classes' fields: kotlin-reflect is not on the classpath.
        fun fields(type: Class<*>) = type.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }
        // Teams are written one key per team.
        val runKeys = fields(RunConfig::class.java) - "project" - "cost" - "vendors" - "entry" - "teams" + "team.alpha" + "team.beta" - "consumers" + "consumer.other" -
            "consumerModules" - "consumerForbid" - "consumerCopies" + "consumer.other.modules" + "consumer.other.forbid" +
            "consumer.other.copies" - "consumerServices" + "consumer.other.services" - "targetRepository" + "target.repository" - "targetCommit" + "target.commit" - "repositories" - "repositoryGroups" - "repositoryForbid" + "repository.sibling" +
            "repository.sibling.group" + "repository.sibling.forbid" - "modulePackages" + "package.shared" + "package.app/web" -
            "pythonExecutable" + "python.executable" - "deferredImportWeight" + "python.deferredImportWeight" -
            "typeOnlyImportWeight" + "python.typeOnlyImportWeight" - "pythonModules" + "python.module.plugin" - "forbid" + "forbid.core"
        val costKeys = fields(StructureCost::class.java).map { "cost.$it" }
        assertEquals(emptyList<String>(), (runKeys + costKeys).filter { it !in keys })
    }

    @Test
    fun `refuses an unknown consumer setting`() {
        val file = File(dir, "consumer.properties").apply { writeText("consumer.other.modulez = :a\n") }

        assertThrows<IllegalArgumentException> { RunConfig.load(file) }
    }

    @Test
    fun `refuses an unknown history metric`() {
        val file = File(dir, "metric.properties").apply { writeText("historyMetric = vibes\n") }

        assertThrows<IllegalArgumentException> { RunConfig.load(file) }
    }

    @Test
    fun `reads the project relative to the file, or as given when absolute`() {
        val target = File(dir, "target").apply { mkdirs() }
        val relative = File(dir, "relative.properties").apply { writeText("project = target\n") }
        val absolute = File(dir, "absolute.properties").apply { writeText("project = ${target.absolutePath.replace('\\', '/')}\n") }

        assertEquals(target.absoluteFile.normalize(), RunConfig.load(relative).project)
        assertEquals(target.absoluteFile.normalize(), RunConfig.load(absolute).project)
    }

    @Test
    fun `refuses an unknown key rather than ignoring a typo`() {
        val file = File(dir, "typo.properties").apply { writeText("cost.rebuildWieght = 5\n") }

        assertThrows<IllegalArgumentException> { RunConfig.load(file) }
    }
}
