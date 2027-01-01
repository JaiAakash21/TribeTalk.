package org.tribetalk.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import org.tribetalk.audio.SpeechInputCapability
import org.tribetalk.core.TranslationExchange
import org.tribetalk.core.translation.EducationalCategory
import org.tribetalk.core.translation.Language
import org.tribetalk.ui.components.ConversationCard
import org.tribetalk.ui.components.LanguageSelectorPill
import org.tribetalk.ui.components.RipplePulseButton
import org.tribetalk.ui.components.StatusIndicator
import org.tribetalk.ui.components.StudentDisplayDialog
import org.tribetalk.ui.components.TeacherReviewDialog
import org.tribetalk.ui.components.WaveformVisualizer
import org.tribetalk.ui.theme.*

/**
 * Main classroom translation screen for TribeTalk.
 * Offline text translation is always visible; microphone permission is requested
 * only when the teacher taps the microphone button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: TranslationViewModel,
    flnViewModel: FlnViewModel? = null,
    onNavigateToFlashcards: (() -> Unit)? = null,
    onNavigateToWorksheets: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val isHindiToSantali by viewModel.isHindiToSantali.collectAsState()
    val conversations by viewModel.conversations.collectAsState()
    val isRecording by viewModel.isRecording.collectAsState()
    val amplitude by viewModel.amplitude.collectAsState()
    val textInput by viewModel.textInput.collectAsState()
    val isPlayingAudio by viewModel.isPlayingAudio.collectAsState()
    val pendingRecognized by viewModel.pendingRecognizedText.collectAsState()
    val pendingRecognizedOffline by viewModel.pendingRecognizedWasOffline.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val diagnostics by viewModel.voiceDiagnostics.collectAsState()

    var studentViewExchange by remember { mutableStateOf<TranslationExchange?>(null) }
    var reviewExchange by remember { mutableStateOf<TranslationExchange?>(null) }

    val keyboardController = LocalSoftwareKeyboardController.current
    val windowSizeInfo = rememberWindowSizeInfo()
    val isCompactHeight = windowSizeInfo.isCompactHeight

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.toggleRecording()
        } else {
            viewModel.onMicrophonePermissionDenied()
        }
    }

    val handleMicClick: () -> Unit = {
        if (isRecording) {
            viewModel.toggleRecording()
        } else {
            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPerm) {
                viewModel.toggleRecording()
            } else {
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val srcLang = if (isHindiToSantali) Language.HINDI else Language.SANTALI
    val inputCap = diagnostics.inputCapabilityFor(srcLang)
    val micBadgeText = when (inputCap) {
        SpeechInputCapability.OFFLINE_ONNX_READY -> "Mic: Offline ONNX"
        SpeechInputCapability.OFFLINE_ON_DEVICE_RECOGNIZER -> "Mic: On-device"
        SpeechInputCapability.SYSTEM_RECOGNIZER_MAY_USE_NETWORK -> "Mic: System (may need net)"
        SpeechInputCapability.UNAVAILABLE -> "Mic: Unavailable"
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "TribeTalk",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = EduIndigoDark
                        )
                        if (!isCompactHeight) {
                            Text(
                                text = "Offline Text Ready • Hindi <-> Santali",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (conversations.isNotEmpty()) {
                        IconButton(onClick = { viewModel.clearHistory() }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Clear Session History",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outline)
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(MaterialTheme.colorScheme.background),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Direction & Offline Capability Bar
            if (isCompactHeight) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LanguageSelectorPill(
                        isHindiToSantali = isHindiToSantali,
                        onSwapDirection = { viewModel.swapDirection() }
                    )
                    StatusIndicator(state = uiState)
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LanguageSelectorPill(
                        isHindiToSantali = isHindiToSantali,
                        onSwapDirection = { viewModel.swapDirection() }
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusIndicator(state = uiState)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = EduPrimaryLight
                        ) {
                            Text(
                                text = "Text: Offline",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = EduPrimaryDark,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (inputCap == SpeechInputCapability.UNAVAILABLE) EduAmberLight else EduIndigoLight
                        ) {
                            Text(
                                text = micBadgeText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (inputCap == SpeechInputCapability.UNAVAILABLE) EduAmber else EduIndigoDark,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // Dismissible feedback banner (permission denied, audio unavailable, unsupported notice, etc.)
            if (statusMessage != null) {
                Surface(
                    color = EduAmberLight,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, EduAmber.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null, tint = EduAmber, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = statusMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = EduTextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { viewModel.clearStatusMessage() }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss message", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Editable Recognized Speech Preview Card (verify before translating!)
            if (pendingRecognized != null) {
                Surface(
                    color = EduIndigoLight,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, EduIndigo.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (pendingRecognizedOffline) {
                                "Recognized speech (offline) — review or edit:"
                            } else {
                                "Recognized speech (system recognizer) — review or edit:"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = EduIndigoDark
                        )
                        OutlinedTextField(
                            value = pendingRecognized!!,
                            onValueChange = { viewModel.onPendingRecognizedTextChanged(it) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            singleLine = false,
                            maxLines = 3
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                        ) {
                            TextButton(onClick = { viewModel.dismissRecognizedText() }) {
                                Text("Discard")
                            }
                            Button(
                                onClick = { viewModel.confirmRecognizedTextAndTranslate() },
                                colors = ButtonDefaults.buttonColors(containerColor = EduPrimary)
                            ) {
                                Text("Translate", fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    }
                }
            }

            // Main Conversation Stream or Empty State
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
                    .padding(horizontal = 16.dp)
            ) {
                if (conversations.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            modifier = Modifier.size(56.dp),
                            shape = CircleShape,
                            color = EduIndigoLight
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Translate,
                                    contentDescription = null,
                                    tint = EduIndigoDark,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Offline Classroom Translator",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = EduIndigoDark
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = "Type a phrase below, tap the microphone (when supported), or pick a curated classroom instruction.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "Curated Classroom Phrases (Unreviewed Baseline)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = EduPrimaryDark
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        val quickPrompts = if (isHindiToSantali) {
                            listOf("नमस्ते", "किताब निकालो", "घेरे में बैठो", "ध्यान से सुनो", "हाथ ऊपर करो", "बैठ जाओ")
                        } else {
                            listOf("ᱡᱚᱦᱟᱨ", "ᱫᱩᱲᱩᱵ ᱯᱮ", "ᱛᱤᱸᱜᱩᱱ ᱯᱮ", "ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ", "ᱫᱷᱮᱭᱟᱱ ᱛᱮ ᱟᱸᱡᱚᱢ ᱯᱮ")
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                        ) {
                            quickPrompts.take(3).forEach { prompt ->
                                Surface(
                                    onClick = { viewModel.translateDirect(prompt) },
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    shadowElevation = 1.dp
                                ) {
                                    Text(
                                        text = prompt,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                        ) {
                            quickPrompts.drop(3).forEach { prompt ->
                                Surface(
                                    onClick = { viewModel.translateDirect(prompt) },
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    shadowElevation = 1.dp
                                ) {
                                    Text(
                                        text = prompt,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(vertical = 10.dp)
                    ) {
                        items(conversations) { exchange ->
                            ConversationCard(
                                exchange = exchange,
                                onPlayAudio = { viewModel.playAudio(exchange) },
                                isPlaying = isPlayingAudio,
                                onPlayApproximateHindiHint = if (exchange.targetLanguage == "sat" && exchange.isSupported) {
                                    { olChiki -> viewModel.playApproximateHindiHint(olChiki) }
                                } else null,
                                onOpenStudentView = { studentViewExchange = exchange },
                                onReviewCorrect = { reviewExchange = exchange },
                                onMakeFlashcard = if (flnViewModel != null) {
                                    { prompt ->
                                        flnViewModel.createCustomFlashcard(prompt)
                                        onNavigateToFlashcards?.invoke()
                                    }
                                } else null,
                                onGenerateWorksheet = if (flnViewModel != null) {
                                    { prompt ->
                                        flnViewModel.generateWorksheetFromTopic(prompt)
                                        onNavigateToWorksheets?.invoke()
                                    }
                                } else null
                            )
                        }
                    }
                }
            }

            // Always-visible Text Input Bar + Mic Control Center
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .border(width = 1.dp, color = MaterialTheme.colorScheme.outline)
                    .padding(
                        top = if (isCompactHeight) 6.dp else 10.dp,
                        bottom = if (isCompactHeight) 8.dp else 12.dp,
                        start = 16.dp,
                        end = 16.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 4.dp else 8.dp)
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 840.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 4.dp else 8.dp)
                ) {
                    if (isRecording || isPlayingAudio) {
                        WaveformVisualizer(
                            amplitude = amplitude,
                            isActive = true,
                            barColor = EduPrimary,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = textInput,
                            onValueChange = { viewModel.onTextInputChanged(it) },
                            placeholder = {
                                Text(
                                    text = if (isHindiToSantali) "Type Hindi (Devanagari)..." else "Type Santali (Ol Chiki)...",
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            trailingIcon = {
                                if (textInput.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.clearTextInput() }) {
                                        Icon(Icons.Rounded.Clear, contentDescription = "Clear Input")
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(24.dp),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                focusedBorderColor = EduPrimary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                viewModel.translateManualText()
                                keyboardController?.hide()
                            })
                        )

                        IconButton(
                            onClick = {
                                viewModel.translateManualText()
                                keyboardController?.hide()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(EduPrimary)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Translate text",
                                tint = Color.White
                            )
                        }

                        if (isRecording) {
                            IconButton(
                                onClick = { viewModel.cancelRecording() },
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(EduRoseLight)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cancel recording",
                                    tint = EduRose
                                )
                            }
                        }

                        RipplePulseButton(
                            isRecording = isRecording,
                            onClick = handleMicClick
                        )
                    }
                }
            }
        }
    }

    studentViewExchange?.let { ex ->
        val cap = if (ex.targetLanguage == "sat") diagnostics.santaliTtsCapability else diagnostics.hindiTtsCapability
        StudentDisplayDialog(
            exchange = ex,
            outputCapability = cap,
            onPlayAudio = { viewModel.playAudio(ex) },
            onDismiss = { studentViewExchange = null }
        )
    }

    reviewExchange?.let { ex ->
        val sLang = Language.fromCode(ex.sourceLanguage) ?: Language.HINDI
        val tLang = Language.fromCode(ex.targetLanguage) ?: Language.SANTALI
        TeacherReviewDialog(
            initialSourceText = ex.sourceText,
            initialTargetText = ex.targetText,
            initialSourceLanguage = sLang,
            initialTargetLanguage = tLang,
            initialCategory = EducationalCategory.CLASSROOM_INSTRUCTIONS,
            title = if (ex.isSupported) "Review & Correct Translation" else "Add Missing Translation",
            onDismiss = { reviewExchange = null },
            onSave = { src, tgt, sl, tl, cat, status, notes ->
                viewModel.saveMemoryEntry(
                    sourceText = src,
                    targetText = tgt,
                    sourceLanguage = sl,
                    targetLanguage = tl,
                    category = cat,
                    status = status,
                    notes = notes,
                    existingId = ex.matchedEntryId
                ) {
                    if (it.isSuccess) reviewExchange = null
                }
            }
        )
    }
}
