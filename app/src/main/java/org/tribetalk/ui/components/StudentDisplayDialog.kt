package org.tribetalk.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.tribetalk.audio.SpeechOutputCapability
import org.tribetalk.core.TranslationExchange
import org.tribetalk.ui.theme.*

/**
 * Full-screen, distraction-free student-facing translation display.
 * Designed for legibility in classroom settings across phones and tablets.
 */
@Composable
fun StudentDisplayDialog(
    exchange: TranslationExchange,
    outputCapability: SpeechOutputCapability,
    onPlayAudio: () -> Unit,
    onDismiss: () -> Unit
) {
    val isTargetSantali = exchange.targetLanguage == "sat"
    val audioAvailable = outputCapability == SpeechOutputCapability.AVAILABLE_OFFLINE ||
        outputCapability == SpeechOutputCapability.LOCAL_AUDIO_ASSET

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = EduBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EduIndigoDark
                    ) {
                        Text(
                            text = if (isTargetSantali) "ᱥᱟᱱᱛᱟᱲᱤ  •  Student View" else "हिन्दी  •  Student View",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .background(Color.White, CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Student View",
                            tint = EduIndigoDark
                        )
                    }
                }

                // Large Readable Center Stage
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 900.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (exchange.isTeacherValidated) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = EduPrimaryLight,
                            border = BorderStroke(1.dp, EduPrimary.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Verified,
                                    contentDescription = "Teacher Validated",
                                    tint = EduPrimaryDark,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Teacher Approved",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = EduPrimaryDark
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    } else if (exchange.needsReview || !exchange.isSupported) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = EduAmberLight,
                            border = BorderStroke(1.dp, EduAmber.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = "Needs Review",
                                    tint = EduAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (exchange.isSupported) "Unverified — Teacher review recommended" else "Unsupported phrase",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = EduAmber
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    Text(
                        text = if (exchange.isSupported && exchange.targetText.isNotBlank()) {
                            exchange.targetText
                        } else {
                            "No verified translation yet"
                        },
                        color = if (exchange.isSupported) EduIndigoDark else EduTextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 40.sp,
                        lineHeight = 56.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .semantics {
                                contentDescription = "Translated classroom text"
                            }
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    HorizontalDivider(
                        modifier = Modifier.width(120.dp),
                        color = EduBorder
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = exchange.sourceText,
                        style = MaterialTheme.typography.titleLarge,
                        color = EduTextSecondary,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Bottom Playback / Honest Fallback Area
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (exchange.isSupported && audioAvailable) {
                        Button(
                            onClick = onPlayAudio,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EduPrimary)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isTargetSantali) "Play Santali Audio" else "Play Hindi Audio",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                        }
                    } else if (exchange.isSupported) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = EduAmberLight,
                            border = BorderStroke(1.dp, EduAmber.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = if (isTargetSantali) {
                                    "Santali audio is not available on this device (no native Santali TTS voice or recorded audio pack installed). Ol Chiki text is displayed above."
                                } else {
                                    "Hindi audio playback is unavailable on this device (${outputCapability.displayLabel})."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = EduTextPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
