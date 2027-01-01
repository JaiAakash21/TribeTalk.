package org.tribetalk.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.tribetalk.core.translation.EducationalCategory
import org.tribetalk.core.translation.Language
import org.tribetalk.core.translation.ValidationStatus
import org.tribetalk.ui.theme.EduAmber
import org.tribetalk.ui.theme.EduIndigoDark
import org.tribetalk.ui.theme.EduPrimary

/**
 * Reusable teacher review / correction / new-entry dialog.
 * Validates against blank source/target entries before approval.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeacherReviewDialog(
    initialSourceText: String,
    initialTargetText: String,
    initialSourceLanguage: Language,
    initialTargetLanguage: Language,
    initialCategory: EducationalCategory = EducationalCategory.CLASSROOM_INSTRUCTIONS,
    initialNotes: String = "",
    title: String = "Teacher Review & Correction",
    onDismiss: () -> Unit,
    onSave: (
        sourceText: String,
        targetText: String,
        sourceLanguage: Language,
        targetLanguage: Language,
        category: EducationalCategory,
        status: ValidationStatus,
        notes: String
    ) -> Unit
) {
    var sourceText by remember { mutableStateOf(initialSourceText) }
    var targetText by remember { mutableStateOf(initialTargetText) }
    var srcLang by remember { mutableStateOf(initialSourceLanguage) }
    var tgtLang by remember { mutableStateOf(initialTargetLanguage) }
    var category by remember { mutableStateOf(initialCategory) }
    var notes by remember { mutableStateOf(initialNotes) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var categoryExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = EduIndigoDark
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Local classroom mode: corrections are saved on this device only (no login or role-based access control).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Direction toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = srcLang == Language.HINDI && tgtLang == Language.SANTALI,
                        onClick = {
                            srcLang = Language.HINDI
                            tgtLang = Language.SANTALI
                        },
                        label = { Text("Hindi -> Santali") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = srcLang == Language.SANTALI && tgtLang == Language.HINDI,
                        onClick = {
                            srcLang = Language.SANTALI
                            tgtLang = Language.HINDI
                        },
                        label = { Text("Santali -> Hindi") },
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = sourceText,
                    onValueChange = {
                        sourceText = it
                        validationError = null
                    },
                    label = { Text("Source (${srcLang.englishName} - ${srcLang.scriptName})") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    maxLines = 3
                )

                OutlinedTextField(
                    value = targetText,
                    onValueChange = {
                        targetText = it
                        validationError = null
                    },
                    label = { Text("Translation (${tgtLang.englishName} - ${tgtLang.scriptName})") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    maxLines = 3
                )

                ExposedDropdownMenuBox(
                    expanded = categoryExpanded,
                    onExpandedChange = { categoryExpanded = !categoryExpanded }
                ) {
                    OutlinedTextField(
                        value = category.displayName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Educational Category") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true),
                        shape = RoundedCornerShape(12.dp)
                    )
                    ExposedDropdownMenu(
                        expanded = categoryExpanded,
                        onDismissRequest = { categoryExpanded = false }
                    ) {
                        EducationalCategory.entries.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat.displayName) },
                                onClick = {
                                    category = cat
                                    categoryExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes / Context (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    maxLines = 2
                )

                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        if (sourceText.isBlank() || targetText.isBlank()) {
                            validationError = "Both source and translation are required."
                        } else if (sourceText.length > 500 || targetText.length > 500) {
                            validationError = "Entries must be 500 characters or fewer."
                        } else {
                            onSave(
                                sourceText,
                                targetText,
                                srcLang,
                                tgtLang,
                                category,
                                ValidationStatus.PENDING_REVIEW,
                                notes
                            )
                        }
                    }
                ) {
                    Text("Save Draft", color = EduAmber)
                }
                Button(
                    onClick = {
                        if (sourceText.isBlank() || targetText.isBlank()) {
                            validationError = "Cannot approve a blank source or translation."
                        } else if (sourceText.length > 500 || targetText.length > 500) {
                            validationError = "Entries must be 500 characters or fewer."
                        } else {
                            onSave(
                                sourceText,
                                targetText,
                                srcLang,
                                tgtLang,
                                category,
                                ValidationStatus.TEACHER_APPROVED,
                                notes
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EduPrimary)
                ) {
                    Text("Approve", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
