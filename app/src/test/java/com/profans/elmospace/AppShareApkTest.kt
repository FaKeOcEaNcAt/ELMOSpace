package com.profans.elmospace

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppShareApkTest {
    private val tag = "Beta\u6d4b\u8bd5\u7248V0.3.0"
    private val apkName = "ElmoSpace-Beta-V0.3.0-Build2612062030.apk"
    private val url = "${AppUpdateManager.GITHUB_RELEASES_URL}/download/" +
        "Beta%E6%B5%8B%E8%AF%95%E7%89%88V0.3.0/$apkName"

    @Test
    fun acceptsEncodedGitHubDownloadForThisRelease() {
        assertTrue(AppUpdateManager.isOwnReleaseApkUrl(url, tag, apkName))
    }

    @Test
    fun rejectsDownloadsFromAnotherRepositoryOrHost() {
        assertFalse(AppUpdateManager.isOwnReleaseApkUrl(url.replace("/ELMOSpace/", "/LightXG/"), tag, apkName))
        assertFalse(AppUpdateManager.isOwnReleaseApkUrl(url.replace("github.com", "github.com.example"), tag, apkName))
    }

    @Test
    fun rejectsMismatchedReleaseAndAsset() {
        assertFalse(AppUpdateManager.isOwnReleaseApkUrl(url, "BetaV0.3.1", apkName))
        assertFalse(AppUpdateManager.isOwnReleaseApkUrl(url, tag, "unrelated.apk"))
        assertFalse(AppUpdateManager.isOwnReleaseApkUrl(url, tag, "checksum.txt"))
    }
}
