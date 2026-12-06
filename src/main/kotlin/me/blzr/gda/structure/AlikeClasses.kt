package me.blzr.gda.structure

import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
import org.objectweb.asm.tree.ClassNode

/**
 * Alike classes and role interfaces (F11, F4): classes declaring the same members by hand.
 *
 * - **Alike classes** ([Extract Interface](https://refactoring.com/catalog/extractInterface.html),
 *   [Extract Superclass](https://refactoring.com/catalog/extractSuperclass.html)): classes sharing a name suffix
 *   (`…Stats`, `…Info`) and most of their fields, name and type. With no supertype in common, a standard interface of
 *   the shared fields is proposed; with one (a job parameters interface), the shared fields it lacks are pulled up into
 *   it or into a small role interface ([Pull Up Field](https://refactoring.com/catalog/pullUpField.html)).
 * - **Role interfaces** (F4): one field (`clientId`) declared by many classes that share no interface for it, read by
 *   users that need nothing else of them: the case one interface of the owner's was introduced for.
 */
object AlikeClasses {
    /** A class's own instance fields (`name` to simple type) and its direct supertypes (dotted), `Object` aside. */
    data class Fields(val cls: String, val supertypes: List<String>, val fields: List<Pair<String, String>>)

    fun read(node: ClassNode): Fields? {
        if (node.access and (Opcodes.ACC_INTERFACE or Opcodes.ACC_ENUM or Opcodes.ACC_ANNOTATION or Opcodes.ACC_SYNTHETIC) != 0) return null
        if (BytecodeReader.isGenerated(node.name) || ANONYMOUS.containsMatchIn(node.name)) return null
        val fields = node.fields.filter { it.access and (Opcodes.ACC_STATIC or Opcodes.ACC_SYNTHETIC) == 0 && !it.name.contains('$') }
            .map { it.name to Type.getType(it.desc).className.substringAfterLast('.').substringAfterLast('$') }
            .filter { (name, type) -> !isDependency(name, type) }
        if (fields.isEmpty()) return null
        val supertypes = (listOfNotNull(node.superName) + node.interfaces).filter { it != "java/lang/Object" && !it.startsWith("java/io/Serializable") }
            .map { it.replace('/', '.') }
        return Fields(node.name.replace('/', '.'), supertypes, fields)
    }

    private val ANONYMOUS = Regex("""\$\d""")

    /**
     * An injected collaborator, not data: a logger, a repository, a service, a client (R063: services and controllers
     * grouped by their shared repositories). Alike data is what F11 is after.
     */
    private val DEPENDENCY = Regex("""(Repository|Service|Logger|Mapper|Client|Api|Provider|Environment|Factory|Publisher|Executor|Scope|Channel|Template|Registry|Cache|Config|Properties|Context|Connection|Pool|Dispatcher|Job)$""")

    fun isDependency(name: String, type: String) = name == "log" || name == "logger" || DEPENDENCY.containsMatchIn(type)

    /** A class's simple name, nested ones with a dot: `a.B$C` → `B.C`. */
    fun simple(cls: String) = cls.substringAfterLast('.').replace('$', '.')

    /** The last [words] camel-case words of a simple name: `ClientsImportStats`, 1 → `Stats`. */
    fun suffix(name: String, words: Int): String? {
        val last = name.substringAfterLast('.')
        val starts = last.indices.filter { it == 0 || last[it].isUpperCase() && !last[it - 1].isUpperCase() }
        return if (starts.size <= words) null else last.substring(starts[starts.size - words])
    }

    /** A group of classes sharing [suffix], their [shared] fields (in [SHARE] of them at least), and supertypes most have, with how many. */
    data class Group(val suffix: String, val classes: List<Fields>, val shared: List<Pair<String, String>>, val common: Map<String, Int>) {
        /** How many classes declare each shared field. */
        fun count(field: Pair<String, String>) = classes.count { field in it.fields }
    }

    const val MIN_CLASSES = 3
    const val MIN_SHARED = 2
    const val SHARE = 0.6

    /**
     * Groups by name suffix (two words, else one), each class in its longest suffix's group only, the target's classes
     * only. A supertype declaring a getter of the field (an interface's members, from [declared]) leaves that field out:
     * it is shared already.
     */
    fun groups(all: List<Fields>, declared: Map<String, Set<String>>, exclude: Set<String> = emptySet()): List<Group> {
        val classes = all.filter { BytecodeReader.topLevel(it.cls.replace('.', '/')) !in exclude }
        val placed = HashSet<String>()
        val out = mutableListOf<Group>()
        for (words in listOf(2, 1)) {
            val bySuffix = classes.filter { it.cls !in placed }.groupBy { suffix(simple(it.cls), words) }
            for ((suffix, of) in bySuffix) {
                if (suffix == null || of.size < MIN_CLASSES) continue
                val counts = of.flatMap { it.fields.distinct() }.groupingBy { it }.eachCount()
                // Supertypes most of the group have (R063: two of 22 job parameter classes lacked the interface).
                val common = of.flatMap { it.supertypes.distinct() }.groupingBy { it }.eachCount().filterValues { it >= of.size * SHARE }
                val inherited = common.keys.flatMap { declared[it].orEmpty() }.toSet()
                val shared = counts.filter { (field, n) -> n >= of.size * SHARE && getter(field.first) !in inherited }.keys
                    .sortedWith(compareByDescending<Pair<String, String>> { counts.getValue(it) }.thenBy { it.first })
                if (shared.size < MIN_SHARED) continue
                out += Group(suffix, of, shared, common)
                placed += of.map { it.cls }
            }
        }
        return out.sortedWith(compareByDescending<Group> { it.classes.size * it.shared.size }.thenBy { it.suffix })
    }

