package org.tribetalk.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import org.tribetalk.audio.PhraseAudioRecorder
import org.tribetalk.audio.RecordedPhraseAudioStore
import org.tribetalk.ui.theme.EduAmber
import org.tribetalk.ui.theme.EduIndigoDark
import org.tribetalk.ui.theme.EduPrimary
import org.tribetalk.ui.theme.EduRose
import java.io.File

/**
 * Dialog enabling teachers or fluent Santali assistants to record, preview,
 * save (with explicit local-only consent), or delete a phrase audio clip.
 * Audio stays inside app-private storage and is never uploaded.
 */
@Composable
fun RecordSantaliAudioDialog(
    santaliText: String,
    hasExistingRecording: Boolean,
    onPreviewFile: (File) -> Unit,
    onPreviewExisting: () -> Unit,
    onSaveRecording: (tempFile: File, durationMs: Long, consentConfirmed: Boolean) -> Unit,
    onDeleteExisting: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val recorder = remember(context) { PhraseAudioRecorder(context.applicationContext) }
    var isRecording by remember { mutableStateOf(false) }
    var capturedFile by remember { mutableStateOf<File?>(null) }
    var capturedDurationMs by remember { mutableLongStateOf(0L) }
    var consentConfirmed by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            recorder.cancel()
            capturedFile?.delete()
        }
    }

    val startRec: () -> Unit = {
        errorMsg = null
        capturedFile?.delete()
        capturedFile = null
        capturedDurationMs = 0L
        if (recorder.start { msg -> errorMsg = msg }) {
            isRecording = true
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startRec()
        } else {
            errorMsg = "Microphone permission denied. Recording is optional; Ol Chiki text remains available."
        }
    }

    AlertDialog(
        onDismissRequest = {
            recorder.cancel()
            onDismiss()
        },
        title = {
            Text(
                text = "Record Santali Phrase Audio",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = EduIndigoDark
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = santaliText,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = EduPrimary
                )
                Text(
                    text = "Max ${RecordedPhraseAudioStore.MAX_DURATION_MS / 1000}s clip stored locally in app-private storage (no speaker identity collected, never uploaded).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (isRecording) {
                                isRecording = false
                                val res = recorder.stop()
                                if (res != null) {
                                    capturedFile = res.first
                                    capturedDurationMs = res.second
                                } else {
                                    errorMsg = "Recording was too short or failed to save."
                                }
                            } else {
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) startRec()
                                else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRecording) EduRose else EduPrimary
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isRecording) "Stop" else "Record")
                    }

                    val readyFile = capturedFile
                    if (readyFile != null) {
                        OutlinedButton(onClick = { onPreviewFile(readyFile) }) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Preview (${(capturedDurationMs / 1000.0).let { String.format(java.util.Locale.US, "%.1fs", it) }})")
                        }
                    } else if (hasExistingRecording) {
                        OutlinedButton(onClick = onPreviewExisting) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Play Saved")
                        }
                    }
                }

                if (capturedFile != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = consentConfirmed,
                            onCheckedChange = {
                                consentConfirmed = it
                                errorMsg = null
                            }
                        )
                        Text(
                            text = "I confirm the speaker consents to storing this clip locally for classroom playback only.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (hasExistingRecording && capturedFile == null) {
                    TextButton(onClick = onDeleteExisting) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = EduRose, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Delete Saved Clip", color = EduRose)
                    }
                }

                errorMsg?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = EduAmber,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            if (capturedFile != null) {
                Button(
                    onClick = {
                        if (!consentConfirmed) {
                            errorMsg = "Please confirm speaker consent before saving."
                        } else {
                            val file = capturedFile ?: return@Button
                            capturedFile = null
                            onSaveRecording(file, capturedDurationMs, true)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EduPrimary)
                ) {
                    Text("Save Clip", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                recorder.cancel()
                onDismiss()
            }) {
                Text("Close")
            }
        }
    )
}
