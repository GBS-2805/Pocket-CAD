package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.SharedPrefsOnboardingPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OnboardingAndAssetsRobolectricTest {

    @Test
    fun bundledManifoldKernelAssets_arePackagedInApkAssets() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val kernelFiles = context.assets.list("kernel").orEmpty().toSet()

        assertTrue("Missing bridge.html in assets/kernel", "bridge.html" in kernelFiles)
        assertTrue("Missing kernel_rpc.js in assets/kernel", "kernel_rpc.js" in kernelFiles)
        assertTrue("Missing manifold.js in assets/kernel", "manifold.js" in kernelFiles)
        assertTrue("Missing manifold.wasm in assets/kernel", "manifold.wasm" in kernelFiles)
        assertTrue("Missing LICENSE in assets/kernel", "LICENSE" in kernelFiles)
        assertTrue("Missing kernel-manifest.json in assets/kernel", "kernel-manifest.json" in kernelFiles)

        val manifest = context.assets.open("kernel/kernel-manifest.json").bufferedReader().use { it.readText() }
        assertTrue(manifest.contains("3.5.5"))
        assertTrue(manifest.contains("manifold.wasm"))

        val bridgeHtml = context.assets.open("kernel/bridge.html").bufferedReader().use { it.readText() }
        assertTrue(bridgeHtml.contains("formiaKernelCall"))
        assertTrue(bridgeHtml.contains("FormiaKernelBridge"))
    }

    @Test
    fun sharedPrefsOnboardingPreferences_persistsAcrossInstances() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("formia_studio_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        val firstPrefs = SharedPrefsOnboardingPreferences(context)
        assertFalse(firstPrefs.hasSeenOnboarding())

        firstPrefs.markOnboardingSeen()
        assertTrue(firstPrefs.hasSeenOnboarding())

        val secondPrefs = SharedPrefsOnboardingPreferences(context)
        assertTrue(secondPrefs.hasSeenOnboarding())
    }
}
