package se.lexuslinkwidget.update

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppUpdateCheckerTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun compareSemver_ordersVersionsCorrectly() {
        assertTrue(AppUpdateChecker.compareSemver("1.3.1", "1.3.0") > 0)
        assertTrue(AppUpdateChecker.compareSemver("2.0.0", "1.9.9") > 0)
        assertEquals(0, AppUpdateChecker.compareSemver("1.3.0", "1.3.0"))
        assertTrue(AppUpdateChecker.compareSemver("1.2.9", "1.3.0") < 0)
        assertTrue(AppUpdateChecker.isValidSemver("2.26.1"))
        assertFalse(AppUpdateChecker.isValidSemver("2.26.1-beta"))
        assertFalse(AppUpdateChecker.isValidSemver("invalid"))
    }

    @Test
    fun parseReleaseForAsset_picksOnlyMatchingNewerAssetFromTrustedHost() {
        val releaseJson = """
            {
              "tag_name": "v2026.12.24",
              "draft": false,
              "html_url": "https://github.com/Etangberg/toyota-lexus-widgets/releases/tag/v2026.12.24",
              "body": "Fixes EU API 2.27.0",
              "assets": [
                {
                  "name": "MyToyotaWidget-1.2.1.apk",
                  "browser_download_url": "https://github.com/Etangberg/toyota-lexus-widgets/releases/download/v2026.12.24/MyToyotaWidget-1.2.1.apk"
                },
                {
                  "name": "LexusLinkWidget-1.3.1.apk",
                  "browser_download_url": "https://github.com/Etangberg/toyota-lexus-widgets/releases/download/v2026.12.24/LexusLinkWidget-1.3.1.apk"
                }
              ]
            }
        """.trimIndent()

        val found = AppUpdateChecker.parseReleaseForAsset(releaseJson, "LexusLinkWidget-", "1.3.0")
        assertNotNull(found)
        assertEquals("1.3.1", found?.versionName)
        assertEquals("LexusLinkWidget-1.3.1.apk", found?.assetName)
        assertEquals("Fixes EU API 2.27.0", found?.releaseNotes)

        val alreadyLatest = AppUpdateChecker.parseReleaseForAsset(releaseJson, "LexusLinkWidget-", "1.3.1")
        assertNull(alreadyLatest)

        val untrustedJson = releaseJson.replace("https://github.com", "https://evil.example.com")
        assertNull(AppUpdateChecker.parseReleaseForAsset(untrustedJson, "LexusLinkWidget-", "1.3.0"))
    }

    @Test
    fun checkForUpdates_readsReleaseAndPytoyodaClientVersion() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "tag_name": "v2026.12.25",
                  "draft": false,
                  "html_url": "https://github.com/Etangberg/toyota-lexus-widgets/releases/tag/v2026.12.25",
                  "body": "Updated headers",
                  "assets": [
                    {
                      "name": "LexusLinkWidget-1.4.0.apk",
                      "browser_download_url": "https://github.com/Etangberg/toyota-lexus-widgets/releases/download/v2026.12.25/LexusLinkWidget-1.4.0.apk"
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                # Toyota Connected Services API constants
                CLIENT_VERSION = "2.28.0"
                CLIENT_OS_NAME = "Android"
                """.trimIndent(),
            ),
        )

        val res = AppUpdateChecker.checkForUpdates(
            currentAppVersion = "1.3.0",
            activeClientVersion = "2.26.1",
            releasesUrl = server.url("/releases/latest").toString(),
            pytoyodaConstUrl = server.url("/const.py").toString(),
        )

        assertNotNull(res.appUpdate)
        assertEquals("1.4.0", res.appUpdate?.versionName)
        assertEquals("2.28.0", res.upstreamClientVersion)
        assertTrue(res.upstreamClientVersionNewer)
        assertNull(res.error)
    }
}
