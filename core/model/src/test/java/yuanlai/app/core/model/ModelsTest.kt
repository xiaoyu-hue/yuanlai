package yuanlai.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelsTest {
    @Test
    fun `parse full name and github url`() {
        assertEquals("owner", RepoFullName.parseOrNull("owner/repo")?.owner)
        assertEquals(
            "owner/repo",
            RepoFullName.parseOrNull("https://github.com/owner/repo")?.value,
        )
        assertEquals(
            "owner/repo",
            RepoFullName.parseOrNull("https://github.com/owner/repo.git")?.value,
        )
    }

    @Test
    fun `reject invalid full name`() {
        assertNull(RepoFullName.parseOrNull("justname"))
        assertNull(RepoFullName.parseOrNull("a/b/c"))
        assertNull(RepoFullName.parseOrNull(""))
    }
}
