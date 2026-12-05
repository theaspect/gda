package me.blzr.gda.structure

import java.io.File
import java.util.zip.ZipFile

/**
 * Which external class lives in which library, and how big each library is (D046), read from the jars of the
 * projects' compileClasspath. Sizes count top-level classes; nested ones fold in, as in the projects' own code.
 */
object LibraryIndex {
    data class Index(val classArtifact: Map<String, String>, val size: Map<String, Int>)

    /** Reads every jar of [artifacts] (component id → file); a class in two jars belongs to the first. */
    fun read(artifacts: Map<String, File>): Index {
        val classArtifact = HashMap<String, String>()
        val size = HashMap<String, Int>()
        for ((id, file) in artifacts.entries.sortedBy { it.key }) {
            if (!file.isFile || !file.name.endsWith(".jar")) continue
            val classes = HashSet<String>()
            ZipFile(file).use { zip ->
                for (entry in zip.entries()) {
                    val name = entry.name
                    // Multi-release copies and module descriptors are not extra classes.
                    if (!name.endsWith(".class") || name.startsWith("META-INF/") || name.endsWith("module-info.class")) continue
                    classes += BytecodeReader.topLevel(name.removeSuffix(".class"))
                }
            }
            size[id] = classes.size
            for (cls in classes) classArtifact.putIfAbsent(cls, id)
        }
        return Index(classArtifact, size)
    }

    /**
     * The processors whose annotations a class carries, by annotation-name prefix. Micronaut's own annotations need
     * `micronaut-inject-java`; Micronaut Data's and Serde's need their processors too.
     */
    val DEFAULT_PROCESSORS: Map<String, List<String>> = mapOf(
        "io.micronaut:micronaut-inject-java" to listOf(
            "jakarta.inject.", "javax.inject.", "io.micronaut.context.annotation.", "io.micronaut.http.annotation.",
            "io.micronaut.http.client.annotation.", "io.micronaut.core.annotation.Introspected",
            "io.micronaut.scheduling.annotation.", "io.micronaut.runtime.event.annotation.", "io.micronaut.aop.",
            "io.micronaut.validation.", "io.micronaut.data.annotation.", "io.micronaut.serde.annotation.",
        ),
        "io.micronaut.data:micronaut-data-processor" to listOf("io.micronaut.data.annotation.", "io.micronaut.data.jdbc.annotation."),
        "io.micronaut.serde:micronaut-serde-processor" to listOf("io.micronaut.serde.annotation."),
    )

    /** The processors [annotations] need, by [rules] (processor → annotation-name prefixes). */
    fun processorsFor(annotations: Collection<String>, rules: Map<String, List<String>> = DEFAULT_PROCESSORS): Set<String> =
        rules.filterValues { prefixes -> annotations.any { a -> prefixes.any { a.startsWith(it) } } }.keys
}
