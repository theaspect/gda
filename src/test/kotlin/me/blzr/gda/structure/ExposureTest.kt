package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import java.io.File

/**
 * M8 b (D200): how far a class reference shows in the API, read from the bytecode. A published library can cut a
 * reference in a method body or a private member's signature in a minor release, one in an `@Internal` signature
 * with a note, one in a public signature or a supertype only in a major release.
 */
class ExposureTest {
    private fun write(dir: File, name: String, access: Int, superName: String = "java/lang/Object", body: ClassWriter.() -> Unit = {}) {
        val writer = ClassWriter(0)
        writer.visit(Opcodes.V17, access, name, null, superName, null)
        writer.body()
        writer.visitEnd()
        File(dir, "$name.class").apply { parentFile.mkdirs() }.writeBytes(writer.toByteArray())
    }

    private fun ClassWriter.method(access: Int, name: String, descriptor: String, internal: Boolean = false, calls: String? = null) {
        val method = visitMethod(access, name, descriptor, null, null)
        if (internal) method.visitAnnotation("Lcom/example/util/Internal;", true).visitEnd()
        method.visitCode()
        if (calls != null) method.visitMethodInsn(Opcodes.INVOKESTATIC, calls, "help", "()V", false)
        method.visitInsn(Opcodes.RETURN)
        method.visitMaxs(0, 4)
        method.visitEnd()
    }

    @Test
    fun `a public signature and a supertype are public, an internal one internal, a body or a private member nothing`(@TempDir dir: File) {
        write(dir, "com/example/Api", Opcodes.ACC_PUBLIC, superName = "com/example/Base") {
            method(Opcodes.ACC_PUBLIC, "open", "(Lcom/example/Target;)V")
            method(Opcodes.ACC_PUBLIC, "peek", "(Lcom/example/Peek;)V", internal = true)
            method(Opcodes.ACC_PRIVATE, "hidden", "(Lcom/example/Hidden;)V")
            method(Opcodes.ACC_PUBLIC, "run", "()V", calls = "com/example/Body")
        }
        write(dir, "com/example/Quiet", 0) { method(Opcodes.ACC_PUBLIC, "open", "(Lcom/example/Target;)V") }

        val exposures = BytecodeReader.read(listOf(dir)).exposures

        assertEquals(
            mapOf(
                ("com.example.Api" to "com.example.Base") to Exposure.PUBLIC,
                ("com.example.Api" to "com.example.Target") to Exposure.PUBLIC,
                ("com.example.Api" to "com.example.Peek") to Exposure.INTERNAL,
            ),
            // The package-private class's public method is no API; the JDK's types are no cut candidate.
            exposures.filterKeys { !it.second.startsWith("java.") },
        )
    }

    @Test
    fun `an exception an API member creates and throws reaches its callers, a private member's or a wrapped cause doesn't`(@TempDir dir: File) {
        fun ClassWriter.throwing(access: Int, name: String, thrown: String, cause: String? = null) {
            val method = visitMethod(access, name, "()V", null, null)
            method.visitCode()
            method.visitTypeInsn(Opcodes.NEW, thrown)
            method.visitInsn(Opcodes.DUP)
            if (cause != null) {
                method.visitTypeInsn(Opcodes.NEW, cause)
                method.visitInsn(Opcodes.DUP)
                method.visitMethodInsn(Opcodes.INVOKESPECIAL, cause, "<init>", "()V", false)
                method.visitMethodInsn(Opcodes.INVOKESPECIAL, thrown, "<init>", "(Ljava/lang/Throwable;)V", false)
            } else method.visitMethodInsn(Opcodes.INVOKESPECIAL, thrown, "<init>", "()V", false)
            method.visitInsn(Opcodes.ATHROW)
            method.visitMaxs(4, 1)
            method.visitEnd()
        }
        write(dir, "com/example/Reader", Opcodes.ACC_PUBLIC) {
            throwing(Opcodes.ACC_PUBLIC, "open", "com/example/OldFormatException", cause = "com/example/Detail")
            throwing(Opcodes.ACC_PRIVATE, "check", "com/example/QuietException")
            // A public method delegating to a private one that throws: the exception reaches its callers.
            throwing(Opcodes.ACC_PRIVATE, "help", "com/example/LegacyException")
            method(Opcodes.ACC_PUBLIC, "load", "()V", calls = "com/example/Reader")
        }

        val exposures = BytecodeReader.read(listOf(dir)).exposures.filterKeys { !it.second.startsWith("java.") }

        assertEquals(
            mapOf(
                ("com.example.Reader" to "com.example.OldFormatException") to Exposure.THROWN,
                ("com.example.Reader" to "com.example.LegacyException") to Exposure.THROWN,
            ),
            exposures,
        )
    }

    @Test
    fun `the worst site wins, and a cache round trip keeps it`(@TempDir dir: File) {
        write(dir, "com/example/Api", Opcodes.ACC_PUBLIC) {
            method(Opcodes.ACC_PUBLIC, "peek", "(Lcom/example/Target;)V", internal = true)
            method(Opcodes.ACC_PUBLIC, "open", "()Lcom/example/Target;")
        }
        val read = BytecodeReader.read(listOf(dir))
        assertEquals(Exposure.PUBLIC, read.exposures["com.example.Api" to "com.example.Target"])

        val project = me.blzr.gda.model.ProjectInfo(":lib", emptyList(), emptyMap(), listOf(dir))
        val file = File(dir, "cache.tsv")
        StructureCache.save(file, StructureCache.Read(listOf(project), mapOf(":lib" to read), emptyMap()))
        val loaded = StructureCache.load(file).bytecode.getValue(":lib")
        assertEquals(read.exposures, loaded.exposures)
        // D201: each class's class files' size, kept too.
        assertEquals(File(dir, "com/example/Api.class").length(), read.classBytes["com.example.Api"])
        assertEquals(read.classBytes, loaded.classBytes)
    }
}
