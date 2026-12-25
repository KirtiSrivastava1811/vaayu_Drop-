package com.example.vasupod

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.vasupod.network.SessionUi
import com.example.vasupod.network.TransferSession
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay
import com.example.vasupod.network.SignalingState
import com.example.vasupod.ui.theme.Background
import com.example.vasupod.ui.theme.BackgroundGlow
import com.example.vasupod.ui.theme.AccentAmber
import com.example.vasupod.ui.theme.AmberBackground
import com.example.vasupod.ui.theme.CardBackground
import com.example.vasupod.ui.theme.CardBorder
import com.example.vasupod.ui.theme.DarkText
import com.example.vasupod.ui.theme.OnlineGreen
import com.example.vasupod.ui.theme.PrimaryMint
import com.example.vasupod.ui.theme.ReceiveBackground
import com.example.vasupod.ui.theme.SecondaryMint
import com.example.vasupod.ui.theme.TextPrimary
import com.example.vasupod.ui.theme.TextSecondary
import com.example.vasupod.ui.theme.VasuPodTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val transfer = ViewModelProvider(this)[TransferViewModel::class.java]
        setContent { VasuPodTheme { VayuDropApp(transfer) } }
    }
}

internal class TransferViewModel(application: Application) : AndroidViewModel(application) {
    var ui by mutableStateOf(SessionUi())
        private set
    val session = TransferSession(application) { ui = it }

    override fun onCleared() {
        session.close()
    }
}

private enum class Screen { HOME, SEND, RECEIVE, COUNTER }

