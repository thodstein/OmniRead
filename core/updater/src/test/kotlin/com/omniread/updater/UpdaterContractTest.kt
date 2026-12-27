package com.omniread.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class UpdaterContractTest {
    private class FakeTransport(
        private val responses: MutableMap<String, HttpResponse>,
        private val downloads: MutableMap<String, ByteArray> = mutableMapOf(),
    ) : HttpTransport {
        val progress = mutableListOf<Pair<Long, Long>>()

        override fun get(
            url: String,
            headers: Map<String, String>,
        ): HttpResponse = responses[url] ?: HttpResponse(404, emptyMap())

        override fun download(
            url: String,
            headers: Map<String, String>,
            onProgress: (Long, Long) -> Unit,
        ): ByteArray {
            val data = downloads[url] ?: error("no download fixture for $url")
            onProgress(data.size.toLong() / 2, data.size.toLong())
            onProgress(data.size.toLong(), data.size.toLong())
            progress += data.size.toLong() to data.size.toLong()
            return data
        }
    }

    private fun releaseJson(
        tag: String,
        prerelease: Boolean = false,
    ): String =
        """
        {"tag_name":"$tag","name":"OmniRead $tag","body":"Notes for $tag","published_at":"2026-12-28T00:00:00Z","prerelease":$prerelease,"draft":false,
         "html_url":"https://github.com/thodstein/OmniRead/releases/tag/$tag",
         "assets":[
           {"name":"OmniRead-arm64-v8a.apk","browser_download_url":"https://dl.example/arm64.apk","size":4,"content_type":"application/vnd.android.package-archive"},
           {"name":"OmniRead-eink-lite.apk","browser_download_url":"https://dl.example/eink.apk","size":4,"content_type":"application/vnd.android.package-archive"},
           {"name":"OmniRead-universal.apk","browser_download_url":"https://dl.example/universal.apk","size":4,"content_type":"application/vnd.android.package-archive"},
           {"name":"SHA256SUMS.txt","browser_download_url":"https://dl.example/SHA256SUMS.txt","size":40,"content_type":"text/plain"}
         ]}
        """.trimIndent()

    @Test fun `semver ordering handles releases and prereleases`() {
        assertTrue(SemVer.parse("v0.2.0")!! > SemVer.parse("0.1.0-bootstrap")!!)
        assertTrue(SemVer.parse("1.0.0")!! > SemVer.parse("1.0.0-rc.1")!!)
        assertTrue(SemVer.parse("1.0.0-rc.2")!! > SemVer.parse("1.0.0-rc.1")!!)
        assertEquals(SemVer(0, 1, 0, null), SemVer.parse("v0.1.0"))
        assertNull(SemVer.parse("not-a-version"))
    }

    @Test fun `asset selector picks flavor specific apk`() {
        val assets =
            listOf(
                ReleaseAsset(AssetSelector.APK_ARM64, "https://dl.example/arm64.apk", 4, ""),
                ReleaseAsset(AssetSelector.APK_EINK_LITE, "https://dl.example/eink.apk", 4, ""),
                ReleaseAsset(AssetSelector.APK_UNIVERSAL, "https://dl.example/universal.apk", 4, ""),
            )
        assertEquals(AssetSelector.APK_EINK_LITE, AssetSelector.selectApk(assets, Edition.EINK_LITE, Abi.ARMEABI_V7A)?.name)
        assertEquals(AssetSelector.APK_ARM64, AssetSelector.selectApk(assets, Edition.FULL, Abi.ARM64_V8A)?.name)
        assertEquals(AssetSelector.APK_UNIVERSAL, AssetSelector.selectApk(assets.drop(1), Edition.FULL, Abi.ARM64_V8A)?.name)
    }

    @Test fun `checker reports available update with etag pass-through`() {
        val url = "https://api.github.com/repos/thodstein/OmniRead/releases/latest"
        val t = FakeTransport(mutableMapOf(url to HttpResponse(200, mapOf("ETag" to "\"abc\""), releaseJson("v0.2.0").encodeToByteArray())))
        val (status, etag) = UpdateChecker(t, currentVersion = "0.1.0-bootstrap").check()
        assertTrue(status is UpdateStatus.Available)
        assertEquals("\"abc\"", etag)
        val avail = status as UpdateStatus.Available
        assertEquals(AssetSelector.APK_ARM64, avail.apk.name)
        assertEquals(AssetSelector.SUMS, avail.sums?.name)

        val (cached, _) =
            UpdateChecker(
                FakeTransport(mutableMapOf(url to HttpResponse(304, emptyMap()))),
                currentVersion = "0.1.0-bootstrap",
            ).check(etag = "\"abc\"")
        assertEquals(UpdateStatus.UpToDate, cached)
    }

    @Test fun `checker ignores same or older version and prereleases`() {
        val url = "https://api.github.com/repos/thodstein/OmniRead/releases/latest"
        val same = FakeTransport(mutableMapOf(url to HttpResponse(200, emptyMap(), releaseJson("v0.1.0").encodeToByteArray())))
        assertEquals(UpdateStatus.UpToDate, UpdateChecker(same, currentVersion = "0.1.0-bootstrap").check().first)
        val pre =
            FakeTransport(
                mutableMapOf(
                    url to HttpResponse(200, emptyMap(), releaseJson("v0.2.0-rc.1", prerelease = true).encodeToByteArray()),
                ),
            )
        assertEquals(UpdateStatus.UpToDate, UpdateChecker(pre, currentVersion = "0.1.0").check().first)
        assertTrue(UpdateChecker(pre, currentVersion = "0.1.0", allowPrerelease = true).check().first is UpdateStatus.Available)
    }

    @Test fun `download verifies sha256 from sums and reports progress`() {
        val apkBytes = "APKDATA".encodeToByteArray()
        val sums = "${Sha256.hex(apkBytes)}  OmniRead-arm64-v8a.apk\n".encodeToByteArray()
        val t =
            FakeTransport(
                mutableMapOf(),
                mutableMapOf(
                    "https://dl.example/arm64.apk" to apkBytes,
                    "https://dl.example/SHA256SUMS.txt" to sums,
                ),
            )
        val apk = ReleaseAsset(AssetSelector.APK_ARM64, "https://dl.example/arm64.apk", apkBytes.size.toLong(), "")
        val sumsAsset = ReleaseAsset(AssetSelector.SUMS, "https://dl.example/SHA256SUMS.txt", sums.size.toLong(), "")
        val dir = Files.createTempDirectory("omni-upd").toFile()
        var lastProgress = 0L
        val res = UpdateDownloader(t).download(apk, sumsAsset, File(dir, "update.apk")) { d, _ -> lastProgress = d }
        assertTrue(res.verified)
        assertEquals(Sha256.hex(apkBytes), res.sha256)
        assertEquals(apkBytes.size.toLong(), lastProgress)
        assertEquals(apkBytes.size, res.file.length().toInt())

        val tampered =
            FakeTransport(
                mutableMapOf(),
                mutableMapOf(
                    "https://dl.example/arm64.apk" to "EVIL".encodeToByteArray(),
                    "https://dl.example/SHA256SUMS.txt" to sums,
                ),
            )
        assertFalse(UpdateDownloader(tampered).download(apk, sumsAsset, File(dir, "tampered.apk")).verified)
        dir.deleteRecursively()
    }

    @Test fun `sha256 sums parser matches format variants`() {
        val h = "a".repeat(64)
        val map = Sha256.parseSumsFile("# comment\n$h  OmniRead-arm64-v8a.apk\n${h.uppercase()} *./OmniRead-eink-lite.apk\nbroken line\n")
        assertEquals(h, map["OmniRead-arm64-v8a.apk"])
        assertEquals(h, map["OmniRead-eink-lite.apk"])
        assertEquals(2, map.size)
        assertTrue(Sha256.matches(h, h.uppercase()))
        assertFalse(Sha256.matches(h, "b".repeat(64)))
    }

    @Test fun `models mirror resolves assets by file name`() {
        val body = """{"tag_name":"models-v1","name":"models","body":"","published_at":"","prerelease":false,"draft":false,"html_url":"","assets":[{"name":"ggml-base.bin","browser_download_url":"https://dl.example/ggml-base.bin","size":10,"content_type":"application/octet-stream"}]}"""
        val t =
            FakeTransport(
                mutableMapOf(
                    "https://api.github.com/repos/thodstein/OmniRead/releases/tags/models-v1" to
                        HttpResponse(200, emptyMap(), body.encodeToByteArray()),
                ),
            )
        val client = ModelsMirrorClient(t)
        val artifact = ModelArtifact("whisper-ggml-base", "ggml-base.bin", Sha256.hex("0123456789".encodeToByteArray()), 10, "MIT", "full")
        val asset = client.resolve(artifact)
        assertNotNull(asset)
        assertTrue(client.verify(artifact, "0123456789".encodeToByteArray()))
        assertFalse(client.verify(artifact, "1123456789".encodeToByteArray()))
    }
}
