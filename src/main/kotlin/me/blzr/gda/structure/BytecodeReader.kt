package me.blzr.gda.structure

import org.objectweb.asm.AnnotationVisitor
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.Handle
import org.objectweb.asm.Label
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
import org.objectweb.asm.signature.SignatureReader
import org.objectweb.asm.signature.SignatureVisitor
import org.objectweb.asm.tree.ClassNode
import java.io.File

/**
 * How one class uses another (D033). [DEFERRED] and [TYPE_ONLY] are a Python project's imports (PY7): inside a
 * function (the usual way around a circular import), or under `if TYPE_CHECKING:`; their weights are settings
 * (`python.deferredImportWeight`, `python.typeOnlyImportWeight`). The other kinds weigh the same.
 */
/** COMMAND: a command line kept as data, run as a process later (PY22): seen in the report, no edge of the cost. */
enum class ReferenceKind { CALL, INHERIT, INSTANTIATE, DEFERRED, TYPE_ONLY, COMMAND }

/**
 * How far into a published library's API a class reference shows (M8 b, D200), for which release can cut it: absent,
 * only in method bodies or non-API members' signatures (a minor release can cut it); [INTERNAL], in the signature of a
 * public or protected member marked internal (`@Internal`, `@InternalApi`, `@VisibleForTesting`), a minor release
 * with a note; [THROWN], created and thrown by an API member (or a method of its class it calls), so callers may catch
 * it by name, and [PUBLIC], in a public type's supertypes or a public or protected member's signature: only a major
 * release. The worst site wins.
 */
enum class Exposure { INTERNAL, THROWN, PUBLIC }

/**
 * [fromClass]'s member [fromMember] uses [toClass]'s member [toMember]. Class names are dotted and top-level: a nested
 * class folds into its outer class and prefixes its members (`Outer$Inner.run` → `Outer`, member `Inner.run`). An
 * empty member stands for the class itself: its declaration, or a reference to the type.
 */
data class Reference(
    val fromClass: String,
    val fromMember: String,
    val toClass: String,
    val toMember: String,
    val kind: ReferenceKind,
    /** Made by a class generated for another one (its simple name starts with `$`). */
    val generated: Boolean = false,
    /** How many times the same reference occurs. */
    val count: Int = 1,
)

/**
 * The top-level classes found and every reference they make, to any class. [annotations] are the runtime-visible
 * annotations on each class and its methods (nested classes folded in); [mains] the classes with a `main` method.
 */
data class Bytecode(
    val classes: Set<String>,
    val references: List<Reference>,
    val annotations: Map<String, Set<String>> = emptyMap(),
    val mains: Set<String> = emptySet(),
    /**
     * Classes holding only compile-time constants (every field static, final, with a constant value; no methods but
     * constructors and initializers): their uses are inlined, so bytecode can't tell whether they are used.
     */
    val constantHolders: Set<String> = emptySet(),
    /** Each top-level class's shape: `interface`, `enum`, `data` (a Kotlin data class), `abstract`. */
    val shapes: Map<String, Set<String>> = emptyMap(),
    /** Each top-level class's source file relative to its source root (`com/x/Foo.kt`), for the change history. */
    val sources: Map<String, String> = emptyMap(),
    /** Each top-level interface's declared methods (Q65: what a narrower parameter type could offer). */
    val members: Map<String, Set<String>> = emptyMap(),
    /** Where calls' arguments come from (F10). */
    val flows: List<ValueFlow.Flow> = emptyList(),
    /** Each method's parameters as `name:Type`, keyed `Class#member` (F10). */
    val parameters: Map<String, List<String>> = emptyMap(),
    /** The enums declared here (dotted internal names, F1). */
    val enums: Set<String> = emptySet(),
    /** Switches and lists over one enum's constants (F1). */
    val switches: List<RepeatedSwitches.Site> = emptyList(),
    /** Each class's forwarding methods by delegate (F2). */
    val middleMen: List<MiddleMen.Shape> = emptyList(),
    /** Each concrete top-level class's size and whether it has a supertype (F3). */
    val sizes: List<InlineClasses.Size> = emptyList(),
    /** Each class's own instance fields and direct supertypes, nested classes too (F11, F4). */
    val fields: List<AlikeClasses.Fields> = emptyList(),
    /** Each class's calls per library and its runs of three calls (F8; in test code, F5). */
    val idioms: List<CallIdioms.Idioms> = emptyList(),
    /** Each class's getter chains and method bodies' hashes (F6). */
    val catalogue: List<Catalogue.Read> = emptyList(),
    /** Each enum's constants in declaration order (F12, D181). */
    val enumConstants: Map<String, List<String>> = emptyMap(),
    /** Each sealed type's permitted subclasses, dotted, nested ones with `$` (F13, D182). */
    val sealed: Map<String, List<String>> = emptyMap(),
    /** Each class with a supertype: its direct supertypes and how many instance fields it holds, injected ones too (F13). */
    val classShapes: List<VariantShapes.ClassShape> = emptyList(),
    /** Per (fromClass, toClass), top-level, how far the reference shows in the API (M8 b); a pair absent is body-only. */
    val exposures: Map<Pair<String, String>, Exposure> = emptyMap(),
    /** Each top-level class's class files' bytes, nested classes folded in: what a user ships or loads of it (D201). */
    val classBytes: Map<String, Long> = emptyMap(),
)

