package org.tribetalk.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.tribetalk.core.TranslationExchange
import org.tribetalk.core.translation.EducationalCategory
import org.tribetalk.core.translation.Language
import org.tribetalk.core.translation.TextNormalizer
import org.tribetalk.core.translation.TranslationEntry
import org.tribetalk.core.translation.TranslationProvenance
import org.tribetalk.core.translation.ValidationStatus
import org.tribetalk.ui.components.RecordSantaliAudioDialog
import org.tribetalk.ui.components.StudentDisplayDialog
import org.tribetalk.ui.components.TeacherReviewDialog
import org.tribetalk.ui.theme.*

/**
 * Unified offline Translation Memory & Teacher Review Queue screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslationMemoryScreen(
    viewModel: TranslationViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val entries by viewModel.memoryEntries.collectAsState()
    val counts by viewModel.memoryCounts.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val voiceDiagnostics by viewModel.voiceDiagnostics.collectAsState()
    val recordedKeys by viewModel.recordedSantaliKeys.collectAsState()

    var subTab by remember { mutableIntStateOf(0) } // 0 = All Memory, 1 = Review Queue
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<EducationalCategory?>(null) }
    var directionFilter by remember { mutableStateOf<String>("ALL") } // ALL, HI_SAT, SAT_HI
    var statusFilter by remember { mutableStateOf<ValidationStatus?>(null) }

    var editingEntry by remember { mutableStateOf<TranslationEntry?>(null) }
    var recordingEntry by remember { mutableStateOf<TranslationEntry?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var studentViewExchange by remember { mutableStateOf<TranslationExchange?>(null) }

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
        viewModel.refreshMemory()
    }

    val pendingTotal = counts.pendingReview + counts.needsReview
    val filteredEntries = remember(entries, subTab, searchQuery, selectedCategory, directionFilter, statusFilter) {
        entries.filter { e ->
            if (subTab == 1 && e.validationStatus != ValidationStatus.PENDING_REVIEW && e.validationStatus != ValidationStatus.NEEDS_REVIEW) {
                return@filter false
            }
            if (subTab == 0 && statusFilter != null && e.validationStatus != statusFilter) {
                return@filter false
            }
            if (selectedCategory != null && e.category != selectedCategory) {
                return@filter false
            }
            when (directionFilter) {
                "HI_SAT" -> if (!(e.sourceLanguage == Language.HINDI && e.targetLanguage == Language.SANTALI)) return@filter false
                "SAT_HI" -> if (!(e.sourceLanguage == Language.SANTALI && e.targetLanguage == Language.HINDI)) return@filter false
            }
            if (searchQuery.isNotBlank()) {
                val q = searchQuery.trim().lowercase()
                val hay = "${e.sourceText} ${e.targetText} ${e.category.displayName} ${e.notes} ${e.sourceId}".lowercase()
                if (!hay.contains(q)) return@filter false
            }
            true
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Translation Memory",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = EduIndigoDark
                        )
                        Text(
                            text = "${counts.total} offline entries • ${counts.teacherApproved} teacher-approved",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { importLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain")) }) {
                        Icon(
                            imageVector = Icons.Rounded.FileUpload,
                            contentDescription = "Import CSV",
                            tint = EduIndigoDark
                        )
                    }
                    IconButton(onClick = { exportLauncher.launch("tribetalk_translation_memory.csv") }) {
                        Icon(
                            imageVector = Icons.Rounded.FileDownload,
                            contentDescription = "Export CSV",
                            tint = EduIndigoDark
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outline)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = EduPrimary,
                contentColor = Color.White
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add Translation Entry")
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Sub-tab switcher: Phrasebook vs Teacher Review Queue
            TabRow(
                selectedTabIndex = subTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = EduIndigoDark
            ) {
                Tab(
                    selected = subTab == 0,
                    onClick = { subTab = 0 },
                    text = { Text("All Phrases (${counts.total})", fontWeight = FontWeight.SemiBold) }
                )
                Tab(
                    selected = subTab == 1,
                    onClick = { subTab = 1 },
                    text = { Text("Review Queue ($pendingTotal)", fontWeight = FontWeight.SemiBold) }
                )
            }

            if (statusMessage != null) {
                Surface(
                    color = EduAmberLight,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, EduAmber.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = statusMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = EduTextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { viewModel.clearStatusMessage() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss message", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Local mode disclaimer
            Text(
                text = "Local teacher review mode (no login or role-based access control). All changes stay on this device.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search Hindi, Ol Chiki, category, or source ID...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )

            // Direction & Status filters
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = directionFilter == "ALL",
                        onClick = { directionFilter = "ALL" },
                        label = { Text("All Dir") }
                    )
                }
                item {
                    FilterChip(
                        selected = directionFilter == "HI_SAT",
                        onClick = { directionFilter = "HI_SAT" },
                        label = { Text("Hi -> Sat") }
                    )
                }
                item {
                    FilterChip(
                        selected = directionFilter == "SAT_HI",
                        onClick = { directionFilter = "SAT_HI" },
                        label = { Text("Sat -> Hi") }
                    )
                }
                if (subTab == 0) {
                    items(ValidationStatus.entries) { st ->
                        FilterChip(
                            selected = statusFilter == st,
                            onClick = { statusFilter = if (statusFilter == st) null else st },
                            label = { Text(st.displayLabel) }
                        )
                    }
                }
            }

            // Category chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("All Categories") }
                    )
                }
                items(EducationalCategory.entries) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                        label = { Text(cat.displayName) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            if (filteredEntries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (subTab == 1) "No pending entries match your filters." else "No translation memory entries match your search.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredEntries, key = { it.id }) { entry ->
                        MemoryEntryCard(
                            entry = entry,
                            hasAudioClip = entry.targetLanguage == Language.SANTALI &&
                                recordedKeys.contains(TextNormalizer.normalizeKey(entry.targetText)),
                            onApprove = { viewModel.approveEntry(entry.id) },
                            onReject = { viewModel.rejectEntry(entry.id) },
                            onEdit = { editingEntry = entry },
                            onRecordAudio = if (entry.targetLanguage == Language.SANTALI && entry.targetText.isNotBlank()) {
                                { recordingEntry = entry }
                            } else null,
                            onDelete = if (entry.isUserGenerated) {
                                { viewModel.deleteUserEntry(entry.id) }
                            } else null,
                            onStudentView = {
                                studentViewExchange = TranslationExchange(
                                    sourceText = entry.sourceText,
                                    targetText = entry.targetText,
                                    sourceLanguage = entry.sourceLanguage.code,
                                    targetLanguage = entry.targetLanguage.code,
                                    isTeacherValidated = entry.validationStatus == ValidationStatus.TEACHER_APPROVED,
                                    needsReview = entry.validationStatus == ValidationStatus.NEEDS_REVIEW ||
                                        entry.validationStatus == ValidationStatus.PENDING_REVIEW,
                                    isSupported = entry.targetText.isNotBlank() && entry.validationStatus != ValidationStatus.REJECTED,
                                    provenance = entry.provenance
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        TeacherReviewDialog(
            initialSourceText = "",
            initialTargetText = "",
            initialSourceLanguage = Language.HINDI,
            initialTargetLanguage = Language.SANTALI,
            title = "Add Translation Memory Entry",
            onDismiss = { showAddDialog = false },
            onSave = { src, tgt, sLang, tLang, cat, status, notes ->
                viewModel.saveMemoryEntry(src, tgt, sLang, tLang, cat, status, notes) {
                    if (it.isSuccess) showAddDialog = false
                }
            }
        )
    }

    editingEntry?.let { entry ->
        TeacherReviewDialog(
            initialSourceText = entry.sourceText,
            initialTargetText = entry.targetText,
            initialSourceLanguage = entry.sourceLanguage,
            initialTargetLanguage = entry.targetLanguage,
            initialCategory = entry.category,
            initialNotes = entry.notes,
            title = "Edit & Review Translation",
            onDismiss = { editingEntry = null },
            onSave = { src, tgt, sLang, tLang, cat, status, notes ->
                viewModel.saveMemoryEntry(src, tgt, sLang, tLang, cat, status, notes, existingId = entry.id) {
                    if (it.isSuccess) editingEntry = null
                }
            }
        )
    }

    studentViewExchange?.let { ex ->
        val cap = if (ex.targetLanguage == "sat") voiceDiagnostics.santaliTtsCapability else voiceDiagnostics.hindiTtsCapability
        StudentDisplayDialog(
            exchange = ex,
            outputCapability = cap,
            onPlayAudio = { viewModel.playAudio(ex) },
            onDismiss = { studentViewExchange = null }
        )
    }

    recordingEntry?.let { entry ->
        val hasClip = recordedKeys.contains(TextNormalizer.normalizeKey(entry.targetText))
        RecordSantaliAudioDialog(
            santaliText = entry.targetText,
            hasExistingRecording = hasClip,
            onPreviewFile = { file -> viewModel.previewAudioFile(file) },
            onPreviewExisting = { viewModel.playSavedSantaliClip(entry.targetText) },
            onSaveRecording = { tempFile, durMs, consent ->
                viewModel.saveSantaliRecording(entry.targetText, tempFile, durMs, consent) { ok ->
                    if (ok) recordingEntry = null
                }
            },
            onDeleteExisting = {
                viewModel.deleteSantaliRecording(entry.targetText)
                recordingEntry = null
            },
            onDismiss = { recordingEntry = null }
        )
    }
}

@Composable
private fun MemoryEntryCard(
    entry: TranslationEntry,
    hasAudioClip: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onEdit: () -> Unit,
    onRecordAudio: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onStudentView: () -> Unit
) {
    val badgeBg = when (entry.validationStatus) {
        ValidationStatus.TEACHER_APPROVED -> EduPrimaryLight
        ValidationStatus.CURATED -> EduIndigoLight
        ValidationStatus.PENDING_REVIEW, ValidationStatus.NEEDS_REVIEW -> EduAmberLight
        ValidationStatus.REJECTED -> EduRoseLight
    }
    val badgeFg = when (entry.validationStatus) {
        ValidationStatus.TEACHER_APPROVED -> EduPrimaryDark
        ValidationStatus.CURATED -> EduIndigoDark
        ValidationStatus.PENDING_REVIEW, ValidationStatus.NEEDS_REVIEW -> EduAmber
        ValidationStatus.REJECTED -> EduRose
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(8.dp), color = badgeBg) {
                        Text(
                            text = entry.validationStatus.displayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = "${entry.sourceLanguage.code.uppercase()} -> ${entry.targetLanguage.code.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (hasAudioClip) {
                        Surface(shape = RoundedCornerShape(8.dp), color = EduPrimaryLight) {
                            Text(
                                text = "Audio",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = EduPrimaryDark,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = entry.category.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = EduIndigoDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = entry.sourceText,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = entry.targetText.ifBlank { "(empty)" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = EduPrimaryDark,
                fontSize = 18.sp
            )

            val provLine = buildString {
                append(entry.provenance.displayLabel)
                if (entry.license.isNotBlank()) append(" • ${entry.license}")
                if (entry.sourceId.isNotBlank() && entry.provenance == TranslationProvenance.COMMUNITY_CORPUS) {
                    append(" • ${entry.sourceId}")
                }
            }
            Text(
                text = provLine,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (entry.notes.isNotBlank()) {
                Text(
                    text = entry.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = EduTextSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (entry.validationStatus != ValidationStatus.TEACHER_APPROVED) {
                    FilledTonalButton(
                        onClick = onApprove,
                        enabled = entry.targetText.isNotBlank(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = EduPrimaryLight, contentColor = EduPrimaryDark)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Approve", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
                if (entry.validationStatus != ValidationStatus.REJECTED) {
                    TextButton(
                        onClick = onReject,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("Reject", color = EduRose, style = MaterialTheme.typography.labelSmall)
                    }
                }
                TextButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Edit", color = EduIndigoDark, style = MaterialTheme.typography.labelSmall)
                }
                Spacer(modifier = Modifier.weight(1f))
                if (onRecordAudio != null) {
                    IconButton(onClick = onRecordAudio, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = if (hasAudioClip) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                            contentDescription = if (hasAudioClip) "Manage recorded Santali clip" else "Record Santali clip",
                            tint = if (hasAudioClip) EduPrimaryDark else EduAmber
                        )
                    }
                }
                IconButton(onClick = onStudentView, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Fullscreen, contentDescription = "Open Student View", tint = EduIndigoDark)
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete teacher entry", tint = EduRose)
                    }
                }
            }
        }
    }
}
