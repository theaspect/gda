package me.blzr.gda.structure

import me.blzr.gda.optimize.Problem

/**
 * Where a vendor-neutral core with vendor implementations is missing or too wide (Q34, the owner's target: a common
 * core with abstract extension points, everything a vendor needs in its own implementation, no vendor detail in the
 * core, no vendor forced to implement what it doesn't need).
 *
 * - **Vendor switches**: core classes (no vendor label) referring to the classes of two vendors or more: a
 *   multi-vendor class, a candidate for an interface in the core and an implementation per vendor.
 * - **Wide extension points**: core interfaces and abstract classes implemented by vendor classes that stub some of
 *   their methods (`TODO()`, `throw UnsupportedOperationException`, `throw NotImplementedError`): the contract makes
 *   a vendor implement what it doesn't need; split it.
 */
object ExtensionPoints {
    data class Switch(val cls: String, val module: String, val references: Map<String, Int>)
    data class Wide(val contract: String, val implementations: Map<String, List<String>>)

    private val STUB = Regex("""override\s+(?:suspend\s+)?fun\s+(\w+)[^{=]*(?:=\s*|\{\s*)(?:TODO\(|throw\s+(?:UnsupportedOperationException|NotImplementedError)|error\(\s*"[^"]*not\s+(?:supported|implemented))""", RegexOption.IGNORE_CASE)

    /** Core classes referring to two vendors or more, by their references to each vendor's classes. */
    fun switches(problem: Problem, moduleOf: (String) -> String): List<Switch> {
        val labels = problem.labels ?: return emptyList()
        val byFrom = HashMap<String, HashMap<String, Int>>()
        for (edge in problem.edges) {
            if (edge.compileOnly || labels.atomLabels[edge.from.atom].orEmpty().isNotEmpty()) continue
            for (vendor in labels.atomLabels[edge.to.atom].orEmpty()) byFrom.getOrPut(edge.from.atom) { HashMap() }.merge(vendor, edge.weight, Int::plus)
        }
        return byFrom.filterValues { it.size >= 2 }.map { (cls, refs) -> Switch(cls, moduleOf(cls), refs) }
            .sortedWith(compareByDescending<Switch> { it.references.size }.thenByDescending { it.references.values.sum() })
    }

    /**
     * Core contracts implemented by vendor classes that stub methods. [implementations]: contract → its implementing
     * classes (from the bytecode's inheritance), [vendorOf] a class's vendors, [sourceOf] a class's source text.
     */
    fun wide(implementations: Map<String, Set<String>>, vendorOf: (String) -> Set<String>, sourceOf: (String) -> String?): List<Wide> =
        implementations.mapNotNull { (contract, classes) ->
            if (vendorOf(contract).isNotEmpty()) return@mapNotNull null
            val stubs = classes.filter { vendorOf(it).isNotEmpty() }.mapNotNull { cls ->
                val methods = sourceOf(cls)?.let { text -> STUB.findAll(text).map { it.groupValues[1] }.toList() }.orEmpty()
                methods.takeIf { it.isNotEmpty() }?.let { cls to it }
            }.toMap()
            stubs.takeIf { it.isNotEmpty() }?.let { Wide(contract, it) }
        }.sortedByDescending { w -> w.implementations.values.sumOf { it.size } }

    fun section(switches: List<Switch>, wide: List<Wide>, limit: Int = 25): String = buildString {
        if (switches.isEmpty() && wide.isEmpty()) return ""
        appendLine("## Extension points")
        appendLine()
        appendLine(
            "Toward a vendor-neutral core with vendor implementations (Q34). *Vendor switches*: core classes that know two " +
                "vendors or more, each a candidate for an interface in the core and an implementation in each vendor's module " +
                "(a split, not a move). *Wide extension points*: core contracts whose vendor implementations stub methods, so " +
                "a vendor implements what it doesn't need: split the contract.",
        )
        appendLine()
        if (switches.isNotEmpty()) {
            appendLine("| Vendor switch | Module | References per vendor |")
            appendLine("| --- | --- | --- |")
            for (s in switches.take(limit)) appendLine("| `${s.cls.substringBefore('@')}` | ${s.module} | ${s.references.entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value}" }} |")
            if (switches.size > limit) appendLine("| ${switches.size - limit} more | | |")
            appendLine()
        }
        if (wide.isNotEmpty()) {
            appendLine("| Core contract | Vendor implementations stubbing methods |")
            appendLine("| --- | --- |")
            for (w in wide.take(limit)) {
                appendLine("| `${w.contract.substringBefore('@')}` | ${w.implementations.entries.joinToString("; ") { (cls, methods) -> "`${cls.substringBefore('@').substringAfterLast('.')}`: ${methods.joinToString()}" }} |")
            }
            appendLine()
        }
    }
}