/**
 * Reads compiled `.class` files with ASM (D004). Debug information and annotations are skipped.
 *
 * Everything is read; filtering happens before the optimizer (StructureAdapter). Classes whose simple name starts
 * with `$` are generated by annotation processors for another class (Micronaut's `$Repo$Definition`): they fold into
 * that class and their references are marked [Reference.generated]. Kotlin lambdas compile to `invokedynamic` (no
 * class) or to nested classes such as `Outer$run$1`, which fold into their outer class unmarked, their members
 * naming the method they came from (`run.1.invoke`).
 */
object BytecodeReader {
    /** [test]: test classes, whose call idioms are into the target's own classes (F5). */
    fun read(dirs: List<File>, test: Boolean = false): Bytecode {
        val classes = mutableSetOf<String>()
        val references = mutableListOf<Reference>()
        val annotations = mutableMapOf<String, MutableSet<String>>()
        val mains = mutableSetOf<String>()
        val notConstants = mutableSetOf<String>()
        val shapes = mutableMapOf<String, MutableSet<String>>()
        val sources = mutableMapOf<String, String>()
        val withConstants = mutableSetOf<String>()
        val members = mutableMapOf<String, Set<String>>()
        val flows = mutableListOf<ValueFlow.Flow>()
        val parameters = mutableMapOf<String, List<String>>()
        val switchReads = mutableListOf<RepeatedSwitches.ClassRead>()
        val middleMen = mutableListOf<MiddleMen.Shape>()
        val sizes = mutableListOf<InlineClasses.Size>()
        val fields = mutableListOf<AlikeClasses.Fields>()
        val idioms = mutableListOf<CallIdioms.Idioms>()
        val catalogue = mutableListOf<Catalogue.Read>()
        val sealed = mutableMapOf<String, List<String>>()
        val classShapes = mutableListOf<VariantShapes.ClassShape>()
        val exposures = HashMap<Pair<String, String>, Exposure>()
        val classBytes = HashMap<String, Long>()
        for (file in dirs.filter { it.isDirectory }.flatMap { it.walkTopDown().filter { f -> f.extension == "class" } }) {
            val bytes = file.readBytes()
            val reader = ClassReader(bytes)
            if (reader.className.endsWith("module-info") || reader.className.endsWith("package-info")) continue
            val collector = Collector(references, annotations, mains, exposures)
            // Not SKIP_DEBUG: the SourceFile attribute is debug information; local variables are ignored anyway.
            reader.accept(collector, ClassReader.SKIP_FRAMES)
            val top = topLevel(reader.className)
            if (top.replace('.', '/') == reader.className.substringBefore('$').let { it }  && !reader.className.contains('$')) {
                shapes[top] = collector.shape()
                if ("interface" in shapes.getValue(top)) members[top] = collector.declared.toSet()
                collector.source?.let { sources[top] = reader.className.substringBeforeLast('/', "").let { p -> if (p.isEmpty()) it else "$p/$it" } }
            }
            if (collector.constants > 0) withConstants += top
            if (!collector.onlyConstants) notConstants += top
            classes += topLevel(reader.className)
            classBytes.merge(top, bytes.size.toLong(), Long::plus)
            val node = ClassNode().also { reader.accept(it, 0) }
            ValueFlow.read(node).let { flows += it.flows; parameters += it.parameters }
            switchReads += RepeatedSwitches.read(node)
            VariantShapes.read(node)?.let { classShapes += it }
            node.permittedSubclasses?.takeIf { it.isNotEmpty() }?.let { sealed[node.name.replace('/', '.')] = it.map { s -> s.replace('/', '.') } }
            MiddleMen.read(node)?.let { middleMen += it }
            InlineClasses.read(node)?.let { sizes += it }
            AlikeClasses.read(node)?.let { fields += it }
            CallIdioms.read(node, test)?.let { idioms += it }
            if (!test) Catalogue.read(node)?.let { catalogue += it }
        }
        return Bytecode(
            classes, aggregate(references), annotations, mains, withConstants - notConstants, shapes, sources, members, flows, parameters,
            switchReads.flatMapTo(HashSet()) { it.enums }, RepeatedSwitches.resolve(switchReads), middleMen, sizes, fields, mergeIdioms(idioms), mergeCatalogue(catalogue),
            switchReads.filter { it.enums.isNotEmpty() }.associate { it.enums.single() to it.constants }, sealed, classShapes,
            exposures.filterKeys { (from, to) -> from != to }, classBytes,
        )
    }

