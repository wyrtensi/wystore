package dev.wystore.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class GitHubRepositoryParserTest {

    @Test
    fun parsesSlugsBareHostAndReleaseUrls() {
        val expected = GitHubRepository("TeamNewPipe", "NewPipe")
        val inputs = listOf(
            "TeamNewPipe/NewPipe",
            "  TeamNewPipe/NewPipe  ",
            "TeamNewPipe/NewPipe/",
            "TeamNewPipe/NewPipe.git",
            "TeamNewPipe/NewPipe.git/",
            "TeamNewPipe/NewPipe?tab=readme-ov-file#install",
            "github.com/TeamNewPipe/NewPipe",
            "www.github.com/TeamNewPipe/NewPipe/releases",
            "m.github.com/TeamNewPipe/NewPipe/",
            "http://github.com/TeamNewPipe/NewPipe",
            "http://www.github.com/TeamNewPipe/NewPipe/releases/latest",
            "http://m.github.com/TeamNewPipe/NewPipe.git",
            "HTTP://GITHUB.COM/TeamNewPipe/NewPipe/",
            "https://github.com/TeamNewPipe/NewPipe",
            "https://www.github.com/TeamNewPipe/NewPipe/",
            "https://m.github.com/TeamNewPipe/NewPipe",
            "https://github.com/TeamNewPipe/NewPipe.git",
            "https://github.com/TeamNewPipe/NewPipe/releases",
            "https://github.com/TeamNewPipe/NewPipe/releases/latest",
            "https://github.com/TeamNewPipe/NewPipe/releases/tag/v0.27.0",
            "https://github.com/TeamNewPipe/NewPipe/releases/download/v0.27.0/NewPipe_v0.27.0.apk",
            "https://github.com/TeamNewPipe/NewPipe?tab=readme-ov-file#install",
            "https://github.com/TeamNewPipe/NewPipe,",
            "https://github.com/TeamNewPipe/NewPipe);",
            "TeamNewPipe/NewPipe,"
        )
        inputs.forEach { input ->
            assertEquals("Failed to parse: $input", expected, GitHubRepositoryParser.parse(input))
        }
        assertEquals(
            GitHubRepository("owner", "repo.android"),
            GitHubRepositoryParser.parse("https://github.com/owner/repo.android")
        )
    }

    @Test
    fun rejectsUnsafeOrInvalidInputs() {
        val invalid = listOf(
            "",
            "   ",
            "onlyowner",
            "ftp://github.com/owner/repo",
            "http://gitlab.com/owner/repo",
            "http://github.com.evil.test/owner/repo",
            "http://user:pass@github.com/owner/repo",
            "http://github.com:8443/owner/repo",
            "https://gitlab.com/owner/repo",
            "https://github.com.evil.test/owner/repo",
            "https://user:pass@github.com/owner/repo",
            "https://github.com:8443/owner/repo",
            "https://github.com/onlyowner",
            "https://github.com/owner/repo/unknown-subpath",
            "owner/repo with space"
        )
        invalid.forEach { input ->
            assertNull("Expected null for $input", GitHubRepositoryParser.parseOrNull(input))
            assertThrows("Expected rejection for $input", SourceFormatException::class.java) {
                GitHubRepositoryParser.parse(input)
            }
        }
    }
}
