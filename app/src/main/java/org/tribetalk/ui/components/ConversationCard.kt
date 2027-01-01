package org.tribetalk.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import org.tribetalk.core.TranslationExchange
import org.tribetalk.core.TribeTalkTranslator
import org.tribetalk.core.translation.TranslationConfidence
import org.tribetalk.ui.theme.*

/**
 * Classroom translation card displaying provenance, heuristic confidence,
 * unsupported-term transparency, reverse ambiguity warnings, Student View,
 * Teacher Review/Correction, and honest audio controls.
 */
@Composable
fun ConversationCard(
    exchange: TranslationExchange,
    onPlayAudio: () -> Unit,
    isPlaying: Boolean,
    onPlayApproximateHindiHint: ((String) -> Unit)? = null,
    onOpenStudentView: (() -> Unit)? = null,
    onReviewCorrect: (() -> Unit)? = null,
    onMakeFlashcard: ((String) -> Unit)? = null,
    onGenerateWorksheet: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val badgeColors = when {
        exchange.isTeacherValidated -> EduPrimaryLight to EduPrimaryDark
        !exchange.isSupported -> EduRoseLight to EduRose
        exchange.needsReview || exchange.confidence == TranslationConfidence.LOW_HEURISTIC_PARTIAL ||
            exchange.confidence == TranslationConfidence.NEEDS_REVIEW -> EduAmberLight to EduAmber
        else -> EduIndigoLight to EduIndigoDark
    }

    val badgeLabel = when {
        exchange.isTeacherValidated -> "Teacher Approved"
        !exchange.isSupported -> "Unsupported"
        exchange.needsReview -> "${exchange.provenance.displayLabel} • Review"
        else -> exchange.provenance.displayLabel
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(18.dp)
            ),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header: Source Language, Provenance Badge, Real Latency
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (exchange.sourceLanguage == "hi") "हिन्दी (Hindi)" else "ᱥᱟᱱᱛᱟᱲᱤ (Santali)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badgeColors.first
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeColors.second,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                if (exchange.totalLatencyMs > 0f) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = String.format(java.util.Locale.US, "%.1f ms", exchange.totalLatencyMs),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Source Text
            Text(
                text = exchange.sourceText,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 17.sp
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 2.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // Target Label
            Text(
                text = if (exchange.targetLanguage == "sat") "ᱥᱟᱱᱛᱟᱲᱤ (Santali - Ol Chiki)" else "हिन्दी (Hindi - Devanagari)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (exchange.isSupported) EduPrimaryDark else EduRose
            )

            // Target Text or Explicit Unsupported Notice
            if (exchange.isSupported && exchange.targetText.isNotBlank()) {
                Text(
                    text = exchange.targetText,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = EduIndigoDark,
                    fontSize = 21.sp,
                    lineHeight = 29.sp
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = EduRoseLight,
                    border = BorderStroke(0.8.dp, EduRose.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = exchange.errorMessage.ifBlank {
                            "No verified offline translation found. Tap 'Review / Add' to save a teacher-approved translation."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = EduTextPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Partial/Heuristic/Unsupported Terms Warning
            if (exchange.unsupportedTerms.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = EduAmberLight,
                    border = BorderStroke(0.8.dp, EduAmber.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Untranslated term(s) preserved as written: ${exchange.unsupportedTerms.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = EduTextPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (!exchange.ambiguityNote.isNullOrBlank()) {
                Text(
                    text = exchange.ambiguityNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = EduAmber,
                    fontWeight = FontWeight.Medium
                )
            }

            if (exchange.isSupported && exchange.needsReview && exchange.errorMessage.isNotBlank() && exchange.unsupportedTerms.isEmpty()) {
                Text(
                    text = exchange.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = EduAmber
                )
            }

            // Attribution & Heuristic Label
            val metaText = buildString {
                append(exchange.confidence.displayLabel)
                if (!exchange.sourceAttribution.isNullOrBlank()) {
                    append(" • ${exchange.sourceAttribution}")
                }
            }
            Text(
                text = metaText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Teacher Written Phonetic Hint (clearly marked approximate, NOT native Santali audio)
            if (exchange.isSupported && exchange.targetLanguage == "sat" && exchange.targetText.isNotEmpty()) {
                val phonetics = TribeTalkTranslator.olChikiToSpeechPhonetics(exchange.targetText)
                if (phonetics.isNotBlank() && phonetics != exchange.targetText) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = EduAmberLight,
                        border = BorderStroke(0.8.dp, EduAmber.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Approx. Hindi reading hint (not verified pronunciation): [ $phonetics ]",
                                style = MaterialTheme.typography.bodySmall,
                                color = EduTextPrimary
                            )
                            if (onPlayApproximateHindiHint != null) {
                                TextButton(
                                    onClick = { onPlayApproximateHindiHint(exchange.targetText) },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                    modifier = Modifier.heightIn(min = 32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.RecordVoiceOver,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = EduAmber
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Play approx. Hindi-voice hint (NOT Santali voice)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EduAmber,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Primary Classroom Actions Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onReviewCorrect != null) {
                        FilledTonalButton(
                            onClick = onReviewCorrect,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = EduAmberLight,
                                contentColor = EduAmber
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (exchange.isSupported) "Review / Edit" else "Add Translation",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (onOpenStudentView != null && exchange.isSupported) {
                        FilledTonalButton(
                            onClick = onOpenStudentView,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = EduIndigoLight,
                                contentColor = EduIndigoDark
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Icon(Icons.Rounded.Fullscreen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Student",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Copy & Honest Playback Buttons
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (exchange.isSupported && exchange.targetText.isNotBlank()) {
                        IconButton(
                            onClick = {
                                val clipboard = ContextCompat.getSystemService(context, ClipboardManager::class.java)
                                clipboard?.setPrimaryClip(ClipData.newPlainText("Translation", exchange.targetText))
                                Toast.makeText(context, "Translation copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy Translation",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }

                        IconButton(
                            onClick = onPlayAudio,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (isPlaying) EduPrimaryLight else MaterialTheme.colorScheme.primaryContainer)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (exchange.targetLanguage == "sat") {
                                    "Check or play Santali audio"
                                } else {
                                    "Play Hindi audio"
                                },
                                tint = EduPrimaryDark,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            // FLN Bridges
            if (exchange.isSupported && (onMakeFlashcard != null || onGenerateWorksheet != null)) {
                val instructionText = if (exchange.sourceLanguage == "hi") exchange.sourceText else exchange.targetText
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onMakeFlashcard != null) {
                        OutlinedButton(
                            onClick = { onMakeFlashcard(instructionText) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, EduPrimary.copy(alpha = 0.4f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                        ) {
                            Icon(Icons.Rounded.Style, contentDescription = null, modifier = Modifier.size(15.dp), tint = EduPrimaryDark)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Flashcard", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = EduPrimaryDark)
                        }
                    }
                    if (onGenerateWorksheet != null) {
                        OutlinedButton(
                            onClick = { onGenerateWorksheet(instructionText) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, EduIndigo.copy(alpha = 0.4f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                        ) {
                            Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(15.dp), tint = EduIndigoDark)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Worksheet", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = EduIndigoDark)
                        }
                    }
                }
            }
        }
    }
}