    /** One entry per top-level class: a nested class's idioms are its outer class's. */
    private fun mergeIdioms(all: List<CallIdioms.Idioms>): List<CallIdioms.Idioms> = all.groupBy { it.cls }.map { (cls, of) ->
        CallIdioms.Idioms(
            cls,
            of.flatMap { it.calls.entries }.groupingBy { it.key }.fold(0) { s, e -> s + e.value },
            of.flatMap { it.runs.entries }.groupingBy { it.key }.fold(0) { s, e -> s + e.value },
        )
    }

    private fun mergeCatalogue(all: List<Catalogue.Read>): List<Catalogue.Read> = all.groupBy { it.cls }.map { (cls, of) ->
        Catalogue.Read(cls, of.flatMap { it.chains.entries }.groupingBy { it.key }.fold(0) { s, e -> s + e.value }, of.flatMap { it.bodies.entries }.associate { it.key to it.value })
    }

    /** Merges identical references into one, counting them. */
    fun aggregate(references: List<Reference>): List<Reference> =
        references.groupingBy { it.copy(count = 1) }.fold(0) { sum, r -> sum + r.count }
            .map { (reference, count) -> reference.copy(count = count) }

    /** An annotation marking an API member as not for users: `@Internal` (POI, JetBrains' `ApiStatus.Internal`), `@InternalApi`, `@VisibleForTesting`. */
    private val INTERNAL_MARKERS = setOf("Internal", "InternalApi", "VisibleForTesting")

    fun isInternalMarker(descriptor: String) =
        Type.getType(descriptor).internalName.substringAfterLast('/').substringAfterLast('$') in INTERNAL_MARKERS

    /** Whether [internalName] was generated for another class: its simple name starts with `$`. */
    fun isGenerated(internalName: String) = internalName.substringAfterLast('/').startsWith('$')

    /**
     * `com/x/Outer$Inner` → `com.x.Outer`. A simple name starting with `$` is generated for the class it names, as
     * Micronaut's `$Repo$Definition`: it folds into `com.x.Repo`.
     */
    fun topLevel(internalName: String): String {
        val (pkg, simple) = split(internalName)
        return pkg + simple.substringBefore('$')
    }

