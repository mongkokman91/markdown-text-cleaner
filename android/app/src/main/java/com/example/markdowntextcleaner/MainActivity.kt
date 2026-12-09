package com.example.markdowntextcleaner

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.markdowntextcleaner.ui.theme.MarkdownTextCleanerTheme
import java.io.IOException

class CleanerEditorViewModel : ViewModel() {
    internal var draft by mutableStateOf(CleanedTextDraft())
    internal var manualInput by mutableStateOf("")
    internal var manualMode by mutableStateOf(false)
    internal var initialized = false
}

class MainActivity : ComponentActivity() {

    private val editor by lazy(LazyThreadSafetyMode.NONE) {
        ViewModelProvider(this)[CleanerEditorViewModel::class.java]
    }

    private val createDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri: Uri? ->
        val text = editor.draft.pendingSave
        editor.draft = editor.draft.endSave()
        when {
            uri == null -> Toast.makeText(this, "Save cancelled", Toast.LENGTH_SHORT).show()
            text == null -> Toast.makeText(this, "Text is no longer available to save", Toast.LENGTH_SHORT).show()
            else -> saveTextToUri(uri, text)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // A configuration change must not process the original share again or undo edits.
        if (!editor.initialized) {
            editor.initialized = true
            if (savedInstanceState == null) {
                handleIntent(intent)
            } else {
                editor.draft = CleanedTextDraft(
                    text = savedInstanceState.getString(EDITED_TEXT),
                    pendingSave = savedInstanceState.getString(PENDING_SAVE)
                )
                editor.manualInput = savedInstanceState.getString(MANUAL_INPUT).orEmpty()
                editor.manualMode = savedInstanceState.getBoolean(MANUAL_MODE)
            }
        }

        setContent {
            MarkdownTextCleanerTheme {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    topBar = {
                        @OptIn(ExperimentalMaterial3Api::class)
                        TopAppBar(
                            title = { Text("Markdown Text Cleaner") },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                ) { innerPadding ->
                    MainScreen(
                        modifier = Modifier
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding)
                            .imePadding(),
                        cleanedText = editor.draft.text,
                        manualInput = editor.manualInput,
                        manualMode = editor.manualMode,
                        onManualInputChanged = { editor.manualInput = it },
                        onManualModeChanged = { editor.manualMode = it },
                        onCleanClicked = { cleanIntoEditor(editor.manualInput) },
                        onTextChanged = { editor.draft = editor.draft.edit(it) },
                        onClearClicked = {
                            editor.draft = editor.draft.clear()
                            editor.manualInput = ""
                            editor.manualMode = false
                        },
                        onSaveClicked = { beginSave() },
                        onShareClicked = { shareCleanedText() },
                        onCopyClicked = { editor.draft.textForExport?.let(::copyToClipboard) }
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Small drafts can also survive process recreation. Larger drafts stay in the
        // ViewModel during rotation without putting large payloads into Android's Binder.
        editor.draft.text?.takeIf { it.length <= MAX_SAVED_CHARS }?.let { outState.putString(EDITED_TEXT, it) }
        editor.draft.pendingSave?.takeIf { it.length <= MAX_SAVED_CHARS }?.let { outState.putString(PENDING_SAVE, it) }
        editor.manualInput.takeIf { it.length <= MAX_SAVED_CHARS }?.let { outState.putString(MANUAL_INPUT, it) }
        outState.putBoolean(MANUAL_MODE, editor.manualMode)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun cleanIntoEditor(text: String) {
        editor.draft = editor.draft.clean(text)
        editor.manualInput = ""
        editor.manualMode = false
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Cleaned Text", text))
        Toast.makeText(this, "Copied text to clipboard", Toast.LENGTH_SHORT).show()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.let { text ->
                cleanIntoEditor(text)
                // Preserve the quick-copy behavior for use from Android's Share menu.
                editor.draft.textForExport?.let(::copyToClipboard)
            }
        }
    }

    private fun beginSave() {
        if (editor.draft.textForExport == null || editor.draft.pendingSave != null) return
        editor.draft = editor.draft.beginSave()
        try {
            createDocumentLauncher.launch("Cleaned_AI_Prompt.md")
        } catch (e: android.content.ActivityNotFoundException) {
            editor.draft = editor.draft.endSave()
            Toast.makeText(this, "No app is available to save this file", Toast.LENGTH_LONG).show()
        }
    }

    private fun shareCleanedText() {
        val text = editor.draft.textForExport ?: return
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, text)
            type = "text/plain"
        }
        startActivity(Intent.createChooser(sendIntent, "Share Cleaned Text"))
    }

    private fun saveTextToUri(uri: Uri, text: String) {
        try {
            val outputStream = contentResolver.openOutputStream(uri)
                ?: throw IOException("The file provider did not open the document.")
            outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(text)
            }
            Toast.makeText(this, "Saved successfully!", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Failed to save: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private companion object {
        const val EDITED_TEXT = "editor.text"
        const val PENDING_SAVE = "editor.pendingSave"
        const val MANUAL_INPUT = "editor.manualInput"
        const val MANUAL_MODE = "editor.manualMode"
        const val MAX_SAVED_CHARS = 32_768
    }
}

@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    cleanedText: String?,
    manualInput: String,
    manualMode: Boolean,
    onManualInputChanged: (String) -> Unit,
    onManualModeChanged: (Boolean) -> Unit,
    onCleanClicked: () -> Unit,
    onTextChanged: (String) -> Unit,
    onClearClicked: () -> Unit,
    onSaveClicked: () -> Unit,
    onShareClicked: () -> Unit,
    onCopyClicked: () -> Unit
) {
    val content = cleanedText.orEmpty()
    val wordCount = remember(content) {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) 0 else trimmed.split(Regex("\\s+")).size
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (cleanedText == null && !manualMode) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "No shared text received yet.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Button(onClick = { onManualModeChanged(true) }) {
                        Text("Paste Text Manually")
                    }
                }
            }
        } else if (cleanedText == null) {
            OutlinedTextField(
                value = manualInput,
                onValueChange = onManualInputChanged,
                label = { Text("Paste Markdown or text to clean") },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = onCleanClicked, modifier = Modifier.weight(1f)) {
                    Text("Clean Text")
                }
                OutlinedButton(
                    onClick = { onManualModeChanged(false) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$wordCount words | ${content.length} characters",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onCopyClicked, enabled = content.isNotEmpty()) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy Text")
                }
                IconButton(onClick = onShareClicked, enabled = content.isNotEmpty()) {
                    Icon(Icons.Default.Share, contentDescription = "Share Text")
                }
            }

            OutlinedTextField(
                value = cleanedText,
                onValueChange = onTextChanged,
                label = { Text("Edit cleaned text") },
                // The input manages cursor, selection and scrolling itself.
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(onClick = onClearClicked) { Text("Clear") }
                Button(onClick = onSaveClicked, enabled = content.isNotEmpty()) {
                    Icon(painterResource(R.drawable.ic_save), contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Save as .md")
                }
            }
        }
    }
}
