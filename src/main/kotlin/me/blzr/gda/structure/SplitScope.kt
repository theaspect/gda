package me.blzr.gda.structure

/**
 * The size of splitting a class (M1, the user's ask: minimize a split's scope, counting its tests): the classes calling
 * the methods that leave (each changes its call), the test classes touching them (each changes, and moves with them),
 * and the test classes touching two groups or more (shown apart; the owner splits large specs anyway). A split whose leaving group
 * has callers and tests of its own is cheap; one spread over everything is not.
 */
object SplitScope {
    /** A test class's reference to a build class's member. */
    data class TestReference(val testClass: String, val toClass: String, val toMember: String, val count: Int = 1)

    /**
     * [testsToSplit] is shown, not added to [total]: tests are split by size anyway (the owner: a large spec cut into
     * several is acceptable), so one touching both groups changes once, like any other.
     */
    data class Scope(val callers: Int, val testsToChange: Int, val testsToSplit: Int) {
        val total get() = callers + testsToChange
    }

    /**
     * The scope of splitting [cls] into [groups] (method sets, the first staying as the class): from the main code's
     * references in [bytecode] and the tests' in [tests].
     */
    fun of(cls: String, groups: List<Set<String>>, bytecode: Map<String, Bytecode>, tests: Collection<TestReference>): Scope {
        val groupOf = groups.withIndex().flatMap { (i, members) -> members.map { it to i } }.toMap()
        val leaving = groups.drop(1).flatMapTo(HashSet()) { it }
        val callers = bytecode.values.flatMap { it.references }
            .filter { it.toClass == cls && it.fromClass != cls && it.toMember in leaving }.mapTo(HashSet()) { it.fromClass }
        val touched = tests.filter { it.toClass == cls }.groupBy({ it.testClass }, { groupOf[it.toMember] ?: 0 })
            .mapValues { it.value.toSet() }
        return Scope(callers.size, touched.count { (_, parts) -> parts.any { it > 0 } }, touched.count { it.value.size > 1 })
    }
}