    private fun getter(field: String) = "get" + field.replaceFirstChar { it.uppercase() }

    /** A field declared by [classes] sharing no supertype that declares its getter, and the users reading only it. */
    data class Role(val field: Pair<String, String>, val classes: List<String>, val readers: Int)

    const val MIN_ROLE_CLASSES = 5

    /**
     * Role interface candidates: a field declared by [MIN_ROLE_CLASSES] classes or more whose supertypes don't declare
     * its getter. [references]: who calls each class's getters; a reader is a class that calls this getter, on any of
     * these classes, and no other member of that class.
     */
    fun roles(all: List<Fields>, declared: Map<String, Set<String>>, references: List<Reference>, exclude: Set<String> = emptySet()): List<Role> {
        val classes = all.filter { BytecodeReader.topLevel(it.cls.replace('.', '/')) !in exclude }
        val byField = HashMap<Pair<String, String>, MutableList<Fields>>()
        for (c in classes) for (f in c.fields.distinct()) byField.getOrPut(f) { mutableListOf() } += c
        val usesOf = references.filter { it.fromClass != it.toClass }.groupBy { it.fromClass to it.toClass }
            .mapValues { (_, rs) -> rs.map { it.toMember }.toSet() }
        return byField.mapNotNull { (field, of) ->
            val get = getter(field.first)
            val lacking = of.filter { c -> c.supertypes.none { get in declared[it].orEmpty() } }
            if (lacking.size < MIN_ROLE_CLASSES || !ID_NAME.containsMatchIn(field.first)) return@mapNotNull null
            val tops = lacking.map { BytecodeReader.topLevel(it.cls.replace('.', '/')) }.toSet()
            val readers = usesOf.filter { (pair, members) -> pair.second in tops && members == setOf(get) }.keys.map { it.first }.toSet()
            Role(field, lacking.map { it.cls }, readers.size)
        }.sortedWith(compareByDescending<Role> { it.classes.size }.thenBy { it.field.first })
    }

    private val ID_NAME = Regex("""(Id|Code|Key|Number|Name)$""")

    fun section(bytecode: Map<String, Bytecode>, exclude: Set<String> = emptySet(), limit: Int = 20): String = buildString {
        val all = bytecode.values.flatMap { it.fields }
        val declared = bytecode.values.flatMap { it.members.entries }.associate { it.key to it.value }
        val groups = groups(all, declared, exclude)
        val roles = roles(all, declared, bytecode.values.flatMap { it.references }, exclude)
        if (groups.isEmpty() && roles.isEmpty()) return ""
        appendLine("## Alike classes")
        appendLine()
        appendLine(
            "Classes declaring the same fields by hand (F11, F4). *Alike*: classes sharing a name suffix and most fields: with " +
                "no common supertype, a standard interface of the shared fields " +
                "([Extract Interface](https://refactoring.com/catalog/extractInterface.html)); with one, the shared fields it " +
                "lacks pulled up into it or into a small role interface ([Pull Up Field](https://refactoring.com/catalog/pullUpField.html)). " +
                "Near-names meaning the same (a total of lines, lines in total) aren't matched: look for them in the classes.",
        )
        appendLine()
        if (groups.isNotEmpty()) {
            appendLine("| Suffix | Classes | Common supertype | Shared fields (in how many) | Examples |")
            appendLine("| --- | ---: | --- | --- | --- |")
            for (g in groups.take(limit)) {
                val fields = g.shared.take(8).joinToString { "`${it.first}: ${it.second}` ${g.count(it)}" } + if (g.shared.size > 8) ", ${g.shared.size - 8} more" else ""
                val common = if (g.common.isEmpty()) "none" else g.common.entries.joinToString { "`${simple(it.key)}` ${it.value}" }
                val examples = g.classes.take(4).joinToString { "`${simple(it.cls)}`" } + if (g.classes.size > 4) ", ${g.classes.size - 4} more" else ""
                appendLine("| `…${g.suffix}` | ${g.classes.size} | $common | $fields | $examples |")
            }
            if (groups.size > limit) appendLine("| ${groups.size - limit} more | | | | |")
            appendLine()
        }
        if (roles.isNotEmpty()) {
            appendLine("*Role interface candidates* (F4): one id-like field declared by many classes with no interface declaring its getter. *Readers*: classes calling only that getter on them, which a one-member interface would serve.")
            appendLine()
            appendLine("| Field | Classes | Readers | Examples |")
            appendLine("| --- | ---: | ---: | --- |")
            for (r in roles.take(limit)) {
                appendLine("| `${r.field.first}: ${r.field.second}` | ${r.classes.size} | ${r.readers} | ${r.classes.take(4).joinToString { "`${simple(it)}`" }}${if (r.classes.size > 4) ", ${r.classes.size - 4} more" else ""} |")
            }
            appendLine()
        }
    }
}
