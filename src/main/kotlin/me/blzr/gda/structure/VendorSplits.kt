package me.blzr.gda.structure

/**
 * Splitting a core class by vendor (M1b, the owner's target: a vendor-neutral core, each vendor's code in its own
 * implementation): each method goes with the one vendor whose classes it refers to; methods referring to no vendor
 * or to several stay the core. A vendor's methods (two or more) become a part labelled with that vendor, so the
 * vendor term pulls it to the vendor's module, while the split's price and scope hold back what doesn't pay.
 */
object VendorSplits {
    /** A class's groups, the core first, and each group's vendor (null for the core). */
    data class Split(val groups: List<Set<String>>, val vendors: List<String?>)

    fun find(bytecode: Map<String, Bytecode>, vendorOf: (String) -> Set<String>, exclude: Set<String> = emptySet(), minMethods: Int = 2): Map<String, Split> {
        // Contracts aside: an interface's methods are its callers' contract (R054: HTTP API interfaces were cut by
        // vendor, their callers outside the bytecode); generated members (`Intercepted.x`, `$`) are plumbing.
        val interfaces = bytecode.values.flatMap { read -> read.shapes.filterValues { "interface" in it }.keys }.toSet()
        val byClass = bytecode.values.flatMap { it.references }
            .filter { !it.generated && it.fromMember.isNotEmpty() && !it.fromMember.startsWith("Intercepted") && '$' !in it.fromMember }
            .groupBy { it.fromClass }
        return byClass.mapNotNull { (cls, references) ->
            if (cls in exclude || cls in interfaces || vendorOf(cls).isNotEmpty()) return@mapNotNull null
            val methods = references.map { it.fromMember }.toSet()
            val vendorsOf = references.filter { it.toClass != cls }.groupBy({ it.fromMember }, { vendorOf(it.toClass) })
                .mapValues { (_, sets) -> sets.flatten().toSet() }
            val byVendor = methods.mapNotNull { m -> vendorsOf[m]?.singleOrNull()?.let { m to it } }.groupBy({ it.second }, { it.first })
                .filterValues { it.size >= minMethods }
            if (byVendor.isEmpty()) return@mapNotNull null
            val vendorMethods = byVendor.values.flatten().toSet()
            val core = methods - vendorMethods
            val vendors = byVendor.keys.sorted()
            cls to Split(listOf(core) + vendors.map { byVendor.getValue(it).toSet() }, listOf<String?>(null) + vendors)
        }.toMap()
    }
}
