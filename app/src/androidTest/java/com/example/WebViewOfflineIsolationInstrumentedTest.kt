package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.cad.ManifoldRpcCodec
import com.example.cad.WebViewManifoldTransport
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * Offline privacy contract for the WebView kernel: only the bundled virtual assets load,
 * all external URLs, redirects, file/content URLs, and navigation attempts are blocked,
 * and the JavaScript bridge exposes only the three kernel callback methods.
 */
@RunWith(AndroidJUnit4::class)
class WebViewOfflineIsolationInstrumentedTest {

    @get:Rule
    val timeout: Timeout = Timeout.seconds(120)

    @Test
    fun localAssetPolicy_allowsOnlyBundledKernelFiles() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val transport = WebViewManifoldTransport(context, requireKernelCapability = false)
        try {
            for (file in listOf("bridge.html", "kernel_rpc.js", "manifold.js", "manifold.wasm")) {
                val response = transport.serveAssetForTest(
                    Uri.parse("https://appassets.androidplatform.net/assets/kernel/$file"),
                )
                assertEquals("Expected bundled asset $file to be served", 200, response.statusCode)
                response.data?.close()
            }

            val blocked = listOf(
                "https://evil.example/assets/kernel/bridge.html",
                "https://evil.example/steal",
                "http://appassets.androidplatform.net/assets/kernel/bridge.html",
                "https://appassets.androidplatform.net/assets/other/bridge.html",
                "https://appassets.androidplatform.net/assets/kernel/../secret.txt",
                "https://appassets.androidplatform.net/assets/kernel/%2e%2e/secret.txt",
                "https://appassets.androidplatform.net/assets/kernel/unknown.js",
                "file:///etc/hosts",
                "content://com.example.provider/secret",
                "javascript:alert(1)",
            )
            for (url in blocked) {
                val response = transport.serveAssetForTest(Uri.parse(url))
                assertEquals("Expected $url to be forbidden", 403, response.statusCode)
                response.data?.close()
            }
        } finally {
            transport.dispose()
        }
    }

    @Test
    fun webViewRuntime_blocksExternalRequestsNavigationAndFileAccess() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val isolationBridge = """
            <!DOCTYPE html>
            <html><body><script>
            (function () {
              function checkXhr(url, done) {
                var finished = false;
                function finish(result) {
                  if (finished) return;
                  finished = true;
                  done(result);
                }
                try {
                  var xhr = new XMLHttpRequest();
                  xhr.open('GET', url, true);
                  xhr.timeout = 2500;
                  xhr.onload = function () {
                    var bytes = xhr.responseText ? xhr.responseText.length : 0;
                    finish({ blocked: xhr.status === 0 || xhr.status >= 400, status: xhr.status, bytes: bytes });
                  };
                  xhr.onerror = function () { finish({ blocked: true, status: 0, bytes: 0 }); };
                  xhr.ontimeout = function () { finish({ blocked: true, status: 0, bytes: 0, timeout: true }); };
                  xhr.send();
                } catch (err) {
                  finish({ blocked: true, status: 0, bytes: 0, exception: String(err) });
                }
              }
              window.formiaKernelCall = function (requestJson) {
                var req = { id: 'isolation' };
                try { req = JSON.parse(requestJson); } catch (err) {}
                checkXhr('https://example.com/', function (external) {
                  checkXhr('file:///etc/hosts', function (file) {
                    try { window.location.href = 'https://example.com/'; } catch (err) {}
                    setTimeout(function () {
                      var report = {
                        external: external,
                        file: file,
                        stayedOnLocalOrigin: String(window.location.href).indexOf('https://appassets.androidplatform.net/') === 0,
                        bridgeMethods: {
                          onReady: typeof window.FormiaKernelBridge.onReady,
                          onInitError: typeof window.FormiaKernelBridge.onInitError,
                          onResult: typeof window.FormiaKernelBridge.onResult,
                          eval: typeof window.FormiaKernelBridge.eval,
                          exec: typeof window.FormiaKernelBridge.exec
                        }
                      };
                      window.FormiaKernelBridge.onResult(JSON.stringify({ id: req.id, ok: true, error: JSON.stringify(report) }));
                    }, 500);
                  });
                });
              };
              window.FormiaKernelBridge.onReady();
            })();
            </script></body></html>
        """.trimIndent().toByteArray()

        val provider: (String) -> InputStream = { name ->
            if (name == "bridge.html") {
                ByteArrayInputStream(isolationBridge)
            } else {
                try {
                    context.applicationContext.assets.open("kernel/$name")
                } catch (err: FileNotFoundException) {
                    throw err
                }
            }
        }
        val transport = WebViewManifoldTransport(
            context = context,
            kernelAssetProvider = provider,
            kernelInitTimeoutMs = 5_000L,
            requireKernelCapability = false,
        )
        try {
            val raw = transport.call("isolation", "{\"id\":\"isolation\"}", 15_000L)
            assertNotNull("WebView isolation bridge did not reply", raw)
            val parsed = ManifoldRpcCodec.parseResponse(raw!!)
            assertNotNull("Unparseable isolation response: $raw", parsed)
            assertTrue("Isolation bridge failed: ${parsed!!.error}", parsed.ok)
            val report = JSONObject(parsed.error ?: "{}")
            val external = report.getJSONObject("external")
            assertTrue("External request must be blocked: $external", external.getBoolean("blocked"))
            // Cross-origin XHR without CORS headers reports status 0 after the native
            // interceptor returns 403; accept either opaque block form, but no bytes.
            val externalStatus = external.getInt("status")
            assertTrue(
                "External request must be refused with status 0 or 403, got $external",
                externalStatus == 0 || externalStatus == 403,
            )
            assertEquals("External response must be empty", 0, external.getInt("bytes"))

            val file = report.getJSONObject("file")
            assertTrue("File URL request must be blocked: $file", file.getBoolean("blocked"))
            assertTrue(
                "External navigation must not unload the local origin",
                report.getBoolean("stayedOnLocalOrigin"),
            )

            val methods = report.getJSONObject("bridgeMethods")
            assertEquals("function", methods.getString("onReady"))
            assertEquals("function", methods.getString("onInitError"))
            assertEquals("function", methods.getString("onResult"))
            assertEquals("undefined", methods.getString("eval"))
            assertEquals("undefined", methods.getString("exec"))
            assertFalse(raw.contains("\"ok\":false"))
        } finally {
            transport.dispose()
        }
    }
}
