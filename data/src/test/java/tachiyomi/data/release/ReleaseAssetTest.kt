package tachiyomi.data.release

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ReleaseAssetTest {
    private val repo = "greenpersonal/kazuma"
    private val prefix = "https://github.com/$repo/releases/download/v1.2.0/"
    private fun asset(name: String) = GitHubAsset(name, prefix + name)
    private fun release(vararg files: GitHubAsset) = GithubRelease("v1.2.0", null, "", files.toList())

    @Test
    fun choosesExactAbiInDeviceOrderThenUniversal() {
        val universal = asset("kazuma-v1.2.0.apk")
        val x86 = asset("kazuma-x86-v1.2.0.apk")
        val x64 = asset("kazuma-x86_64-v1.2.0.apk")
        val all = release(universal, x86, x64, asset("checksums.txt"))
        all.apkUrl(repo, listOf("x86_64", "x86"), false) shouldBe x64.downloadLink
        all.apkUrl(repo, listOf("arm64-v8a", "x86"), false) shouldBe x86.downloadLink
        all.apkUrl(repo, listOf("armeabi-v7a"), false) shouldBe universal.downloadLink
        all.apkUrl(repo, emptyList(), true) shouldBe null
    }

    @Test
    fun ignoresUnrelatedAssets() {
        release(
            asset("kazuma-x86_64-v1.2.0.apk"),
            asset("kazuma-v1.2.0.apk.sha256"),
            asset("kazuma-x86-v1.1.0.apk"),
            GitHubAsset("kazuma-v1.2.0.apk", "https://example.com/other.apk"),
        ).apkUrl(repo, listOf("x86"), false) shouldBe null
    }
}
