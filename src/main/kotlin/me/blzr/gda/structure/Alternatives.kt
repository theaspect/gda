package me.blzr.gda.structure

import java.io.File
import java.util.zip.ZipFile

/**
 * Alternative implementations of one capability side by side (plan Q75, Q87, Q88): two JSON libraries, three HTTP
 * clients, two transports of one SDK. Each costs its megabytes on every application carrying it and a second way of
 * doing the same thing in the code; consolidating on one is a pull request per user module.
 *
 * Which libraries do the same job comes from a catalogue of conflicts met before (`alternatives.tsv`, committed with
 * gda: only conflicts, not every library of a kind), and, for conflicts not in it yet, from what the jars say about
 * themselves, offline: a service-provider interface two jars both provide (`META-INF/services`), and the description
 * in the POM a jar carries (`META-INF/maven/…/pom.xml`; Maven Central shows the same text). Those are candidates to
 * check and, once confirmed, add to the catalogue.
 */
object Alternatives {
    /** One capability's alternatives: `g:a` keys (`*` ends a prefix: `-jvm` variants) or `jdk:<package>`. */
    data class Group(val capability: String, val members: List<String>, val note: String = "")

    /** The catalogue shipped with gda: `capability <TAB> member,member,… <TAB> note`, `#` comments. */
    fun catalogue(text: String = Alternatives::class.java.getResource("/me/blzr/gda/alternatives.tsv")?.readText().orEmpty()): List<Group> =
        text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { line ->
            val parts = line.split('\t')
            Group(parts[0], parts[1].split(',').map { it.trim() }.filter { it.isNotEmpty() }, parts.getOrElse(2) { "" })
        }

    /**
     * One library present in the build: the modules whose classes use it directly, the applications carrying it, the
     * libraries bringing it ([broughtBy], its dependents among the carried ones), and the catalogue member it matches
     * ([family]: `okhttp` and `okhttp-jvm`, a client and its core, are one alternative).
     */
    data class Member(
        val library: String, val users: Map<String, Set<String>>, val apps: Set<String>, val bytes: Long,
        val family: String = library, val broughtBy: Set<String> = emptySet(),
    )

    data class Conflict(val group: Group, val members: List<Member>) {
        /** How many different alternatives: catalogue members present, a family's jars counted once. */
        val alternatives get() = members.map { it.family }.distinct().size
    }

    private fun matches(member: String, key: String) =
        if (member.endsWith("*")) key.startsWith(member.removeSuffix("*")) else key == member

    /**
     * The catalogue's groups with two members or more present: used by some module's main classes ([bytecode],
     * [classArtifact]: referenced external class → library id), or on some application's runtime classpath
     * ([runtime]: application → library key → extracted bytes).
     */
    fun conflicts(
        groups: List<Group>,
        bytecode: Map<String, Bytecode>,
        classArtifact: Map<String, String>,
        runtime: Map<String, Map<String, Long>>,
        /** Each library's dependencies (`g:a` keys), to tell who brings a transitive one. */
        libraryDeps: Map<String, Set<String>> = emptyMap(),
    ): List<Conflict> {
        // library key → module → classes using it; JDK packages by their prefix.
        val uses = HashMap<String, MutableMap<String, MutableSet<String>>>()
        val jdk = groups.flatMap { it.members }.filter { it.startsWith("jdk:") }.map { it.removePrefix("jdk:") }
        for ((module, read) in bytecode) for (r in read.references) {
            if (r.generated) continue
            val key = classArtifact[r.toClass]?.let(LibraryWeight::key)
                ?: jdk.firstOrNull { r.toClass.startsWith("$it.") }?.let { "jdk:$it" } ?: continue
            uses.getOrPut(key) { HashMap() }.getOrPut(module) { HashSet() } += r.fromClass
        }
        val carried = runtime.flatMap { (app, libs) -> libs.map { it.key to (app to it.value) } }.groupBy({ it.first }, { it.second })
        val keys = uses.keys + carried.keys
        val dependents = libraryDeps.flatMap { (lib, deps) -> deps.map { it to lib } }.groupBy({ it.first }, { it.second })
        return groups.mapNotNull { group ->
            val members = group.members.flatMap { member -> keys.filter { matches(member, it) }.sorted().map { member to it } }
                .distinctBy { it.second }.map { (member, key) ->
                    val apps = carried[key].orEmpty()
                    val bringing = dependents[key].orEmpty().filter { it in carried }.toSortedSet()
                    Member(key, uses[key].orEmpty(), apps.map { it.first }.toSet(), apps.maxOfOrNull { it.second } ?: 0L, member, bringing)
                }
            Conflict(group, members).takeIf { it.alternatives >= 2 }
        }
    }

