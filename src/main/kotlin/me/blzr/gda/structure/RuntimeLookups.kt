package me.blzr.gda.structure

/**
 * Classes that look other classes or beans up at runtime (D079): `Class.forName`, a class loader, a service loader, or
 * a dependency-injection context asked for a bean. The classes found that way don't show in the references, so a move
 * of the caller or of what it finds may break at runtime, not at compile time.
 */
object RuntimeLookups {
    /** (class, member) pairs that look something up at runtime; a member of `*` means any. */
    val CALLS = setOf(
        "java.lang.Class" to "forName",
        "java.lang.ClassLoader" to "loadClass",
        "java.util.ServiceLoader" to "load",
        "io.micronaut.context.BeanContext" to "*",
        "io.micronaut.context.BeanLocator" to "*",
        "io.micronaut.context.ApplicationContext" to "*",
        "org.springframework.context.ApplicationContext" to "*",
        "org.springframework.beans.factory.BeanFactory" to "*",
    )

    private val LOOKUP_MEMBERS = setOf("getBean", "findBean", "getBeansOfType", "getBeanDefinition", "getBeanDefinitions")

    fun find(bytecode: Map<String, Bytecode>): Set<String> = bytecode.values.flatMap { read ->
        read.references.filter { r ->
            CALLS.any { (cls, member) ->
                r.toClass == cls && (if (member == "*") r.toMember in LOOKUP_MEMBERS else r.toMember == member)
            }
        }.map { it.fromClass }
    }.toSet()
}
