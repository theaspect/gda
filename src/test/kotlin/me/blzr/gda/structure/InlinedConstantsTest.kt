package me.blzr.gda.structure

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Uses of inlined constants, which the bytecode can't show, found in the sources. */
class InlinedConstantsTest {
    private val sources = mapOf(
        // Holders: an object with constants (and code), a file with a top-level constant, a Java class.
        "a/Codes.kt" to "package a\n\nobject Codes {\n    const val DOMAIN = \"x\"\n    fun describe() = DOMAIN\n}\n",
        "a/Limits.kt" to "package a\n\nconst val MAX_ROWS = 10\n\nclass Limits\n",
        "j/Names.java" to "package j;\n\npublic class Names {\n    public static final String NAME = \"n\";\n}\n",
        // Users: by import of the holder, by import of a top-level constant, in the same package, from Java.
        "b/Link.kt" to "package b\n\nimport a.Codes\n\nclass Link { val d = Codes.DOMAIN }\n",
        "b/Export.kt" to "package b\n\nimport a.MAX_ROWS\n\nclass Export { val n = MAX_ROWS }\n",
        "a/Report.kt" to "package a\n\nclass Report { val d = Codes.DOMAIN }\n",
        "c/Use.java" to "package c;\n\nimport j.Names;\n\nclass Use { String n = Names.NAME; }\n",
        // Not a use: another package's `Codes` without an import.
        "d/Other.kt" to "package d\n\nclass Other { val d = Codes.DOMAIN }\n",
    )
    private val classesOf = mapOf(
        "a/Codes.kt" to listOf("a.Codes"), "a/Limits.kt" to listOf("a.Limits"), "j/Names.java" to listOf("j.Names"),
        "b/Link.kt" to listOf("b.Link"), "b/Export.kt" to listOf("b.Export"), "a/Report.kt" to listOf("a.Report"),
        "c/Use.java" to listOf("c.Use"), "d/Other.kt" to listOf("d.Other"),
    )

    @Test
    fun `finds the users of inlined constants by import, top-level import and same package`() {
        assertEquals(
            mapOf(
                ("b.Link" to "a.Codes") to 1,
                ("b.Export" to "a.Limits") to 1,
                ("a.Report" to "a.Codes") to 1,
                ("c.Use" to "j.Names") to 1,
            ),
            InlinedConstants.find(sources, classesOf),
        )
    }

    @Test
    fun `finds a companion object's constant, imported or named through Companion`() {
        val sources = mapOf(
            "h/Phone.kt" to "package h\n\nclass Phone(val n: String) {\n    companion object {\n        const val ERROR = \"bad\"\n    }\n}\n",
            "u/Config.kt" to "package u\n\nimport h.Phone.Companion.ERROR\n\nclass Config { val e = ERROR }\n",
            "u/Check.kt" to "package u\n\nimport h.Phone\n\nclass Check { val e = Phone.Companion.ERROR }\n",
        )
        val classesOf = mapOf("h/Phone.kt" to listOf("h.Phone"), "u/Config.kt" to listOf("u.Config"), "u/Check.kt" to listOf("u.Check"))

        assertEquals(mapOf(("u.Config" to "h.Phone") to 1, ("u.Check" to "h.Phone") to 1), InlinedConstants.find(sources, classesOf))
    }

    @Test
    fun `counts an enum entry's name as an inlined constant, credited to the file's main class`() {
        val sources = mapOf(
            "e/Kind.kt" to "package e\n\nenum class Kind { BPAY, CARD }\n",
            "p/Line.kt" to "package p\n\nimport e.Kind\n\nclass Line { val k = Kind.BPAY.name }\nclass Helper\n",
        )
        val classesOf = mapOf("e/Kind.kt" to listOf("e.Kind"), "p/Line.kt" to listOf("p.Line", "p.Helper"))

        assertEquals(mapOf(("p.Line" to "e.Kind") to 1), InlinedConstants.find(sources, classesOf))
    }
}
