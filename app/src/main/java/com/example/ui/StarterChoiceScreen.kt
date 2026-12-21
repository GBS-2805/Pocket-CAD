package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddBox
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime

/**
 * First-run choice shown when the workspace has no scenes yet.
 * It replaces the old behavior that silently created a sample scene.
 */
@Composable
fun StarterChoiceScreen(
    isCreating: Boolean,
    errorMessage: String?,
    onBlank: () -> Unit,
    onSample: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalFormiaPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .testTag("starter_choice_screen"),
    ) {
        Surface(shape = RoundedCornerShape(8.dp), color = palette.accentLime) {
            Text(
                text = "01 — FORMIA",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = palette.onAccentLime,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Start a new scene",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = palette.inkPrimary,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Pick how you want to begin. You can add more scenes later.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.inkSecondary,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.glassCard,
            border = BorderStroke(1.dp, palette.hairline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(14.dp),
            ) {
                StarterChoiceRow(
                    title = "BLANK SCENE",
                    detail = "Open an empty viewport and add your own solids.",
                    tag = "starter_choice_blank",
                    enabled = !isCreating,
                    onClick = onBlank,
                    icon = { Icon(Icons.Rounded.AddBox, null, tint = palette.onAccentLime, modifier = Modifier.size(20.dp)) },
                )
                StarterChoiceRow(
                    title = "SAMPLE BRACKET",
                    detail = "Start with a ready-made chamfered mount.",
                    tag = "starter_choice_sample",
                    enabled = !isCreating,
                    onClick = onSample,
                    icon = { Icon(Icons.Rounded.AutoAwesome, null, tint = palette.onAccentLime, modifier = Modifier.size(20.dp)) },
                )
                StarterChoiceRow(
                    title = "IMPORT STL / OBJ / 3MF",
                    detail = "Create a scene, then pick a mesh file to preview.",
                    tag = "starter_choice_import",
                    enabled = !isCreating,
                    onClick = onImport,
                    icon = { Icon(Icons.Rounded.Upload, null, tint = palette.onAccentLime, modifier = Modifier.size(20.dp)) },
                )
            }
        }
        errorMessage?.let { error ->
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = error,
                style = MaterialTheme.typography.labelSmall,
                color = SignalCoral,
                modifier = Modifier.testTag("starter_choice_error"),
            )
        }
    }
}

@Composable
private fun StarterChoiceRow(
    title: String,
    detail: String,
    tag: String,
    enabled: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.glassWell,
        border = BorderStroke(1.dp, palette.hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Button(
            onClick = onClick,
            enabled = enabled,
            colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = palette.onAccentLime),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .testTag(tag),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                icon()
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = palette.onAccentLime)
                    Text(detail, style = MaterialTheme.typography.labelSmall, color = palette.onAccentLime.copy(alpha = 0.82f))
                }
            }
        }
    }
}
