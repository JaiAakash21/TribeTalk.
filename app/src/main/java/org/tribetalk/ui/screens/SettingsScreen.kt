package org.tribetalk.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.tribetalk.BuildConfig
import org.tribetalk.core.translation.Language
import org.tribetalk.ui.theme.*

/**
 * Settings, live offline diagnostics, dataset attribution, privacy disclosure,
 * and local data management screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: TranslationViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val diagnostics by viewModel.voiceDiagnostics.collectAsState()
    val counts by viewModel.memoryCounts.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()

    var showClearConfirm by remember { mutableStateOf(false) }
    var showClearAudioConfirm by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val content = context.contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    if (content != null) {
                        viewModel.importCsvContent(content)
                    } else {
                        viewModel.notifyStatusMessage("Could not open the selected CSV file.")
                    }
                } catch (e: Exception) {
                    viewModel.notifyStatusMessage("Import failed: ${e.message ?: "unable to read file"}.")
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val csv = viewModel.buildExportCsv(userOnly = false)
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("output stream unavailable")
                    out.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
                    viewModel.notifyStatusMessage("Exported ${counts.total} translation memory entries to CSV.")
                } catch (e: Exception) {
                    viewModel.notifyStatusMessage("Export failed: ${e.message ?: "unable to write file"}.")
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshDiagnostics()
        viewModel.refreshMemory()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Settings & Offline Info",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = EduIndigoDark
                        )
                        Text(
                            text = "Capabilities, Privacy, Attribution & Data",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refreshDiagnostics() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Re-check Speech & Model Status", tint = EduIndigoDark)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outline)
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (statusMessage != null) {
                item {
                    Surface(
                        color = EduAmberLight,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, EduAmber.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(statusMessage!!, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            IconButton(onClick = { viewModel.clearStatusMessage() }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            // 1. Supported Languages & Future Architecture
            item {
                SettingsSectionCard(title = "Languages & Scope") {
                    Language.entries.forEach { lang ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${lang.englishName} (${lang.nativeName}) • ${lang.scriptName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = lang.speechOutputCapabilityNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (lang.isImplemented) EduPrimaryLight else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = if (lang.isImplemented) "Text Ready" else "Planned",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (lang.isImplemented) EduPrimaryDark else EduTextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (lang != Language.entries.last()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = EduBorderSubtle)
                        }
                    }
                }
            }

            // 2. Live Speech & Model Diagnostics
            item {
                SettingsSectionCard(title = "Offline Capability & Speech Services") {
                    DiagnosticRow("Offline Text Translation", "Active (curated TM + phrase/lexicon rules)")
                    DiagnosticRow("IndicTrans2 Neural NMT ONNX", if (diagnostics.isIndicTrans2NmtInstalled) "Model files found on device" else "Not installed (external download)")
                    DiagnosticRow("Hindi ONNX ASR (IndicConformer)", if (diagnostics.isHindiOnnxAsrInstalled) "Model files found on device" else "Not installed (external download)")
                    DiagnosticRow("Santali ONNX ASR (IndicConformer)", if (diagnostics.isSantaliOnnxAsrInstalled) "Model files found on device" else "Not installed (external download)")
                    DiagnosticRow("Qwen 0.5B SLM (Worksheets)", if (diagnostics.isQwenSlmInstalled) "Model files found on device" else "Not installed (deterministic planner active)")
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = EduBorderSubtle)
                    DiagnosticRow("Hindi Speech Input", diagnostics.hindiAsrCapability.displayLabel)
                    DiagnosticRow("Santali Speech Input", diagnostics.santaliAsrCapability.displayLabel)
                    DiagnosticRow("Hindi Speech Output (TTS)", diagnostics.hindiTtsCapability.displayLabel)
                    DiagnosticRow("Santali Speech Output (TTS)", diagnostics.santaliTtsCapability.displayLabel)
                    DiagnosticRow("Santali Bundled Asset Clips", "${diagnostics.santaliRecordedAssetCount} bundled")
                    DiagnosticRow("Santali Teacher-Recorded Clips", "${diagnostics.santaliTeacherRecordedCount} saved locally")
                    DiagnosticRow("Physical 2 GB Tablet Verification", "Not verified in this build environment")
                }
            }

            // 3. Translation Limitations
            item {
                SettingsSectionCard(title = "Known Limitations") {
                    Text(
                        text = "• Offline text translation covers curated classroom phrases, seeded bilingual entries, community corpus matches, and dictionary word-by-word fallback. It is NOT general-purpose neural translation unless IndicTrans2 ONNX weights are installed.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Unsupported words are never silently transliterated into fabricated Santali or Hindi translations. They are preserved verbatim and flagged for teacher review.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Reverse translations (Santali -> Hindi) have smaller curated coverage (${counts.santaliToHindi} exact entries) and display ambiguity notices where one Santali word maps to multiple Hindi meanings.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Native Santali TTS is not bundled and Hindi TTS is never disguised as Santali speech. Ol Chiki text is shown as the student-facing fallback.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // 4. Dataset & Attribution
            item {
                SettingsSectionCard(title = "Dataset & License Attribution") {
                    DiagnosticRow("Total Effective Entries", "${counts.total}")
                    DiagnosticRow("Curated (Unreviewed)", "${counts.curated}")
                    DiagnosticRow("Teacher Approved (Local)", "${counts.teacherApproved}")
                    DiagnosticRow("Pending Review", "${counts.pendingReview}")
                    DiagnosticRow("Needs Review (Flagged)", "${counts.needsReview}")
                    DiagnosticRow("Rejected", "${counts.rejected}")
                    DiagnosticRow("Community Corpus (Tatoeba)", "${counts.communityCorpus}")
                    DiagnosticRow("Direction Hi -> Sat / Sat -> Hi", "${counts.hindiToSantali} / ${counts.santaliToHindi}")
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = EduBorderSubtle)
                    Text(
                        text = "Community parallel pairs sourced from Tatoeba (https://tatoeba.org) are licensed under CC-BY-2.0-FR with per-row source IDs preserved in curated_hi_sat.csv. Repository phrases and seed entries are Apache-2.0 and await independent fluent Santali speaker certification. FLN curriculum contains 103 cards and 82 SVG assets (82 indexed in manifest.json): 23 72x72 icons match OpenMoji (HfG Schwäbisch Gmünd, https://openmoji.org), licensed under CC BY-SA 4.0 (https://creativecommons.org/licenses/by-sa/4.0/); ShareAlike applies to modified derivatives.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 5. Data Management
            item {
                SettingsSectionCard(title = "Local Data Management") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain")) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Import CSV")
                        }
                        OutlinedButton(
                            onClick = { exportLauncher.launch("tribetalk_translation_memory.csv") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export CSV")
                        }
                    }
                    OutlinedButton(
                        onClick = { showClearConfirm = true },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = EduRose),
                        border = BorderStroke(1.dp, EduRose.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear Teacher / Imported Entries (${counts.userGenerated})")
                    }
                    OutlinedButton(
                        onClick = { showClearAudioConfirm = true },
                        enabled = diagnostics.santaliTeacherRecordedCount > 0,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = EduRose),
                        border = BorderStroke(1.dp, EduRose.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Rounded.MicOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear Local Santali Recordings (${diagnostics.santaliTeacherRecordedCount})")
                    }
                }
            }

            // 6. Privacy & App Info
            item {
                SettingsSectionCard(title = "Privacy & Application Info") {
                    Text(
                        text = "• No INTERNET permission is declared in this APK. Core translation, flashcards, worksheets, and translation memory operate strictly offline.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Microphone permission is requested only when you tap the microphone button. Audio is not recorded in the background or saved to disk.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Android cloud auto-backup is disabled (allowBackup=false). Teacher Review mode is a local UI workflow without authentication.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Note: If you choose system Android SpeechRecognizer without offline Hindi packs, Android itself may route speech audio over the network.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = EduBorderSubtle)
                    DiagnosticRow("Application", "TribeTalk (Team Alchemists)")
                    DiagnosticRow("SIH 2026 Problem Statement", "SIH26042 (Govt. of Jharkhand)")
                    DiagnosticRow("Version", "${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})")
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear Teacher Entries?") },
            text = {
                Text("This removes ${counts.userGenerated} locally added, approved, or imported entries. The bundled curated dataset remains intact.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearUserEntries()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EduRose)
                ) {
                    Text("Clear", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showClearAudioConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAudioConfirm = false },
            title = { Text("Clear Local Recordings?") },
            text = {
                Text("This permanently deletes ${diagnostics.santaliTeacherRecordedCount} teacher-recorded Santali phrase clip(s) from this device.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllSantaliRecordings()
                        showClearAudioConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EduRose)
                ) {
                    Text("Delete Clips", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAudioConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = EduIndigoDark
            )
            content()
        }
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.45f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.55f)
        )
    }
}
