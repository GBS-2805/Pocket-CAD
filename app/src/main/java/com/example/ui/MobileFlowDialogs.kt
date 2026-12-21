package com.example.ui

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.cad.ExportFormat
import com.example.data.ImportPreview
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.LocalFormiaPalette
import com.example.ui.theme.SignalCoral
import com.example.ui.theme.SignalLime
import com.example.viewmodel.CloudSyncStatus
import java.util.Locale

data class CompletedExport(
    val format: ExportFormat,
    val uri: Uri,
    val byteCount: Int,
    val fileName: String,
)

@Composable
private fun FlowDialogSurface(
    tag: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.glassCard,
            border = BorderStroke(1.dp, palette.hairline),
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .testTag(tag),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun DialogKicker(text: String) {
    val palette = LocalFormiaPalette.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = palette.accentPeriwinkle,
    )
}

@Composable
private fun DialogTitle(text: String) {
    val palette = LocalFormiaPalette.current
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = palette.inkPrimary,
    )
}

@Composable
private fun DialogBody(text: String) {
    val palette = LocalFormiaPalette.current
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = palette.inkSecondary,
    )
}

@Composable
private fun PrimaryFlowButton(
    text: String,
    tag: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = SignalLime, contentColor = palette.onAccentLime),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(tag),
    ) {
        Text(text, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SecondaryFlowButton(
    text: String,
    tag: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, palette.hairline),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(tag),
    ) {
        Text(text, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TertiaryFlowButton(
    text: String,
    tag: String,
    onClick: () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    TextButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .testTag(tag),
    ) {
        Text(text, color = palette.inkSecondary, fontWeight = FontWeight.SemiBold)
    }
}

private data class CoachStep(val title: String, val body: String)

@Composable
fun OnboardingCoachDialog(onDismiss: () -> Unit) {
    val palette = LocalFormiaPalette.current
    val steps = remember {
        listOf(
            CoachStep(
                "Orbit the model",
                "Drag one finger in the viewport to look around. Pinch to zoom. Tap a solid to select it.",
            ),
            CoachStep(
                "Add and combine solids",
                "Open CREATE at the bottom to add a box or cylinder. Select two solids, then tap UNION or CUT.",
            ),
            CoachStep(
                "Save and export",
                "Tap SAVE in the top bar. Then tap EXPORT to write STL, OBJ, 3MF, GLB, or STEP.",
            ),
        )
    }
    var stepIndex by rememberSaveable { mutableIntStateOf(0) }
    val step = steps[stepIndex.coerceIn(0, steps.lastIndex)]
    val isLast = stepIndex >= steps.lastIndex

    FlowDialogSurface(tag = "onboarding_coach", onDismiss = onDismiss) {
        DialogKicker("PHONE QUICK START · ${stepIndex + 1}/${steps.size}")
        DialogTitle(step.title)
        DialogBody(step.body)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            steps.indices.forEach { index ->
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (index == stepIndex) SignalLime else palette.hairline,
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp),
                ) {}
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        PrimaryFlowButton(
            text = if (isLast) "START MODELING" else "NEXT",
            tag = if (isLast) "onboarding_done_button" else "onboarding_next_button",
            onClick = {
                if (isLast) onDismiss() else stepIndex++
            },
        )
        TertiaryFlowButton(text = "SKIP GUIDE", tag = "onboarding_skip_button", onClick = onDismiss)
    }
}

@Composable
fun SignInChoiceDialog(
    sceneName: String,
    onUploadAndSignIn: () -> Unit,
    onStartInCloud: () -> Unit,
    onKeepLocal: () -> Unit,
) {
    FlowDialogSurface(tag = "sign_in_choice_dialog", onDismiss = onKeepLocal) {
        DialogKicker("GOOGLE SIGN-IN")
        DialogTitle("What should happen to this scene?")
        DialogBody(
            "Your scene \"$sceneName\" is saved on this device. Upload a copy to the cloud, " +
                "or start with an empty cloud workspace. The local copy stays on this device."
        )
        PrimaryFlowButton(
            text = "UPLOAD THIS SCENE",
            tag = "sign_in_upload_button",
            onClick = onUploadAndSignIn,
        )
        SecondaryFlowButton(
            text = "START IN CLOUD",
            tag = "sign_in_cloud_only_button",
            onClick = onStartInCloud,
        )
        TertiaryFlowButton(
            text = "KEEP IT LOCAL",
            tag = "sign_in_keep_local_button",
            onClick = onKeepLocal,
        )
    }
}

@Composable
fun SignOutGuardDialog(
    isSaving: Boolean,
    errorMessage: String?,
    onSaveAndSignOut: () -> Unit,
    onSignOutAnyway: () -> Unit,
    onStay: () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    FlowDialogSurface(tag = "sign_out_guard_dialog", onDismiss = onStay) {
        DialogKicker("UNSAVED CHANGES")
        DialogTitle(if (errorMessage == null) "Save before you sign out?" else "Save did not finish")
        DialogBody(
            if (errorMessage != null) {
                "$errorMessage Your local draft stays on this device. Stay signed in to retry, " +
                    "or sign out without saving the cloud copy."
            } else {
                "This cloud scene has changes that are not saved yet. Save first to keep them in the cloud. " +
                    "Your local draft stays on this device either way."
            }
        )
        errorMessage?.let { message ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SignalCoral.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, SignalCoral.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sign_out_guard_error"),
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.inkPrimary,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }
        PrimaryFlowButton(
            text = if (isSaving) "SAVING…" else if (errorMessage == null) "SAVE & SIGN OUT" else "TRY SAVE AGAIN",
            tag = "sign_out_save_button",
            enabled = !isSaving,
            onClick = onSaveAndSignOut,
        )
        if (isSaving) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(color = palette.inkPrimary, strokeWidth = 2.dp, modifier = Modifier.width(16.dp).height(16.dp))
                Text("Waiting for save to finish…", style = MaterialTheme.typography.labelSmall, color = palette.inkSecondary)
            }
        }
        SecondaryFlowButton(
            text = "SIGN OUT WITHOUT SAVING",
            tag = "sign_out_anyway_button",
            enabled = !isSaving,
            onClick = onSignOutAnyway,
        )
        TertiaryFlowButton(text = "STAY SIGNED IN", tag = "sign_out_stay_button", onClick = onStay)
    }
}