@Composable
private fun VayuDropApp(transfer: TransferViewModel) {
    var screenName by rememberSaveable { mutableStateOf(Screen.HOME.name) }
    var files by rememberSaveable { mutableStateOf(arrayListOf<Uri>()) }
    val ui = transfer.ui
    val session = transfer.session
    val screen = Screen.valueOf(screenName)
    val saveFile = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { session.destination(it) }
    val goHome = {
        session.enter(null)
        files = arrayListOf()
        screenName = Screen.HOME.name
    }
    LaunchedEffect(session, screen, files) {
        session.enter(when (screen) {
            Screen.HOME -> null
            Screen.SEND -> true
            Screen.RECEIVE, Screen.COUNTER -> false
        }, printCounter = screen == Screen.COUNTER)
        if (screen == Screen.SEND) session.selectFiles(files)
    }
    BackHandler(screen != Screen.HOME, onBack = goHome)

    Scaffold(
        containerColor = Background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (screen) {
            Screen.HOME -> HomeScreen(modifier, ui.signaling,
                { screenName = Screen.SEND.name }, { screenName = Screen.RECEIVE.name },
                { screenName = Screen.COUNTER.name })
            Screen.SEND -> SendScreen(modifier, ui, files.size, { files = ArrayList(files + it) }, session, goHome)
            Screen.RECEIVE -> ReceiveScreen(modifier, ui, session, goHome)
            Screen.COUNTER -> PrintCounterScreen(modifier, ui, session, goHome)
        }
    }

    ui.request?.let { request ->
        AlertDialog(
            onDismissRequest = { session.respond(false) },
            title = { Text("Pair with " + request.peer.name + "?") },
            confirmButton = { TextButton(onClick = { session.respond(true) }) { Text("Pair") } },
            dismissButton = { TextButton(onClick = { session.respond(false) }) { Text("Decline") } }
        )
    }
    ui.comparison?.let { code ->
        AlertDialog(
            onDismissRequest = { session.confirm(false) },
            title = { Text("Compare verification codes") },
            text = { Text("Confirm only if both devices show " + code) },
            confirmButton = { TextButton(onClick = { session.confirm(true) }) { Text("Codes match") } },
            dismissButton = { TextButton(onClick = { session.confirm(false) }) { Text("Cancel") } }
        )
    }
    ui.offer?.let { name ->
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Receive file?") },
            text = {
                Column {
                    Text(name)
                    ui.previewText?.let { Text(it, maxLines = 10) }
                    if (ui.previewText == null && name.endsWith(".txt", ignoreCase = true)) {
                        TextButton(onClick = session::previewText) { Text("Accept and preview text") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { saveFile.launch(name) }) { Text("Choose where to save") } },
            dismissButton = {
                TextButton(onClick = session::declineFile) {
                    Text(if (ui.previewText == null) "Decline" else "Discard")
                }
            }
        )
    }
}

@Composable
private fun Header(state: SignalingState, onBack: (() -> Unit)? = null) {
    val (label, tint) = when (state) {
        SignalingState.CONNECTED -> "Online" to OnlineGreen
        SignalingState.CONNECTING -> "Connecting" to AccentAmber
        SignalingState.DISCONNECTED, SignalingState.FAILED -> "Offline" to TextSecondary
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            TextButton(onClick = onBack) { Text("‹ Back") }
        }
        Text("VasuPod", Modifier.weight(1f), color = TextPrimary,
            style = MaterialTheme.typography.titleMedium)
        Surface(shape = CircleShape, color = tint.copy(alpha = 0.12f)) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(6.dp).background(tint, CircleShape))
                Text(label, color = tint, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun HomeScreen(
    modifier: Modifier,
    state: SignalingState,
    onSend: () -> Unit,
    onReceive: () -> Unit,
    onCounter: () -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val contentWidth = if (maxWidth >= 600.dp) 720.dp else maxWidth
        LazyColumn(
            modifier = Modifier.fillMaxWidth().widthIn(max = contentWidth).align(Alignment.Center),
            contentPadding = PaddingValues(24.dp, 20.dp, 24.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { Header(state) }
            item {
                Column(
                    Modifier.fillMaxWidth()
                        .background(Brush.linearGradient(listOf(BackgroundGlow, CardBackground)), RoundedCornerShape(28.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Share files\\nand notes", color = TextPrimary, style = MaterialTheme.typography.displaySmall)
                    Text("Pair two devices with a QR code, a six-digit code, or Nearby.",
                        color = TextSecondary, style = MaterialTheme.typography.bodyLarge)
                }
            }
            item { TransferActionCard("↑", "Send files", "Choose files from this device", true, onSend) }
            item { TransferActionCard("↓", "Receive files", "Scan or enter a pairing code", false, onReceive) }
            item { TransferActionCard("▤", "Print-shop counter", "Receive customer print jobs", false, onCounter) }
        }
    }
}

@Composable
private fun PrintCounterScreen(modifier: Modifier, ui: SessionUi, session: TransferSession, onBack: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var slug by rememberSaveable { mutableStateOf("") }
    var recovery by remember { mutableStateOf("") }
    var showRecovery by remember { mutableStateOf(false) }
    val context = LocalContext.current
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp, 20.dp, 24.dp, 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { Header(ui.signaling, onBack) }
        item { Text("Print-shop counter", style = MaterialTheme.typography.headlineMedium) }
        val shop = ui.shop
        if (shop == null) {
            item {
                OutlinedTextField(name, { name = it.take(60) }, label = { Text("Shop name") })
            }
            item {
                OutlinedTextField(slug, { slug = it.take(40) }, label = { Text("Page name") })
            }
            item {
                OutlinedTextField(recovery, { recovery = it.take(12) },
                    label = { Text("Recovery code for an existing counter") })
            }
            item {
                Button(onClick = { session.claimShop(name, slug, recovery) },
                    enabled = ui.signaling == SignalingState.CONNECTED) {
                    Text(if (recovery.isBlank()) "Create counter" else "Move counter here")
                }
            }
        } else {
            item { Text(shop.name, style = MaterialTheme.typography.titleMedium) }
            item { PairingQr(shop.link) }
            item {
                TextButton(onClick = {
                    context.getSystemService(android.content.ClipboardManager::class.java)
                        ?.setPrimaryClip(android.content.ClipData.newPlainText("Customer link", shop.link))
                }) { Text("Copy customer link") }
            }
            item {
                TextButton(onClick = { showRecovery = !showRecovery }) {
                    Text(if (showRecovery) "Hide recovery code" else "Show recovery code")
                }
                if (showRecovery) Text(shop.recovery)
            }
        }
        ui.shopToken?.let { token -> item { Text("Customer token $token") } }
        if (ui.paired) item { TextButton(onClick = session::finishPrintJob) { Text("End customer session") } }
        item { TransferControls(ui, session) }
        item { NotesPanel(ui, session) }
    }
}

@Composable
private fun TransferActionCard(
    icon: String, title: String, subtitle: String, primary: Boolean, onClick: () -> Unit
) {
    val foreground = if (primary) DarkText else TextPrimary
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = if (primary) PrimaryMint else CardBackground),
        border = if (primary) null else BorderStroke(1.dp, CardBorder)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                Modifier.size(44.dp).background(foreground.copy(alpha = 0.12f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) { Text(icon, color = foreground, fontSize = 23.sp) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = foreground, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, color = if (primary) foreground else TextSecondary,
                    style = MaterialTheme.typography.bodyMedium)
            }
            Text("›", color = foreground, fontSize = 24.sp)
        }
    }
}


