package com.lormusic.app.ui.components

import com.lormusic.app.model.betaText
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import com.lormusic.app.data.PreferencesRepository
import com.lormusic.app.swiftui.Items
import com.lormusic.app.swiftui.SwiftAlert
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
fun BackupDialogs(onExport: () -> String, onImport: (String) -> Boolean, onDismiss: () -> Unit) {
    val strings = com.lormusic.app.model.LocalStrings.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val repository = remember { PreferencesRepository(context) }
    var textMode by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var pendingExport by rememberSaveable { mutableStateOf("") }
    var validated by rememberSaveable { mutableStateOf<String?>(null) }
    var summary by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun validate(value: String) {
        scope.launch {
            busy = true
            runCatching {
                require(value.length <= 4 * 1024 * 1024) { strings.betaText("tooLarge") }
                withContext(Dispatchers.IO) { repository.validateBackup(value) }
            }.onSuccess { summary = it.replace("Формат:", strings.betaText("format") + ":"); validated = value; message = null }
                .onFailure { message = strings.betaText("invalidJson") }
            busy = false
        }
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val payload = pendingExport
            runCatching {
                withContext(Dispatchers.IO) {
                    require(payload.isNotBlank()) { strings.betaText("retryExport") }
                    val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error(strings.betaText("openFailed"))
                    stream.bufferedWriter(Charsets.UTF_8).use { it.write(payload) }
                }
            }.onSuccess { message = strings.betaText("saved") }
                .onFailure { message = strings.betaText("saveError") }
            pendingExport = ""
            busy = false
        } else pendingExport = ""
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val loaded = runCatching {
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(uri) ?: error(strings.betaText("fileUnavailable"))
                    stream.use {
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = it.read(buffer)
                            if (count < 0) break
                            require(output.size() + count <= 4 * 1024 * 1024) { strings.betaText("tooLarge") }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray().toString(Charsets.UTF_8)
                    }
                }
            }
            busy = false
            loaded.onSuccess { validate(it) }.onFailure { message = strings.betaText("readError") }
        }
    }
    SwiftAlert(
        title = if (textMode) strings.betaText("restoreText") else strings.betaText("backup"),
        confirmLabel = if (textMode) strings.betaText("validate") else strings.betaText("close"),
        cancelLabel = if (textMode) strings.betaText("back") else null,
        confirmEnabled = !textMode || text.isNotBlank(),
        busy = busy,
        onConfirm = { if (textMode) validate(text) else onDismiss() },
        onDismiss = { if (textMode) textMode = false else onDismiss() },
        items = buildList {
            if (textMode) {
                add(Items.field("JSON", text) { text = it })
                add(Items.button(strings.betaText("paste")) { clipboard.getText()?.text?.let { text = it } })
            } else {
                add(Items.button(strings.betaText("createBackup"), strong = true) {
                    scope.launch {
                        busy = true
                        runCatching { withContext(Dispatchers.IO) { onExport() } }
                            .onSuccess {
                                pendingExport = it
                                create.launch("AkeHook_Backup_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm")) + ".json")
                            }.onFailure { message = strings.betaText("exportError") }
                        busy = false
                    }
                })
                add(Items.button(strings.betaText("restoreFile")) { open.launch(arrayOf("application/json", "text/json", "text/plain", "application/octet-stream")) })
                add(Items.button(strings.betaText("restoreText")) { textMode = true; message = null })
            }
            if (busy) add(Items.busy())
            message?.let { add(Items.note(it)) }
        },
    )
    validated?.let { payload ->
        SwiftAlert(
            title = strings.betaText("restoreQuestion"),
            message = summary + "\n\n" + strings.betaText("restoreWarning"),
            confirmLabel = strings.betaText("restore"),
            cancelLabel = strings.betaText("cancel"),
            onConfirm = {
                // The ViewModel refreshes Compose state, so apply on the main thread.
                val ok = onImport(payload)
                validated = null
                message = if (ok) strings.betaText("restored") else strings.betaText("restoreFailed")
            },
            onDismiss = { validated = null },
        )
    }
}
