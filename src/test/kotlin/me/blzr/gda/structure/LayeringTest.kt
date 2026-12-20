package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LayeringTest {
    @Test
    fun `layers naming packages find the package references going up (SB5)`() {
        val bytecode = mapOf(":" to Bytecode(
            setOf("com.example.core.Order", "com.example.cli.Main"),
            listOf(
                Reference("com.example.core.Order", "print", "com.example.cli.Main", "show", ReferenceKind.CALL, count = 2),
                Reference("com.example.cli.Main", "main", "com.example.core.Order", "<init>", ReferenceKind.CALL),
            ),
        ))

        val upward = Layering.find(bytecode, listOf(listOf("com.example.core"), listOf("com.example.cli")))

        assertEquals(listOf("com.example.core" to "com.example.cli"), upward.map { it.from to it.to })
        assertEquals(2, upward.single().weight)
    }
}