@Composable
private fun SendScreen(
    modifier: Modifier,
    ui: SessionUi,
    fileCount: Int,
    onFiles: (List<Uri>) -> Unit,
    session: TransferSession,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val addFiles by androidx.compose.runtime.rememberUpdatedState(onFiles)
    var inputError by remember { mutableStateOf<String?>(null) }
    val dropTarget = remember(activity) {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val drag = event.toAndroidDragEvent()
                activity?.requestDragAndDropPermissions(drag)
                val files = sharedFileUris(drag.clipData)
                if (files.isEmpty()) return false
                inputError = null
                addFiles(files)
                return true
            }
        }
    }
    var expiresInSeconds by remember { mutableStateOf(0) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        if (it.isNotEmpty()) onFiles(it)
    }

    LaunchedEffect(ui.code, ui.ttl) {
        expiresInSeconds = (ui.ttl / 1_000L).toInt()
        while (expiresInSeconds > 0) {
            delay(1_000)
            expiresInSeconds--
        }
    }

    LazyColumn(modifier.fillMaxSize().background(Background),
        contentPadding = PaddingValues(24.dp, 18.dp, 24.dp, 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Header(ui.signaling, onBack) }
        item {
            Text("Send files", color = TextPrimary, style = MaterialTheme.typography.headlineMedium)
            Text("Pair with a device to share files or notes.", color = TextSecondary, fontSize = 15.sp)
        }
        item {
            Column(
                Modifier.fillMaxWidth().dragAndDropTarget(
                    shouldStartDragAndDrop = { event ->
                        event.toAndroidDragEvent().clipDescription?.hasMimeType("*/*") == true
                    },
                    target = dropTarget
                )
            ) {
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) {
                    Text(if (fileCount == 0) "Choose files or drop here" else "Add files or drop here", color = PrimaryMint)
                }
                TextButton(onClick = {
                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                    val files = sharedFileUris(clipboard?.primaryClip)
                    inputError = if (files.isEmpty()) "No files on the clipboard" else null
                    if (files.isNotEmpty()) onFiles(files)
                }) { Text("Paste files") }
                inputError?.let { Text(it, color = AccentAmber) }
            }
        }
        if (ui.paired || ui.additionalDevices.isNotEmpty()) {
            item {
                val receivers = ui.additionalDevices + listOfNotNull(ui.device)
                TransferCard("Receivers for new files and notes", receivers.joinToString { it.name })
                if (ui.paired && ui.additionalDevices.size < 3) {
                    TextButton(onClick = session::addReceiver) { Text("Add another receiver") }
                }
            }
        }
        if (!ui.paired) {
            item { PairingPanel(ui.code, ui.qr, expiresInSeconds, session::regenerate) }
            item { NearbyDevices(ui, session) }
        }
        item { TransferControls(ui, session) }
        item { NotesPanel(ui, session) }
    }
}

