package dev.wystore.ui.github

import dev.wystore.data.GitHubRepository
import dev.wystore.data.GitHubRepositoryParser

/** Live validation state for the streamlined Add GitHub Repository input. */
sealed interface GitHubInputState {
    data object Empty : GitHubInputState
    data class ValidNew(val repository: GitHubRepository) : GitHubInputState
    data class AlreadySaved(val repository: GitHubRepository) : GitHubInputState
    data object Invalid : GitHubInputState
}

object GitHubInputPolicy {

    fun evaluate(
        rawInput: String,
        savedRepositories: List<GitHubRepository>
    ): GitHubInputState {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return GitHubInputState.Empty
        val parsed = GitHubRepositoryParser.parseOrNull(trimmed) ?: return GitHubInputState.Invalid
        val alreadySaved = savedRepositories.any {
            it.owner.equals(parsed.owner, ignoreCase = true) &&
                it.name.equals(parsed.name, ignoreCase = true)
        }
        return if (alreadySaved) GitHubInputState.AlreadySaved(parsed)
        else GitHubInputState.ValidNew(parsed)
    }
}
