package me.blzr.gda.structure

/**
 * The tests a move takes along or leaves behind using its classes (Q4, D137): R079's assessment found three of five
 * Partly verdicts were tests the move must carry, which the cost can't see. Per move, from the tests' references to
 * build classes ([testReferences], per project) and which test classes are fixtures ([fixtures], per project):
 * - the moved classes' own tests (named after them, or mostly about them: [SplitScope.ownClass]) move with them;
 * - other test classes using them stay, each module of them now needs the target on its test classpath;
 * - a test fixture using them is shared test code: its module must see the target too, or the fixture moves.
 */
class MoveTests(
    testReferences: Map<String, List<SplitScope.TestReference>>,
    fixtures: Map<String, Set<String>>,
) {
    /** Build class → the (project, test class) pairs referring to it. */
    private val usersOf: Map<String, Set<Pair<String, String>>> = testReferences.flatMap { (project, refs) ->
        refs.map { it.toClass to (project to it.testClass) }
    }.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }

    /** Test class → the build class it is the own test of, if any. */
    private val ownOf: Map<String, String?> = testReferences.values.flatten().groupBy { it.testClass }
        .mapValues { (test, refs) -> SplitScope.ownClass(test, refs.groupingBy { it.toClass }.fold(0) { sum, r -> sum + r.count }) }

    private val fixtureClasses: Set<String> = fixtures.values.flatten().toSet()

    /** The line for a move of [atoms] to [target], or null when no test uses them. */
    fun line(atoms: Collection<String>, target: String): String? {
        val classes = atoms.map { it.substringBefore('@').substringBefore('#').removeSuffix("^") }.toSet()
        val users = classes.flatMap { usersOf[it].orEmpty() }.toSet()
        if (users.isEmpty()) return null
        val own = users.filter { (_, test) -> ownOf[test] in classes && test !in fixtureClasses }
        val fixtureUsers = users.filter { (_, test) -> test in fixtureClasses }
        val others = users - own.toSet() - fixtureUsers.toSet()
        val parts = buildList {
            if (own.isNotEmpty()) add("${own.size} own test class${if (own.size == 1) "" else "es"} move with them (" +
                own.map { it.second.substringAfterLast('.') }.sorted().take(4).joinToString { "`$it`" } + if (own.size > 4) ", …)" else ")")
            if (others.isNotEmpty()) add("${others.size} other test class${if (others.size == 1) "" else "es"} use them: " +
                others.groupBy { it.first }.entries.sortedByDescending { it.value.size }.joinToString { "${it.key} ${it.value.size}" } +
                " (each module's tests need $target)")
            if (fixtureUsers.isNotEmpty()) add("test fixtures use them: " +
                fixtureUsers.sortedBy { it.second }.take(4).joinToString { "`${it.second.substringAfterLast('.')}` (${it.first})" } +
                ": the fixtures' module must see $target, or the fixtures move too")
        }
        return "Tests (Q4): " + parts.joinToString("; ") + "."
    }
}
