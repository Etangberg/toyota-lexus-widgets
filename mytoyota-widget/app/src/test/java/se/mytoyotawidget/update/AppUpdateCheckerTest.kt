package se.mytoyotawidget.update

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
        assertTrue(AppUpdateChecker.compareSemver("1.2.1", "1.2.0") > 0)
        assertEquals(0, AppUpdateChecker.compareSemver("1.2.0", "1.2.0"))
        assertTrue(AppUpdateChecker.compareSemver("1.1.9", "1.2.0") < 0)
        assertTrue(AppUpdateChecker.isValidSemver("2.26.1"))
        assertFalse(AppUpdateChecker.isValidSemver("2.26"))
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
                  "body": "Updated EU headers",
                  "assets": [
                    {
                      "name": "LexusLinkWidget-1.4.0.apk",
                      "browser_download_url": "https://github.com/Etangberg/toyota-lexus-widgets/releases/download/v2026.12.25/LexusLinkWidget-1.4.0.apk"
                    },
                    {
                      "name": "MyToyotaWidget-1.3.0.apk",
                      "browser_download_url": "https://github.com/Etangberg/toyota-lexus-widgets/releases/download/v2026.12.25/MyToyotaWidget-1.3.0.apk"
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                CLIENT_VERSION = "2.27.0"
                CLIENT_OS_NAME = "Android"
                """.trimIndent(),
            ),
        )

        val res = AppUpdateChecker.checkForUpdates(
            currentAppVersion = "1.2.0",
            activeClientVersion = "2.26.1",
            releasesUrl = server.url("/releases/latest").toString(),
            pytoyodaConstUrl = server.url("/const.py").toString(),
        )

        assertNotNull(res.appUpdate)
        assertEquals("1.3.0", res.appUpdate?.versionName)
        assertEquals("MyToyotaWidget-1.3.0.apk", res.appUpdate?.assetName)
        assertEquals("2.27.0", res.upstreamClientVersion)
        assertTrue(res.upstreamClientVersionNewer)
        assertNull(res.error)
    }
}
