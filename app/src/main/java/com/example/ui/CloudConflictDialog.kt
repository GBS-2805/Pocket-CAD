package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.CloudSyncConflict
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.BlueprintAmber
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.SignalLime

@Composable
fun CloudConflictDialog(
    conflict: CloudSyncConflict,
    onKeepLocal: () -> Unit,
    onLoadCloud: () -> Unit,
    onMergeBoth: () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    AlertDialog(
        onDismissRequest = {},
        containerColor = palette.glassCard,
        title = {
            Text(
                text = "Cloud Sync Conflict",
                color = palette.inkPrimary,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "A newer cloud revision arrived while your device has unsaved local edits.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.inkSecondary,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DiffStatBadge("ADD", conflict.addedInCloud.size, AxisGreen)
                    DiffStatBadge("MOD", conflict.modifiedInBoth.size, BlueprintAmber)
                    DiffStatBadge("DEL", conflict.removedInCloud.size, AxisRed)
                }

                if (conflict.totalChanges > 0) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.glassWell,
                        border = BorderStroke(1.dp, palette.hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(8.dp),
                        ) {
                            conflict.addedInCloud.take(2).forEach { obj ->
                                Text("+ Cloud: ${obj.name}", style = MaterialTheme.typography.labelSmall, color = AxisGreen)
                            }
                            conflict.modifiedInBoth.take(2).forEach { obj ->
                                Text("~ Both: ${obj.name}", style = MaterialTheme.typography.labelSmall, color = BlueprintAmber)
                            }
                            conflict.removedInCloud.take(2).forEach { obj ->
                                Text("- Local: ${obj.name}", style = MaterialTheme.typography.labelSmall, color = palette.inkPrimary)
                            }
                        }
                    }
                }

                Button(
                    onClick = onMergeBoth,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SignalLime,
                        contentColor = palette.onAccentLime,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("conflict_merge_both_button"),
                ) {
                    Text("Merge Both", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onLoadCloud,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, palette.hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("conflict_load_cloud_button"),
                ) {
                    Text("Load Cloud Revision", color = palette.inkPrimary)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onKeepLocal,
                modifier = Modifier.testTag("conflict_keep_local_button"),
            ) {
                Text("Keep Local", color = palette.inkPrimary, fontWeight = FontWeight.Bold)
            }
        },
    )
}

@Composable
private fun DiffStatBadge(
    label: String,
    count: Int,
    accent: Color,
) {
    val palette = LocalFormiaPalette.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = palette.glassWell,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Text(
            text = "$label:$count",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = accent,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
        )
    }
}
