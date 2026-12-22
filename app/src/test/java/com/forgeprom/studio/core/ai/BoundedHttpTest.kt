package com.forgeprom.studio.core.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Robolectric مطلوب لأن اختبار الاتصال يمر عبر ProviderConnector.parseModelIds
 * الذي يستخدم org.json الخاص بأندرويد؛ بدونه يعمل الاختبار على stub يرمي
 * استثناءً يبتلعه runCatching فتعود قائمة النماذج فارغة رغم نجاح الاتصال.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BoundedHttpTest {

    @Test
    fun clientDisablesRedirectsAndSetsCallTimeout() {
        val client = BoundedHttp.client(connectSeconds = 20, readSeconds = 90, callSeconds = 300)
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
        assertEquals(300_000, client.callTimeoutMillis)
    }

    @Test
    fun readBoundedRejectsOversizedBody() {
        val body = "x".repeat(101).toResponseBody("application/json".toMediaType())
        try {
            body.readBounded(maxBytes = 100)
            fail("expected IOException")
        } catch (_: IOException) {
            // متوقع
        }
        val ok = "x".repeat(100).toResponseBody("application/json".toMediaType())
        assertEquals(100, ok.readBounded(maxBytes = 100).length)
    }

    @Test
    fun readBoundedLineRejectsOversizedLine() {
        val source = Buffer().writeUtf8("x".repeat(101) + "\n")
        try {
            source.readBoundedLine(maxBytes = 100)
            fail("expected IOException")
        } catch (_: IOException) {
            // متوقع
        }
        val ok = Buffer().writeUtf8("data: hi\n")
        assertEquals("data: hi", ok.readBoundedLine(maxBytes = 100))
    }

    @Test
    fun appendBoundedRejectsOversizedTotal() {
        val sb = StringBuilder("abc")
        try {
            sb.appendBounded("de", maxChars = 4)
            fail("expected IOException")
        } catch (_: IOException) {
            // متوقع
        }
        sb.appendBounded("d", maxChars = 4)
        assertEquals("abcd", sb.toString())
    }

    private fun countingClient(calls: AtomicInteger): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain ->
            calls.incrementAndGet()
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("""{"data":[{"id":"m1"}]}""".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()

    private val connection = ProviderConnection(
        name = "اختبار",
        baseUrl = "https://example.com/v1",
        defaultModel = "m1"
    )

    @Test
    fun connectionTestsMakeNoNetworkCallWithoutCloudConsent() = runBlocking {
        val calls = AtomicInteger(0)
        val connector = ProviderConnector(
            client = countingClient(calls),
            cloudConsent = { false }
        )
        val auth = connector.testAuthAndFetchModels(connection, "test-key")
        val generation = connector.testSmallGeneration(connection, "test-key", "m1")
        assertFalse(auth.ok)
        assertFalse(generation.ok)
        assertTrue(auth.messageAr.contains("موافقة السحابة"))
        assertEquals(0, calls.get())
    }

    @Test
    fun connectionTestProceedsWithCloudConsent() = runBlocking {
        val calls = AtomicInteger(0)
        val connector = ProviderConnector(
            client = countingClient(calls),
            cloudConsent = { true }
        )
        val auth = connector.testAuthAndFetchModels(connection, "test-key")
        assertTrue(auth.ok)
        assertEquals(listOf("m1"), auth.models)
        assertEquals(1, calls.get())
    }
}
