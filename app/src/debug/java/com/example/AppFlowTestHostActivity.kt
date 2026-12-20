package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable

/**
 * Hosts a real CadViewportScreen with a test-owned CadEditorViewModel so device tests can
 * drive the visible editor UI and inspect the same ViewModel state and persistence.
 */
class AppFlowTestHostActivity : ComponentActivity() {
    companion object {
        @Volatile
        var hostContent: (@Composable () -> Unit)? = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = hostContent
        setContent { content?.invoke() }
    }
}
