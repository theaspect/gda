package me.blzr.gda.structure

/**
 * Vendor module trees (F12, the owner's idea, Q76): one vendor's parent module with a nested module per function (its
 * enrichment handlers, its links, its sync), instead of one flat vendor module or vendor code scattered in the
 * application. A first measure: per vendor, its classes grouped by function (the last segment of their package), with
 * the modules holding each group now and the modules using it. A group used by few modules is a nested module those
 * modules alone would take; a group spread over many modules now is the one a tree would gather.
 */
object VendorTrees {
    /** One function of a vendor: [classes] in package segment [function], held in [modules], used from [users]' modules. */
    data class Function(val function: String, val classes: Set<String>, val modules: Set<String>, val users: Set<String>)

    /** Groups smaller than this join `other`. */
    const val MIN_GROUP = 3

    /** Vendors with fewer classes than this aren't shown. */
    const val MIN_VENDOR = 10

    fun functions(bytecode: Map<String, Bytecode>, vendorOf: (String) -> Set<String>, exclude: Set<String> = emptySet()): Map<String, List<Function>> {
        val moduleOf = bytecode.flatMap { (project, read) -> read.classes.map { it to project } }.toMap()
        val usersOf = HashMap<String, MutableSet<String>>()
        for (read in bytecode.values) for (r in read.references) if (r.fromClass != r.toClass) usersOf.getOrPut(r.toClass) { HashSet() } += r.fromClass
        val byVendor = moduleOf.keys.filter { it !in exclude }.flatMap { cls -> vendorOf(cls).map { it to cls } }.groupBy({ it.first }, { it.second })
        return byVendor.filterValues { it.size >= MIN_VENDOR }.mapValues { (vendor, classes) ->
            val byFunction = classes.groupBy { it.substringBeforeLast('.', "").substringAfterLast('.') }
            val (big, small) = byFunction.entries.partition { it.value.size >= MIN_GROUP }
            val groups = big.associate { it.key to it.value } + if (small.isEmpty()) emptyMap() else mapOf("other" to small.flatMap { it.value })
            groups.map { (function, of) ->
                val inGroup = of.toSet()
                val users = of.flatMap { usersOf[it].orEmpty() }.filter { it !in inGroup && vendor !in vendorOf(it) }.mapNotNull { moduleOf[it] }.toSortedSet()
                Function(function, inGroup, of.mapNotNull { moduleOf[it] }.toSortedSet(), users)
            }.sortedByDescending { it.classes.size }
        }
    }

    fun section(bytecode: Map<String, Bytecode>, vendorOf: (String) -> Set<String>, exclude: Set<String> = emptySet()): String = buildString {
        val byVendor = functions(bytecode, vendorOf, exclude)
        if (byVendor.isEmpty()) return ""
        appendLine("## Vendor module trees")
        appendLine()
        appendLine(
            "Each vendor's classes grouped by function, the last segment of their package (F12): the nested modules of a " +
                "vendor's parent module, if its code were gathered as a tree. *Held in*: where the group lives now (several " +
                "modules: scattered). *Used from*: modules outside the vendor that use the group, which would depend on that " +
                "nested module alone instead of on all of the vendor's code.",
        )
        appendLine()
        for ((vendor, functions) in byVendor.entries.sortedByDescending { e -> e.value.sumOf { it.classes.size } }) {
            val total = functions.sumOf { it.classes.size }
            val modules = functions.flatMap { it.modules }.toSet()
            appendLine("### $vendor: $total classes in ${modules.size} module(s)")
            appendLine()
            appendLine("| Function | Classes | Held in | Used from |")
            appendLine("| --- | ---: | --- | --- |")
            for (f in functions.take(15)) appendLine("| `${f.function}` | ${f.classes.size} | ${f.modules.joinToString()} | ${f.users.joinToString().ifEmpty { "—" }} |")
            if (functions.size > 15) appendLine("| ${functions.size - 15} more | | | |")
            appendLine()
        }
    }
}