    /** What a jar says about itself: the service interfaces it provides, the description in its POM. */
    /** [url]: the project's site from the POM (a repository, its own site or its docs), for [Summaries]. */
    data class Facts(val services: Set<String>, val description: String, val url: String = "")

    private val DESCRIPTION = Regex("""<description>\s*(.*?)\s*</description>""", RegexOption.DOT_MATCHES_ALL)
    private val NAME = Regex("""<name>\s*(.*?)\s*</name>""", RegexOption.DOT_MATCHES_ALL)
    private val URL = Regex("""<url>\s*(.*?)\s*</url>""", RegexOption.DOT_MATCHES_ALL)
    private val NESTED = Regex("""<(parent|licenses|scm|developers|contributors|organization|issueManagement|ciManagement|distributionManagement|mailingLists|dependencies|dependencyManagement|build|profiles|repositories)>.*?</\1>""", RegexOption.DOT_MATCHES_ALL)

    /**
     * The services [jar] provides, and its POM's description and site: the POM inside the jar, else the one Gradle's
     * cache keeps beside it (`…/g/a/v/<hash>/a-v.pom`; Gradle-built jars carry none).
     */
    fun facts(jar: File): Facts {
        if (!jar.isFile) return Facts(emptySet(), "")
        return try {
            ZipFile(jar).use { zip ->
                val entries = zip.entries().asSequence().filter { !it.isDirectory }.toList()
                val services = entries.map { it.name }.filter { it.startsWith("META-INF/services/") }.map { it.removePrefix("META-INF/services/") }.toSet()
                val pom = entries.firstOrNull { it.name.startsWith("META-INF/maven/") && it.name.endsWith("/pom.xml") }
                    ?.let { e -> zip.getInputStream(e).use { it.readBytes().decodeToString() } }
                    ?: jar.parentFile?.parentFile?.listFiles()?.asSequence()?.flatMap { it.listFiles().orEmpty().asSequence() }
                        ?.firstOrNull { it.name == jar.name.removeSuffix(".jar") + ".pom" }?.readText()
                    ?: ""
                val project = NESTED.replace(pom, "")
                val description = DESCRIPTION.find(project)?.groupValues?.get(1) ?: NAME.find(project)?.groupValues?.get(1) ?: ""
                Facts(services, description.replace(Regex("""\s+"""), " ").take(160), URL.find(project)?.groupValues?.get(1).orEmpty())
            }
        } catch (_: Exception) {
            Facts(emptySet(), "")
        }
    }

    /** Interfaces many unrelated libraries provide without being alternatives: compiler and tooling hooks. */
    private val NOT_A_CAPABILITY = listOf(
        "javax.annotation.processing.", "org.jetbrains.kotlin.", "kotlin.", "org.gradle.", "com.fasterxml.jackson.databind.Module",
        "io.micronaut.", "jakarta.validation.", "javax.validation.", "org.junit.", "io.kotest.", "com.google.inject.",
        "javax.servlet.", "jakarta.servlet.", "org.codehaus.groovy.", "reactor.blockhound.", "org.apache.logging.log4j.util.",
    )