private fun sharedFileUris(clip: android.content.ClipData?): List<Uri> {
    if (clip == null) return emptyList()
    return (0 until clip.itemCount).mapNotNull { index ->
        clip.getItemAt(index).uri?.takeIf { it.scheme == "content" }
    }.distinct()
}

@Composable
private fun PairingPanel(code: String, qr: String, expiresInSeconds: Int, onRegenerate: () -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        border = BorderStroke(1.dp, CardBorder)) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Scan to connect", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            if (code.isNotEmpty() && expiresInSeconds > 0) PairingQr(qr)
            Spacer(Modifier.height(14.dp))
            Text("Pairing code", color = TextSecondary, fontSize = 14.sp)
            Text(code.ifEmpty { "------" }.chunked(1).joinToString(" "), color = PrimaryMint, fontSize = 34.sp,
                fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
            Text(
                if (expiresInSeconds > 0) "Code expires in ${expiresInSeconds / 60}:${(expiresInSeconds % 60).toString().padStart(2, '0')}"
                else "Code expired — generate a new one",
                color = if (expiresInSeconds > 0) TextSecondary else AccentAmber,
                fontSize = 13.sp, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onRegenerate) { Text("Generate new code", color = PrimaryMint) }
        }
    }
}

@Composable
private fun PairingQr(value: String) {
    val matrix = remember(value) { QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 256, 256) }
    Box(Modifier.size(206.dp).background(Color.White, RoundedCornerShape(10.dp)).padding(12.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val cellWidth = size.width / matrix.width
            val cellHeight = size.height / matrix.height
            for (y in 0 until matrix.height) {
                for (x in 0 until matrix.width) {
                    if (matrix.get(x, y)) {
                        drawRect(
                            color = Color.Black,
                            topLeft = Offset(x * cellWidth, y * cellHeight),
                            size = Size(cellWidth + .5f, cellHeight + .5f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiveScreen(modifier: Modifier, ui: SessionUi, session: TransferSession, onBack: () -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }

    LazyColumn(modifier.fillMaxSize().background(Background),
        contentPadding = PaddingValues(24.dp, 18.dp, 24.dp, 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Header(ui.signaling, onBack) }
        item {
            Text("Receive files", color = TextPrimary, style = MaterialTheme.typography.headlineMedium)
            Text("Enter the sender's code or scan their QR code.", color = TextSecondary, fontSize = 15.sp)
        }
        item {
            OutlinedTextField(value = code,
                onValueChange = { code = it.filter { digit -> digit in '0'..'9' }.take(6) },
                modifier = Modifier.fillMaxWidth(), label = { Text("Six-digit code") },
                textStyle = TextStyle(color = TextPrimary, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold),
                singleLine = true)
        }
        item {
            Button(onClick = { session.join(code) },
                enabled = code.length == 6 && ui.signaling == SignalingState.CONNECTED,
                modifier = Modifier.fillMaxWidth()) {
                Text("Connect", color = DarkText, fontWeight = FontWeight.Bold)
            }
        }
        item { QrScannerCard(onCodeScanned = session::scan) }
        item { NearbyDevices(ui, session) }
        item { TransferControls(ui, session) }
        item { NotesPanel(ui, session) }
    }
}

@Composable
private fun TransferControls(ui: SessionUi, session: TransferSession) {
    val context = LocalContext.current
    var openError by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TransferCard("Transfer status", ui.status)
        openError?.let { Text(it, color = AccentAmber) }
        ui.route?.let { Text(it, color = TextSecondary) }
        ui.progress?.let { FileProgressDetails(it, ui.paired, session::cancelCurrentFile) }
        ui.additionalDevices.forEach { peer ->
            val receiver = ui.receiverTransfers[peer.id] ?: return@forEach
            TransferCard(peer.name, receiver.status)
            receiver.progress?.let {
                FileProgressDetails(it, showRate = true) { session.cancelReceiverFile(peer.id) }
            }
        }
        if (ui.saved.isNotEmpty()) {
            Text("Saved files", color = TextPrimary, fontWeight = FontWeight.Bold)
            ui.saved.asReversed().forEach { file ->
                OutlinedButton(onClick = {
                    openError = null
                    try {
                        val type = context.contentResolver.getType(file.uri) ?: "application/octet-stream"
                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
                            .setDataAndType(file.uri, type)
                            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(intent)
                    } catch (_: android.content.ActivityNotFoundException) {
                        openError = "No installed app can open this file"
                    } catch (_: SecurityException) {
                        openError = "VasuPod no longer has access to this file"
                    }
                }) { Text("Open " + file.name) }
            }
        }
        ui.device?.let { device ->
            if (ui.remembered.none { it.id == device.id }) {
                OutlinedButton(onClick = session::rememberDevice) { Text("Remember " + device.name) }
            }
        }
        if (!ui.paired && ui.remembered.isNotEmpty()) {
            Text("Remembered devices", color = TextPrimary, fontWeight = FontWeight.Bold)
            ui.remembered.forEach { device ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { session.connectRemembered(device.id) },
                        enabled = ui.signaling == SignalingState.CONNECTED,
                        modifier = Modifier.weight(1f)
                    ) { Text(device.name) }
                    TextButton(onClick = { session.forgetDevice(device.id) }) { Text("Forget") }
                }
            }
        }
    }
}

@Composable
private fun FileProgressDetails(
    progress: com.example.vasupod.network.FileProgress,
    showRate: Boolean,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    Text(progress.name, color = TextPrimary, fontWeight = FontWeight.Bold)
    val transferred = android.text.format.Formatter.formatShortFileSize(context, progress.bytes)
    val total = android.text.format.Formatter.formatShortFileSize(context, progress.total)
    Text("$transferred of $total", color = TextSecondary)
    if (showRate && progress.bytesPerSecond > 0 && progress.bytes < progress.total) {
        val rate = android.text.format.Formatter.formatShortFileSize(context, progress.bytesPerSecond)
        val remaining = (progress.total - progress.bytes + progress.bytesPerSecond - 1) / progress.bytesPerSecond
        Text("$rate/s · about ${remaining}s left", color = TextSecondary)
    }
    if (progress.canCancel) {
        OutlinedButton(onClick = onCancel) { Text("Cancel current file") }
    }
}

@Composable
private fun NotesPanel(ui: SessionUi, session: TransferSession) {
    var draft by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val canSend = ui.paired || ui.additionalDevices.isNotEmpty()
    if (!canSend && ui.notes.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Notes", color = TextPrimary, fontWeight = FontWeight.Bold)
        ui.notes.forEach { note ->
            Surface(
                modifier = Modifier.fillMaxWidth(0.88f)
                    .align(if (note.sent) Alignment.End else Alignment.Start),
                color = if (note.sent) BackgroundGlow else CardBackground,
                shape = MaterialTheme.shapes.medium
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(if (note.sent) "You" else "Other device",
                        color = SecondaryMint, style = MaterialTheme.typography.labelMedium)
                    Text(note.text, color = TextPrimary, style = MaterialTheme.typography.bodyLarge)
                    if (!note.sent) {
                        TextButton(onClick = {
                            context.getSystemService(android.content.ClipboardManager::class.java)
                                ?.setPrimaryClip(android.content.ClipData.newPlainText("VasuPod note", note.text))
                        }) { Text("Copy note") }
                    }
                }
            }
        }
        if (canSend) {
            OutlinedTextField(
                value = draft,
                onValueChange = { if (it.length <= 4000) draft = it },
                label = { Text("Write a note") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                onClick = {
                    session.sendNote(draft)
                    draft = ""
                },
                enabled = draft.isNotBlank()
            ) { Text("Send note", color = PrimaryMint) }
        }
    }
}

@Composable
private fun NearbyDevices(ui: SessionUi, session: TransferSession) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NearbySwitch(ui.nearby, session::nearby)
        if (ui.nearby) {
            if (ui.peers.isEmpty()) Text("No nearby devices found", color = TextSecondary)
            ui.peers.forEach { peer ->
                OutlinedButton(onClick = { session.callNearby(peer) }, modifier = Modifier.fillMaxWidth()) {
                    Text(peer.name, color = PrimaryMint)
                }
            }
        }
    }
}

@Composable
private fun QrScannerCard(onCodeScanned: (String) -> Unit) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    var scannerVisible by rememberSaveable { mutableStateOf(false) }
    var showPermissionRationale by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            scannerVisible = true
        } else if (activity != null && !activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            })
        }
    }

    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = ReceiveBackground),
        border = BorderStroke(1.dp, CardBorder)) {
        Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Scan a QR code", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("Scan the sender's pairing code with your camera.", color = TextSecondary, fontSize = 14.sp,
                textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            val hasCameraPermission = ContextCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (scannerVisible && hasCameraPermission) {
                CameraQrScanner(
                    lifecycleOwner = lifecycleOwner,
                    onCodeScanned = {
                        onCodeScanned(it)
                        scannerVisible = false
                    }
                )
            } else {
                OutlinedButton(onClick = {
                    if (hasCameraPermission) {
                        scannerVisible = true
                    } else if (activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == true) {
                        showPermissionRationale = true
                    } else {
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                }) {
                    Text(if (hasCameraPermission) "Open camera" else "Allow camera", color = PrimaryMint)
                }
            }
        }
    }
    if (showPermissionRationale) {
        AlertDialog(
            onDismissRequest = { showPermissionRationale = false },
            title = { Text("Camera permission required") },
            text = { Text("VasuPod uses the camera only to scan a pairing QR code.") },
            confirmButton = {
                TextButton(onClick = {
                    showPermissionRationale = false
                    permissionLauncher.launch(Manifest.permission.CAMERA)
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionRationale = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CameraQrScanner(lifecycleOwner: androidx.lifecycle.LifecycleOwner, onCodeScanned: (String) -> Unit) {
    val context = LocalContext.current
    val executor = remember { java.util.concurrent.Executors.newSingleThreadExecutor() }
    val barcodeScanner = remember { BarcodeScanning.getClient() }
    val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }
    var previewView: PreviewView? = null
    var cameraProvider: ProcessCameraProvider? = null

    AndroidView(
        modifier = Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(14.dp)),
        factory = {
            PreviewView(it).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                previewView = this
            }
        }
    )

    DisposableEffect(lifecycleOwner) {
        val listener = Runnable {
            val view = previewView ?: return@Runnable
            cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = view.surfaceProvider
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor) { imageProxy ->
                val mediaImage = imageProxy.image
                if (mediaImage == null) {
                    imageProxy.close()
                    return@setAnalyzer
                }
                val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                barcodeScanner.process(image)
                    .addOnSuccessListener { barcodes ->
                        barcodes.firstNotNullOfOrNull { barcode ->
                            barcode.rawValue?.takeIf { it.length <= 512 }
                        }?.let(onCodeScanned)
                    }
                    .addOnCompleteListener { imageProxy.close() }
            }
            cameraProvider?.unbindAll()
            cameraProvider?.bindToLifecycle(
                lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis
            )
        }
        cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))
        onDispose {
            cameraProvider?.unbindAll()
            barcodeScanner.close()
            executor.shutdown()
        }
    }
}

@Composable
private fun NearbySwitch(enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Visible to nearby devices", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("Allow local pairing discovery", color = TextSecondary, fontSize = 14.sp)
        }
        Switch(checked = enabled, onCheckedChange = onChange)
    }
}

@Composable
private fun TransferCard(title: String, detail: String) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        border = BorderStroke(1.dp, CardBorder)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, color = TextPrimary, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(5.dp))
            Text(detail, color = TextSecondary)
        }
    }
}


