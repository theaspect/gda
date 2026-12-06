package me.blzr.gda.mcp

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** The MCP server's JSON (D118). */
class JsonTest {
    @Test
    fun `parses nested objects, arrays and literals`() {
        val parsed = Json.parse(""" { "a": [1, -2.5, true, false, null], "b": {"c": "d"}, "e": [] , "f": {} } """)
        assertEquals(mapOf("a" to listOf(1L, -2.5, true, false, null), "b" to mapOf("c" to "d"), "e" to emptyList<Any?>(), "f" to emptyMap<String, Any?>()), parsed)
    }

    @Test
    fun `reads escapes and numbers`() {
        assertEquals("a\"b\\c/d\ne\tf\u0001é", Json.parse(""""a\"b\\c\/d\ne\tf\u0001é""""))
        assertEquals(1.5e3, Json.parse("1.5e3"))
        assertEquals(12345678901L, Json.parse("12345678901"))
        assertEquals(0L, Json.parse("0"))
    }

    @Test
    fun `writes escapes, control characters and numbers`() {
        assertEquals(""""q\"\\\n\r\t\u0001"""", Json.write("q\"\\\n\r\t\u0001"))
        assertEquals("""{"n":3,"d":2.5,"w":4,"l":[null,true]}""", Json.write(mapOf("n" to 3, "d" to 2.5, "w" to 4.0, "l" to listOf(null, true))))
    }

    @Test
    fun `round-trips a request`() {
        val text = """{"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"x","arguments":{"s":"line\nnext","k":[1,2]}}}"""
        assertEquals(text, Json.write(Json.parse(text)))
    }

    @Test
    fun `rejects malformed text`() {
        assertThrows<Json.ParseException> { Json.parse("{\"a\":") }
        assertThrows<Json.ParseException> { Json.parse("[1,]") }
        assertThrows<Json.ParseException> { Json.parse("{} x") }
        assertThrows<Json.ParseException> { Json.parse("\"open") }
    }
}