    /** `org.apache.poi:poi` → `org.apache`: libraries of one publisher's family (a module and its extension) aren't alternatives. */
    private fun publisher(key: String) = key.substringBefore(':').split('.').take(2).joinToString(".")

    /**
     * Candidate conflicts the catalogue doesn't hold: service interfaces two libraries or more of [facts] provide
     * (library key → facts), among libraries no catalogue group lists. Only libraries some class uses directly
     * ([used]) or that provide the interface for the runtime to pick.
     */
    fun candidates(facts: Map<String, Facts>, groups: List<Group>, used: Set<String>): Map<String, List<String>> {
        val listed = { key: String -> groups.any { g -> g.members.any { matches(it, key) } } }
        return facts.flatMap { (key, f) -> f.services.map { it to key } }
            .filter { (service, key) -> NOT_A_CAPABILITY.none { service.startsWith(it) } && !listed(key) }
            .groupBy({ it.first }, { it.second })
            .filterValues { keys -> keys.size >= 2 && keys.any { it in used } && keys.map(::publisher).distinct().size >= 2 }
            .mapValues { it.value.sorted() }
            .toSortedMap()
    }

    private fun mb(bytes: Long) = "%.1f".format(java.util.Locale.ROOT, bytes / 1e6)

    fun section(conflicts: List<Conflict>, candidates: Map<String, List<String>>, facts: Map<String, Facts>, frozen: Set<String> = emptySet()): String = buildString {
        if (conflicts.isEmpty() && candidates.isEmpty()) return ""
        appendLine("## Alternative implementations")
        appendLine()
        appendLine(
            "Libraries doing the same job side by side (Q75), from gda's catalogue of conflicts. *Users*: the modules whose " +
                "main classes refer to it, with how many classes (the size of moving them to another member); none: it " +
                "comes in transitively, through a library that needs it. Consolidating on one member is a pull request " +
                "per user module; a frozen (generated) module changes through its generator's options.",
        )
        appendLine()
        for (c in conflicts) {
            appendLine("### ${c.group.capability}: ${c.alternatives} alternatives" + if (c.group.note.isEmpty()) "" else " (${c.group.note})")
            appendLine()
            appendLine("| Library | Users (classes) | Applications carrying it | Its jar (MB) | What it says |")
            appendLine("| --- | --- | --- | ---: | --- |")
            for (m in c.members.sortedByDescending { it.users.values.sumOf { s -> s.size } }) {
                val users = if (m.users.isEmpty()) "none (transitive${if (m.broughtBy.isEmpty()) "" else ", brought by " + m.broughtBy.take(3).joinToString { "`$it`" } + if (m.broughtBy.size > 3) ", ${m.broughtBy.size - 3} more" else ""})" else m.users.entries.sortedWith(compareByDescending<Map.Entry<String, Set<String>>> { it.value.size }.thenBy { it.key })
                    .joinToString { (module, classes) -> "$module${if (module in frozen) " (frozen)" else ""} ${classes.size}" }
                val apps = if (m.apps.isEmpty()) "—" else "${m.apps.size}"
                val jar = if (m.library.startsWith("jdk:")) "JDK" else mb(m.bytes)
                appendLine("| `${m.library}` | $users | $apps | $jar | ${facts[m.library]?.description.orEmpty().replace("|", "/")} |")
            }
            appendLine()
        }
        if (candidates.isNotEmpty()) {
            appendLine(
                "*Candidates* outside the catalogue: libraries providing the same service interface (`META-INF/services`), " +
                    "one of them used by the code. Check each; a confirmed conflict goes into `alternatives.tsv`.",
            )
            appendLine()
            appendLine("| Service interface | Libraries |")
            appendLine("| --- | --- |")
            for ((service, keys) in candidates) appendLine("| `$service` | ${keys.joinToString { "`$it`" }} |")
            appendLine()
        }
    }
}
