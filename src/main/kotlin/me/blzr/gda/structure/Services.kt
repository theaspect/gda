package me.blzr.gda.structure

import me.blzr.gda.model.ProjectInfo
import java.io.File

/**
 * Service providers (SL1, D186): a `module-info`'s `provides S with P` and a `META-INF/services/S` file register P as
 * an implementation of S that `ServiceLoader.load(S)` finds at runtime. No class refers to P, so the references don't
 * show who needs it: a library's metafile renderers are reached only so (R159), and a split of them was credited to the
 * users who never reach them. A class calling `ServiceLoader.load` and referring to S is a loader of S; whoever reaches
 * a loader needs S's providers on its runtime classpath. Not a module dependency: the provider's module depends on the
 * loader's, never the reverse.
 */
object Services {
    /** [provider] implements [service], registered in [project]'s sources. */
    data class Provider(val project: String, val service: String, val provider: String)

    private val LOAD_MEMBERS = setOf("load", "loadInstalled")

    private val PROVIDES = Regex("""\bprovides\s+([\w.$]+)\s+with\s+([\w.$\s,]+);""")

    /** Each project's registrations, read from its main sources (the `src/main` tree): services files and `module-info.java`. */
    fun read(projects: List<ProjectInfo>, rootDir: File): List<Provider> = projects.flatMap { project ->
        val main = moduleDir(project, rootDir).resolve("src/main")
        if (!main.isDirectory) return@flatMap emptyList()
        main.walkTopDown().filter { it.isFile }.flatMap { file ->
            when {
                file.parentFile.name == "services" && file.parentFile.parentFile?.name == "META-INF" ->
                    servicesFile(file.readText()).map { Provider(project.path, file.name, it) }
                file.name == "module-info.java" ->
                    moduleInfo(file.readText()).map { (service, provider) -> Provider(project.path, service, provider) }
                else -> emptyList()
            }
        }.distinct().toList()
    }

    /** The project's directory: above its class output's `build` directory, else its path under the root. */
    private fun moduleDir(project: ProjectInfo, rootDir: File): File =
        project.classesDirs.firstNotNullOfOrNull { dir -> generateSequence(dir) { it.parentFile }.firstOrNull { it.name == "build" }?.parentFile }
            ?: rootDir.resolve(project.path.removePrefix(":").replace(':', '/'))

    /** A services file's provider names: one per line, `#` starting a comment. */
    fun servicesFile(text: String): List<String> =
        text.lineSequence().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.toList()

    /** A `module-info.java`'s `provides` clauses as (service, provider) pairs, comments ignored. */
    fun moduleInfo(text: String): List<Pair<String, String>> {
        val code = text.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ").replace(Regex("//[^\n]*"), " ")
        return PROVIDES.findAll(code).flatMap { match ->
            match.groupValues[2].split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { match.groupValues[1] to it }
        }.toList()
    }

    /** Per project, its classes loading one of [services]: they call `ServiceLoader.load` and refer to the service. */
    fun loaders(bytecode: Map<String, Bytecode>, services: Set<String>): Map<String, Map<String, Set<String>>> =
        bytecode.mapValues { (_, read) ->
            val calling = read.references.filter { it.toClass == "java.util.ServiceLoader" && it.toMember in LOAD_MEMBERS }.map { it.fromClass }.toSet()
            read.references.filter { it.fromClass in calling && it.toClass in services }
                .groupBy({ it.fromClass }, { it.toClass }).mapValues { it.value.toSet() }
        }.filterValues { it.isNotEmpty() }

    /** The report's section: each service's providers by module and its loaders, and what the consumers got through them. */
    fun section(providers: List<Provider>, loaders: Map<String, Map<String, Set<String>>>, consumerProviders: Map<String, Set<String>>): String {
        if (providers.isEmpty()) return ""
        val byService = providers.groupBy { it.service }
        val loadersOf = loaders.values.flatMap { it.entries }.flatMap { (cls, services) -> services.map { it to cls } }.groupBy({ it.first }, { it.second })
        return buildString {
            appendLine("## Service providers")
            appendLine()
            appendLine("Implementations registered for `ServiceLoader` (`provides … with`, `META-INF/services`; SL1, D186). No class refers to " +
                "them: a planned consumer naming the service (`consumer.<name>.services`) and reaching a loader takes its providers too; a provider " +
                "is optional, so the others don't. A move carrying a provider carries its registration line.")
            appendLine()
            appendLine("| Service | Providers (module) | Loaders |")
            appendLine("| --- | --- | --- |")
            for ((service, list) in byService.toSortedMap()) {
                val names = list.sortedBy { it.provider }.joinToString(", ") { "`${it.provider.substringAfterLast('.')}` (${it.project})" }
                val loading = loadersOf[service].orEmpty().sorted().joinToString(", ") { "`${it.substringAfterLast('.')}`" }.ifEmpty { "none read" }
                appendLine("| `$service` | $names | $loading |")
            }
            if (consumerProviders.isNotEmpty()) {
                appendLine()
                for ((consumer, got) in consumerProviders.toSortedMap()) appendLine("- $consumer takes ${got.size} provider(s): " +
                    got.sorted().joinToString(", ") { "`${it.substringAfterLast('.')}`" })
            }
            appendLine()
        }
    }
}