    /** The member's name prefixed by its nested classes: `com/x/Outer$Inner`, `run` → `Inner.run`. */
    fun memberOf(internalName: String, member: String): String {
        val nested = split(internalName).second.substringAfter('$', "").replace('$', '.')
        return when {
            nested.isEmpty() -> member
            member.isEmpty() -> nested
            else -> "$nested.$member"
        }
    }

    /** `com/x/$Repo$Definition` → (`com.x.`, `Repo$Definition`): the dotted package, the simple name without leading `$`. */
    private fun split(internalName: String): Pair<String, String> {
        val pkg = internalName.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else it.replace('/', '.') + "." }
        val simple = internalName.substringAfterLast('/').trimStart('$')
        return pkg to simple
    }

    private class Collector(
        private val references: MutableList<Reference>,
        private val annotations: MutableMap<String, MutableSet<String>>,
        private val mains: MutableSet<String>,
        private val exposures: MutableMap<Pair<String, String>, Exposure>,
    ) : ClassVisitor(Opcodes.ASM9) {
        private lateinit var owner: String

        private var access = 0

        /** Whether this class is part of the API (public; a nested one public or protected), and marked internal. */
        private var api = false
        private var internal = false

        /** The types the class's own declaration names (supertypes, its generic signature), exposed at [visitEnd]. */
        private val declaration = mutableListOf<String>()

        /** The `SourceFile` attribute: the file name without its directory. */
        var source: String? = null

        override fun visitSource(source: String?, debug: String?) {
            this.source = source
        }
        private var hasComponent1 = false

        /** The methods the class declares, constructors and synthetic ones aside. */
        val declared = mutableSetOf<String>()
        private var hasCopy = false

        /** The class's shape, from its access flags and its methods. */
        fun shape(): MutableSet<String> = buildSet {
            if (access and Opcodes.ACC_INTERFACE != 0) add("interface")
            if (access and Opcodes.ACC_ENUM != 0) add("enum")
            if (access and Opcodes.ACC_ABSTRACT != 0 && access and Opcodes.ACC_INTERFACE == 0) add("abstract")
            if (hasComponent1 && hasCopy) add("data")
        }.toMutableSet()

        /** Constant fields seen, and whether everything in the class so far is a constant or boilerplate. */
        var constants = 0
        var onlyConstants = true

        override fun visit(
            version: Int, access: Int, name: String, signature: String?, superName: String?, interfaces: Array<out String>?,
        ) {
            owner = name
            this.access = access
            api = access and Opcodes.ACC_PUBLIC != 0
            superName?.let { add("", it, "", ReferenceKind.INHERIT) }
            interfaces?.forEach { add("", it, "", ReferenceKind.INHERIT) }
            signatureTypes(signature).forEach { add("", it, "", ReferenceKind.CALL) }
            declaration += listOfNotNull(superName) + interfaces.orEmpty() + signatureTypes(signature)
        }

        /** A nested class's own access is in the InnerClasses attribute: its class file says public for protected ones. */
        override fun visitInnerClass(name: String, outerName: String?, innerName: String?, access: Int) {
            if (name == owner) api = access and (Opcodes.ACC_PUBLIC or Opcodes.ACC_PROTECTED) != 0
        }

        override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor {
            if (visible) annotate(descriptor)
            if (isInternalMarker(descriptor)) internal = true
            return annotationUse("", descriptor)
        }

        /**
         * Per method (name and descriptor): the objects it constructs and throws at once, and the methods of its own class
         * it calls; the API methods, with whether each is marked internal. An exception a private helper throws reaches
         * the callers of the API method calling it (a public constructor delegating to a private one).
         */
        private val throwsBy = HashMap<String, Set<String>>()
        private val callsBy = HashMap<String, MutableSet<String>>()
        private val apiMethods = HashMap<String, Boolean>()

        override fun visitEnd() {
            if (api) declaration.forEach { expose(it, false) }
            for ((method, internalMethod) in apiMethods) {
                val seen = hashSetOf(method)
                val queue = ArrayDeque(listOf(method))
                while (queue.isNotEmpty()) {
                    val next = queue.removeFirst()
                    throwsBy[next].orEmpty().forEach { expose(it, internalMethod, thrown = true) }
                    for (called in callsBy[next].orEmpty()) if (seen.add(called)) queue += called
                }
            }
        }

        /** Whether a member with [memberAccess] is part of the API: a public or protected, not synthetic, member of an API class. */
        fun isApi(memberAccess: Int) = api && memberAccess and (Opcodes.ACC_PUBLIC or Opcodes.ACC_PROTECTED) != 0 &&
            memberAccess and Opcodes.ACC_SYNTHETIC == 0

        fun expose(target: String, internalMember: Boolean, thrown: Boolean = false) {
            val key = topLevel(owner) to topLevel(target)
            val level = if (internalMember || internal) Exposure.INTERNAL else if (thrown) Exposure.THROWN else Exposure.PUBLIC
            exposures.merge(key, level) { a, b -> maxOf(a, b) }
        }

        private fun annotate(descriptor: String) {
            annotations.getOrPut(topLevel(owner)) { mutableSetOf() } += Type.getType(descriptor).className
        }

        /** References [member]'s annotation type, and every class literal or enum among its values. */
        fun annotationUse(member: String, descriptor: String): AnnotationVisitor {
            types(Type.getType(descriptor)).forEach { add(member, it, "", ReferenceKind.CALL) }
            return ValueCollector(member)
        }

        private inner class ValueCollector(private val member: String) : AnnotationVisitor(Opcodes.ASM9) {
            override fun visit(name: String?, value: Any?) {
                if (value is Type) types(value).forEach { add(member, it, "", ReferenceKind.CALL) }
            }

            override fun visitEnum(name: String?, descriptor: String, value: String) =
                types(Type.getType(descriptor)).forEach { add(member, it, value, ReferenceKind.CALL) }

            override fun visitAnnotation(name: String?, descriptor: String) = annotationUse(member, descriptor)

            override fun visitArray(name: String?): AnnotationVisitor = this
        }

        override fun visitField(access: Int, name: String, descriptor: String, signature: String?, value: Any?): FieldVisitor {
            val named = types(Type.getType(descriptor)) + signatureTypes(signature)
            named.forEach { add(name, it, "", ReferenceKind.CALL) }
            val exposed = isApi(access)
            val static = access and Opcodes.ACC_STATIC != 0 && access and Opcodes.ACC_FINAL != 0
            when {
                static && value != null -> constants++
                // A Kotlin object's own instance field is boilerplate.
                static && name == "INSTANCE" -> Unit
                else -> onlyConstants = false
            }
            return object : FieldVisitor(Opcodes.ASM9) {
                var internalField = false

                override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor {
                    if (isInternalMarker(descriptor)) internalField = true
                    return annotationUse(name, descriptor)
                }

                override fun visitEnd() {
                    if (exposed) named.forEach { expose(it, internalField) }
                }
            }
        }

        override fun visitMethod(
            access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?,
        ): MethodVisitor {
            val method = Type.getMethodType(descriptor)
            val named = (method.argumentTypes.toList() + method.returnType).flatMap(::types) + exceptions.orEmpty() + signatureTypes(signature)
            named.forEach { add(name, it, "", ReferenceKind.CALL) }
            if (name != "<init>" && name != "<clinit>") onlyConstants = false
            if (name != "<init>" && name != "<clinit>" && access and Opcodes.ACC_SYNTHETIC == 0) declared += name
            if (name == "component1") hasComponent1 = true
            if (name == "copy") hasCopy = true
            if (name == "main" && descriptor == "([Ljava/lang/String;)V" && access and Opcodes.ACC_STATIC != 0) {
                mains += topLevel(owner)
            }
            return MethodCollector(name, if (isApi(access)) named else emptyList(), isApi(access), name + descriptor)
        }

        /** [signature]: the types an API method's signature names, exposed at [visitEnd] once its annotations are known. */
        private inner class MethodCollector(
            private val method: String, private val signature: List<String> = emptyList(), private val api: Boolean = false,
            private val key: String = method,
        ) : MethodVisitor(Opcodes.ASM9) {
            private var internalMethod = false

            /** Objects created and not yet constructed, and the last one constructed: what an `athrow` right after throws. */
            private val creating = ArrayDeque<String>()
            private var constructed: String? = null
            private val thrown = mutableSetOf<String>()

            override fun visitInsn(opcode: Int) {
                if (opcode == Opcodes.ATHROW) constructed?.let { thrown += it }
                constructed = null
            }

            override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor {
                if (visible) annotate(descriptor)
                if (isInternalMarker(descriptor)) internalMethod = true
                return annotationUse(method, descriptor)
            }

            override fun visitEnd() {
                signature.forEach { expose(it, internalMethod) }
                if (thrown.isNotEmpty()) throwsBy[key] = thrown
                if (api) apiMethods[key] = internalMethod
            }

            override fun visitParameterAnnotation(parameter: Int, descriptor: String, visible: Boolean) =
                annotationUse(method, descriptor)

            override fun visitMethodInsn(opcode: Int, owner: String, name: String, descriptor: String, isInterface: Boolean) {
                addOwner(owner, name, ReferenceKind.CALL)
                if (owner == this@Collector.owner) callsBy.getOrPut(key) { HashSet() } += name + descriptor
                constructed = if (opcode == Opcodes.INVOKESPECIAL && name == "<init>" && creating.lastOrNull() == owner) creating.removeLast() else null
            }

            override fun visitFieldInsn(opcode: Int, owner: String, name: String, descriptor: String) =
                addOwner(owner, name, ReferenceKind.CALL)

            override fun visitTypeInsn(opcode: Int, type: String) {
                if (opcode == Opcodes.NEW) creating += type
                val kind = if (opcode == Opcodes.NEW) ReferenceKind.INSTANTIATE else ReferenceKind.CALL
                types(Type.getObjectType(type)).forEach { add(method, it, "", kind) }
            }

            override fun visitLdcInsn(value: Any?) {
                if (value is Type) types(value).forEach { add(method, it, "", ReferenceKind.CALL) }
            }

            override fun visitInvokeDynamicInsn(name: String, descriptor: String, bootstrap: Handle, vararg arguments: Any?) {
                arguments.filterIsInstance<Handle>().forEach { addOwner(it.owner, it.name, ReferenceKind.CALL) }
            }

            override fun visitMultiANewArrayInsn(descriptor: String, numDimensions: Int) {
                types(Type.getType(descriptor)).forEach { add(method, it, "", ReferenceKind.INSTANTIATE) }
            }

            override fun visitTryCatchBlock(start: Label?, end: Label?, handler: Label?, type: String?) {
                type?.let { add(method, it, "", ReferenceKind.CALL) }
            }

            private fun addOwner(target: String, name: String, kind: ReferenceKind) {
                // Array types own methods such as clone(); they name no class of ours.
                if (target.startsWith("[")) return types(Type.getType(target)).forEach { add(method, it, "", kind) }
                add(method, target, name, kind)
            }
        }

        /** The classes a generic signature names, type arguments included (`List<Foo>` → `java/util/List`, `Foo`). */
        private fun signatureTypes(signature: String?): List<String> {
            if (signature == null) return emptyList()
            val names = mutableListOf<String>()
            SignatureReader(signature).accept(object : SignatureVisitor(Opcodes.ASM9) {
                override fun visitClassType(name: String) {
                    names += name
                }

                // An inner class in a signature continues its outer one: `Outer<T>.Inner` names `Outer$Inner`.
                override fun visitInnerClassType(name: String) {
                    names += names.last() + "$" + name
                }
            })
            return names
        }

        /** The internal names of the classes [type] mentions: itself, or an array's element. */
        private fun types(type: Type): List<String> {
            val element = if (type.sort == Type.ARRAY) type.elementType else type
            return if (element.sort == Type.OBJECT) listOf(element.internalName) else emptyList()
        }

        private fun add(fromMember: String, target: String, toMember: String, kind: ReferenceKind) {
            references += Reference(
                fromClass = topLevel(owner),
                fromMember = memberOf(owner, fromMember),
                toClass = topLevel(target),
                toMember = memberOf(target, toMember),
                kind = kind,
                generated = isGenerated(owner),
            )
        }
    }
}
