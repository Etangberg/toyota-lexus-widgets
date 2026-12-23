package se.toyotalexuswidget.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import se.toyotalexuswidget.api.VehicleConstants

class AppUpdateCheckerTest {

    @Test
    fun semverComparisonAndValidation() {
        assertTrue(AppUpdateChecker.isValidSemver("1.0.0"))
        assertTrue(AppUpdateChecker.isValidSemver("2.26.1"))
        assertFalse(AppUpdateChecker.isValidSemver("2.26"))
        assertFalse(AppUpdateChecker.isValidSemver("v1.0.0"))

        assertTrue(AppUpdateChecker.compareSemver("1.1.0", "1.0.9") > 0)
        assertTrue(AppUpdateChecker.compareSemver("2.0.0", "1.9.9") > 0)
        assertEquals(0, AppUpdateChecker.compareSemver("1.0.0", "1.0.0"))
        assertTrue(AppUpdateChecker.compareSemver("1.0.0", "1.0.1") < 0)
    }

    @Test
    fun parsePytoyodaClientVersionExtractsVersion() {
        val py = """
            API_KEY = "abc"
            CLIENT_VERSION = "2.27.0"
        """.trimIndent()
        assertEquals("2.27.0", AppUpdateChecker.parsePytoyodaClientVersion(py))
    }

    @Test
    fun parseReleaseMatchesUnifiedAssetPrefix() {
        val json = """
            {
              "draft": false,
              "html_url": "https://github.com/Etangberg/toyota-lexus-widgets/releases/tag/v1.1.0",
              "body": "Unified Lexus + Toyota release",
              "assets": [
                {
                  "name": "LexusLinkWidget-1.5.1.apk",
                  "browser_download_url": "https://github.com/Etangberg/toyota-lexus-widgets/releases/download/v1.1.0/LexusLinkWidget-1.5.1.apk"
                },
                {
                  "name": "ToyotaLexusWidget-1.1.0.apk",
                  "browser_download_url": "https://github.com/Etangberg/toyota-lexus-widgets/releases/download/v1.1.0/ToyotaLexusWidget-1.1.0.apk"
                }
              ]
            }
        """.trimIndent()

        val found = AppUpdateChecker.parseReleaseForAsset(json, VehicleConstants.RELEASE_ASSET_PREFIX, "1.0.0")
        assertNotNull(found)
        assertEquals("1.1.0", found!!.versionName)
        assertEquals("ToyotaLexusWidget-1.1.0.apk", found.assetName)

        val alreadyLatest = AppUpdateChecker.parseReleaseForAsset(json, VehicleConstants.RELEASE_ASSET_PREFIX, "1.1.0")
        assertNull(alreadyLatest)
    }
}
