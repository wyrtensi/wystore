package dev.wystore.ui.github

import dev.wystore.data.GitHubRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class GitHubInputPolicyTest {

    private val saved = listOf(GitHubRepository("TeamNewPipe", "NewPipe"))

    @Test
    fun emptyInputReturnsEmptyState() {
        assertEquals(GitHubInputState.Empty, GitHubInputPolicy.evaluate("", saved))
        assertEquals(GitHubInputState.Empty, GitHubInputPolicy.evaluate("   ", saved))
    }

    @Test
    fun validShorthandAndUrlReturnValidNew() {
        assertEquals(
            GitHubInputState.ValidNew(GitHubRepository("romanvht", "ByeDPIAndroid")),
            GitHubInputPolicy.evaluate("romanvht/ByeDPIAndroid", saved)
        )
        assertEquals(
            GitHubInputState.ValidNew(GitHubRepository("romanvht", "ByeDPIAndroid")),
            GitHubInputPolicy.evaluate("https://github.com/romanvht/ByeDPIAndroid/releases", saved)
        )
    }

    @Test
    fun existingRepoMatchesCaseInsensitivelyAsAlreadySaved() {
        assertEquals(
            GitHubInputState.AlreadySaved(GitHubRepository("teamnewpipe", "newpipe")),
            GitHubInputPolicy.evaluate("teamnewpipe/newpipe", saved)
        )
    }

    @Test
    fun malformedOrNonGitHubInputReturnsInvalid() {
        assertEquals(GitHubInputState.Invalid, GitHubInputPolicy.evaluate("just-a-word", saved))
        assertEquals(GitHubInputState.Invalid, GitHubInputPolicy.evaluate("https://gitlab.com/a/b", saved))
        assertEquals(GitHubInputState.Invalid, GitHubInputPolicy.evaluate("https://github.com/onlyowner", saved))
    }
}
