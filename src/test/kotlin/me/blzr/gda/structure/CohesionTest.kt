package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Cohesion inside a class: groups of methods sharing no field and calling each other not at all. */
class CohesionTest {
    private fun ref(fromMember: String, toClass: String, toMember: String) =
        Reference("x.Service", fromMember, toClass, toMember, ReferenceKind.CALL)

    @Test
    fun `splits a class whose method groups share nothing, and lists each group's outside classes`() {
        val references = listOf(
            // Group 1: export and exportRow share the field rows; export calls x.Excel.
            ref("export", "x.Service", "rows"), ref("exportRow", "x.Service", "rows"), ref("export", "x.Excel", "write"),
            // Group 2: sync calls syncOne; syncOne calls x.Api.
            ref("sync", "x.Service", "syncOne"), ref("syncOne", "x.Api", "get"),
            // A field declaration (no member) and a getter: not methods.
            ref("rows", "java.util.List", ""), ref("getRows", "x.Service", "rows"),
        )
        val bytecode = mapOf(":a" to Bytecode(setOf("x.Service", "x.Excel", "x.Api"), references))

        val splits = Cohesion.find(bytecode)

        assertEquals(
            listOf(Cohesion.Split("x.Service", listOf(
                Cohesion.Group(listOf("export", "exportRow"), setOf("x.Excel")),
                Cohesion.Group(listOf("sync", "syncOne"), setOf("x.Api")),
            ))),
            splits,
        )
    }
}
