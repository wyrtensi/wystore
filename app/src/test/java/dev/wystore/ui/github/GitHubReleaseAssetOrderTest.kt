package dev.wystore.ui.github

import dev.wystore.data.GitHubAsset
import dev.wystore.data.GitHubRelease
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubReleaseAssetOrderTest {

    private fun asset(id: Long, name: String, size: Long = 10_000_000L) = GitHubAsset(
        id = id,
        name = name,
        sizeBytes = size,
        downloadUrl = "https://example.test/$name",
        digest = null
    )

    private fun release(assets: List<GitHubAsset>) = GitHubRelease(
        id = 1L,
        tagName = "v1.0.0",
        title = "v1.0.0",
        description = "",
        publishedAt = "2026-01-01T00:00:00Z",
        prerelease = false,
        assets = assets
    )

    @Test
    fun `places best compatible ABI asset first while keeping other assets in published order`() {
        val x86 = asset(1L, "app-x86_64-release.apk")
        val v7 = asset(2L, "app-armeabi-v7a-release.apk")
        val arm64 = asset(3L, "app-arm64-v8a-release.apk")
        val universal = asset(4L, "app-universal-release.apk")

        val result = GitHubReleaseAssetOrder.order(
            release = release(listOf(x86, v7, arm64, universal)),
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
            deviceSdk = 34
        )

        assertEquals(3L, result.recommendedAssetId)
        assertEquals(listOf(arm64, x86, v7, universal), result.assets)
    }

    @Test
    fun `returns original list with null recommended id when no compatible APK exists`() {
        val empty = GitHubReleaseAssetOrder.order(
            release = release(emptyList()),
            supportedAbis = listOf("arm64-v8a"),
            deviceSdk = 34
        )
        assertNull(empty.recommendedAssetId)
        assertEquals(emptyList<GitHubAsset>(), empty.assets)
    }
}
