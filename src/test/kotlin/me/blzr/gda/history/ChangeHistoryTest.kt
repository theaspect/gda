package me.blzr.gda.history

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ChangeHistoryTest {
    @Test
    fun `counts the commits touching each main source file, by its path under the source root`() {
        val log = listOf(
            "@", "", "lib/src/main/kotlin/com/x/Foo.kt", "lib/src/test/kotlin/com/x/FooTest.kt",
            "@", "", "lib/src/main/kotlin/com/x/Foo.kt", "app/src/main/java/com/y/Bar.java", "README.md",
        ).joinToString("\n")

        assertEquals(mapOf("com/x/Foo.kt" to 2, "com/y/Bar.java" to 1), ChangeHistory.count(log))
    }
}