@Composable
fun SyncStatusDialog(
    syncStatus: CloudSyncStatus,
    isCloudMode: Boolean,
    onRetry: () -> Unit,
    onOpenCloud: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    val title = when (syncStatus) {
        CloudSyncStatus.LOADING -> "Loading scene"
        CloudSyncStatus.SAVING -> "Saving changes"
        CloudSyncStatus.DIRTY -> "Changes are pending"
        CloudSyncStatus.ERROR -> "Save needs attention"
        CloudSyncStatus.LOCAL_SAVED -> "Saved on this device"
        CloudSyncStatus.SYNCED -> "Saved to the cloud"
    }
    val body = when (syncStatus) {
        CloudSyncStatus.LOADING -> "Formia is loading the scene and its geometry."
        CloudSyncStatus.SAVING -> "Formia is writing your latest changes. Keep the app open for a moment."
        CloudSyncStatus.DIRTY -> "Your latest changes are queued. Formia saves them automatically, or you can retry now."
        CloudSyncStatus.ERROR -> "The last save did not finish. Your local draft is kept on this device. Retry now, or open Cloud to check sign-in."
        CloudSyncStatus.LOCAL_SAVED -> "All changes are saved on this device. Sign in from Cloud to sync across devices."
        CloudSyncStatus.SYNCED -> "All changes are saved in your cloud workspace."
    }
    val badgeColor = when (syncStatus) {
        CloudSyncStatus.SYNCED, CloudSyncStatus.LOCAL_SAVED -> AxisGreen
        CloudSyncStatus.ERROR, CloudSyncStatus.DIRTY -> SignalCoral
        CloudSyncStatus.SAVING, CloudSyncStatus.LOADING -> palette.inkMuted
    }

    FlowDialogSurface(tag = "sync_status_dialog", onDismiss = onDismiss) {
        DialogKicker(if (isCloudMode) "CLOUD WORKSPACE" else "LOCAL WORKSPACE")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = RoundedCornerShape(999.dp), color = badgeColor, modifier = Modifier.width(10.dp).height(10.dp)) {}
            DialogTitle(title)
        }
        DialogBody(body)
        PrimaryFlowButton(
            text = if (syncStatus == CloudSyncStatus.ERROR) "RETRY NOW" else "SAVE NOW",
            tag = "sync_retry_button",
            enabled = syncStatus != CloudSyncStatus.LOADING && syncStatus != CloudSyncStatus.SAVING,
            onClick = onRetry,
        )
        SecondaryFlowButton(text = "OPEN CLOUD", tag = "sync_open_cloud_button", onClick = onOpenCloud)
        TertiaryFlowButton(text = "CLOSE", tag = "sync_status_close_button", onClick = onDismiss)
    }
}

@Composable
fun ImportPreviewDialog(
    preview: ImportPreview,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalFormiaPalette.current
    FlowDialogSurface(tag = "import_preview_dialog", onDismiss = onDismiss) {
        DialogKicker("IMPORT PREVIEW")
        DialogTitle(preview.fileName)
        DialogBody(
            "${formatFileSize(preview.sizeBytes)} · ${preview.formatLabel} · " +
                "${preview.triangleCount} triangles · ${preview.vertexCount} vertices"
        )
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.glassWell,
            border = BorderStroke(1.dp, palette.hairline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(10.dp)) {
                Text(
                    text = if (preview.isWatertight) "WATERTIGHT SOLID" else "OPEN MESH",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (preview.isWatertight) AxisGreen else SignalCoral,
                )
                Text(
                    text = "The mesh will be added as a new object in this scene. Cancel to leave the scene unchanged.",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.inkSecondary,
                )
            }
        }
        PrimaryFlowButton(text = "ADD TO SCENE", tag = "import_confirm_button", onClick = onConfirm)
        TertiaryFlowButton(text = "CANCEL", tag = "import_cancel_button", onClick = onDismiss)
    }
}

@Composable
fun ExportCompletionSheet(
    completed: CompletedExport,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onExportAnother: () -> Unit,
    onDismiss: () -> Unit,
) {
    FlowDialogSurface(tag = "export_completion_sheet", onDismiss = onDismiss) {
        DialogKicker("EXPORT COMPLETE")
        DialogTitle(completed.fileName)
        DialogBody(
            "Saved ${completed.format.label} · ${formatFileSize(completed.byteCount)}. " +
                "Open the file, share it, or export another format."
        )
        PrimaryFlowButton(text = "OPEN FILE", tag = "export_completion_open_button", onClick = onOpen)
        SecondaryFlowButton(text = "SHARE", tag = "export_completion_share_button", onClick = onShare)
        SecondaryFlowButton(text = "EXPORT ANOTHER FORMAT", tag = "export_completion_again_button", onClick = onExportAnother)
        TertiaryFlowButton(text = "CLOSE", tag = "export_completion_close_button", onClick = onDismiss)
    }
}

fun formatFileSize(bytes: Int): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    return String.format(Locale.US, "%.1f MB", kb / 1024.0)
}
