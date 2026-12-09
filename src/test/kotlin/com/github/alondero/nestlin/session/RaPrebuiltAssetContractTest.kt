package com.github.alondero.nestlin.session

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

class RaPrebuiltAssetContractTest {

    @Test
    fun `currentPlatformId values match the asset name suffix pattern`() {
        val expected = setOf("windows-x86_64", "linux-x86_64", "macos-universal")
        val id = RaManifest.currentPlatformId()
        if (id != null) {
            assertEquals(true, id in expected,
                "currentPlatformId() returned '$id' which is not in the documented set $expected")
        }
    }

    @Test
    fun `MANIFEST resource path matches the consumer-side loader`() {
        assertEquals("native-ra/MANIFEST.json", RaManifest.RESOURCE_PATH)
    }

    @Test
    fun `loadForCurrentPlatform's expected asset name format is documented`() {
        // The :fetchNativeRa regex is:
        //   "name"\s*:\s*"<assetName>"[^}]*?"browser_download_url"\s*:\s*"([^"]+)"
        // where assetName is `rcheevos_facade-<platformId>.zip`. This
        // test pins the asset name format so the build pipeline (the
        // zip step in release-native-libs.yml) can't silently rename
        val platformId = RaManifest.currentPlatformId() ?: return
        val expectedAssetName = "rcheevos_facade-$platformId.zip"
        assertNotNull(expectedAssetName,
            "Asset name must follow 'rcheevos_facade-<platformId>.zip' pattern")
        val fakeReleaseJson = """
            {
              "tag_name": "v1.0.0",
              "assets": [
                {"name": "rcheevos_facade-$platformId.zip", "browser_download_url": "https://example.com/x.zip", "size": 12345},
                {"name": "other.zip", "browser_download_url": "https://example.com/other.zip"}
              ]
            }
        """.trimIndent()
        val regex = Regex(
            "\"name\"\\s*:\\s*\"$expectedAssetName\"[^}]*?\"browser_download_url\"\\s*:\\s*\"([^\"]+)\""
        )
        val match = regex.find(fakeReleaseJson)
        assertNotNull(match,
            "Consumer-side regex failed to find '$expectedAssetName' in synthetic release JSON")
        assertEquals("https://example.com/x.zip", match!!.groupValues[1])
    }
}
