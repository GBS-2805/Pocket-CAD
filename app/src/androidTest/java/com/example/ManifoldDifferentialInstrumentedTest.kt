package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.cad.CadKernelMath
import com.example.cad.ManifoldRpcCodec
import com.example.cad.MeshBuilder
import com.example.cad.WebViewManifoldTransport
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import kotlin.math.max

/**
 * Replays the committed cross-engine differential fixture through the real Android WebView
 * kernel. Node generated the expectations; JVM tests check Node + Kotlin fallback, and this
 * test checks WebView against the same cases on supported WebViews.
 */
@RunWith(AndroidJUnit4::class)
class ManifoldDifferentialInstrumentedTest {

    @get:Rule
    val timeout: Timeout = Timeout.seconds(120)

    @Test
    fun webViewKernel_matchesDifferentialFixture() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assumeTrue(
            "Installed WebView does not support WebAssembly/modern JavaScript",
            ManifoldAndroidTestSupport.webViewSupportsWebAssembly(context),
        )
        val fixture = JSONObject(ManifoldAndroidTestSupport.readAssetsText("manifold_differential_fixtures.json"))
        val transport = WebViewManifoldTransport(context)
        try {
            val validCases = fixture.getJSONArray("validCases")
            for (index in 0 until validCases.length()) {
                val testCase = validCases.getJSONObject(index)
                val name = testCase.getString("name")
                val request = testCase.getJSONObject("request")
                val id = request.getString("id")
                val expected = testCase.getJSONObject("expected")

                val raw = transport.call(id, request.toString(), 30_000L)
                assertNotNull("No WebView response for $name", raw)
                val parsed = ManifoldRpcCodec.parseResponse(raw!!)
                assertNotNull("Unparseable WebView response for $name: $raw", parsed)
                assertTrue("$name failed in WebView: ${parsed!!.error}", parsed.ok)
                assertEquals("$name response id", id, parsed.id)

                val descriptor = ManifoldRpcCodec.packCsgDescriptor(
                    parsed.vertices,
                    parsed.indices,
                    id,
                    id,
                    0xFF22D3EEL,
                )
                assertNotNull("$name WebView result failed to pack", descriptor)
                val rebuilt = MeshBuilder.buildMesh(descriptor!!)
                assertTrue("$name: WebView mesh must be watertight", CadKernelMath.isWatertight(rebuilt))
                val expectedVolumeMm3 = expected.getDouble("volumeUnits3").toFloat() * 1000f
                val expectedAreaMm2 = expected.getDouble("areaUnits2").toFloat() * 100f
                assertEquals(
                    "$name WebView volume",
                    expectedVolumeMm3,
                    CadKernelMath.signedVolumeMm3(rebuilt),
                    max(5f, expectedVolumeMm3 * 0.003f),
                )
                assertEquals(
                    "$name WebView area",
                    expectedAreaMm2,
                    CadKernelMath.surfaceAreaMm2(rebuilt),
                    max(5f, expectedAreaMm2 * 0.003f),
                )
            }

            val invalidCases = fixture.getJSONArray("invalidCases")
            for (index in 0 until invalidCases.length()) {
                val invalid = invalidCases.getJSONObject(index)
                val name = invalid.getString("name")
                val request = invalid.getJSONObject("request")
                val id = request.getString("id")
                val raw = transport.call(id, request.toString(), 15_000L)
                assertNotNull("No WebView error response for $name", raw)
                val parsed = ManifoldRpcCodec.parseResponse(raw!!)
                assertNotNull("Unparseable WebView error response for $name: $raw", parsed)
                assertFalse("$name must fail in WebView", parsed!!.ok)
                assertTrue(
                    "$name error must contain ${invalid.getString("errorPattern")}, got ${parsed.error}",
                    parsed.error.orEmpty().contains(invalid.getString("errorPattern"), ignoreCase = true),
                )
            }

            val recovery = validCases.getJSONObject(0)
            val recoveryRequest = recovery.getJSONObject("request")
            val recovered = transport.call(
                recoveryRequest.getString("id"),
                recoveryRequest.toString(),
                30_000L,
            )
            assertNotNull("WebView transport must recover after invalid cases", recovered)
            val parsedRecovered = ManifoldRpcCodec.parseResponse(recovered!!)
            assertNotNull(parsedRecovered)
            assertTrue("Recovery failed: ${parsedRecovered!!.error}", parsedRecovered.ok)
        } finally {
            transport.dispose()
        }
    }
}
