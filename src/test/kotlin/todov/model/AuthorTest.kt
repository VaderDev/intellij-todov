package todov.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AuthorTest {
    private fun formats(author: Author) = AuthorFormat.entries.map { it.format(author) }

    @Test
    fun formatsShowTheirParts() {
        assertEquals(
            listOf("Ann Lee [annie]", "ann@x.org", "Ann Lee [annie] <ann@x.org>", "annie"),
            formats(Author("Ann Lee [annie]", "ann@x.org")),
        )
    }

    @Test
    fun formatsFallBackToTheName() {
        assertEquals(listOf("Bob", "Bob", "Bob", "Bob"), formats(Author("Bob")))
    }

    @Test
    fun emptyBracketsGiveTheName() {
        assertEquals("Ann []", Author("Ann []").nickname)
    }
}
