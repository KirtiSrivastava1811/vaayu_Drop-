package com.example.vasupod

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.vasupod.network.SignalingState

private data class Perk(val path: String, val title: String, val detail: String)

private val perks = listOf(
    Perk("M7 11V7a5 5 0 0 1 10 0v4M5 11h14v10H5z", "End-to-end encrypted", "Files never touch our server"),
    Perk("M3 12h4l3-8 4 16 3-8h4", "No size limit", "Movies, backups, hundreds of photos"),
    Perk("M20 12a8 8 0 1 1-3-6.2M20 4v5h-5", "Resumes by itself", "A dropped connection is not a restart"),
    Perk("M5 4h14v16H5zM9 8h6M9 12h6M9 16h3", "Preview first", "Watch the video before you accept it")
)

@Composable
internal fun HomeScreen(
    modifier: Modifier,
    state: SignalingState,
    deviceName: String,
    onRename: (String) -> Unit,
    onSend: () -> Unit,
    onReceive: () -> Unit,
    onCounter: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val online = state == SignalingState.CONNECTED
    var editName by rememberSaveable { mutableStateOf<String?>(null) }
    editName?.let { name ->
        AlertDialog(
            onDismissRequest = { editName = null },
            title = { Text("Rename this device") },
            text = {
                OutlinedTextField(name, { editName = it.take(40) }, singleLine = true,
                    label = { Text("Device name") })
            },
            confirmButton = {
                TextButton(onClick = { onRename(name); editName = null }) { Text("Save") }
            }
        )
    }
    BoxWithConstraints(
        modifier.fillMaxSize().background(colors.background).drawBehind {
            drawRect(Brush.radialGradient(
                listOf(colors.primaryContainer, Color.Transparent),
                center = Offset(size.width * .85f, -size.height * .10f),
                radius = 720.dp.toPx()
            ))
        }.safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        val compact = maxWidth <= 680.dp
        val inset = if (compact) 14.dp else 20.dp
        val titleSize = (maxWidth.value * .064f).coerceIn(36.8f, 64f)
        val perkColumns = if (maxWidth <= 880.dp) 2 else 4
        Column(Modifier.widthIn(max = 1040.dp).fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = inset, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(painterResource(R.drawable.vasupod_logo), null, Modifier.size(36.dp))
                Text("Vaayu Drop", fontSize = if (compact) 17.sp else 21.sp, fontWeight = FontWeight.ExtraBold)
                val label = if (online) "Online" else "Offline, connecting…"
                val tint = if (online) colors.statusSuccess else colors.statusWaiting
                Row(
                    Modifier.semantics { contentDescription = label }
                        .background(tint.copy(alpha = .12f), CircleShape).padding(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(8.dp).background(tint, CircleShape))
                    if (!compact) Text(label, Modifier.padding(horizontal = 5.dp), color = tint, fontSize = 13.sp)
                }
                Spacer(Modifier.weight(1f))
                if (deviceName.isNotEmpty()) {
                    Box(
                        Modifier.widthIn(max = if (compact) 155.dp else 300.dp)
                            .heightIn(min = 48.dp).webCard(99)
                            .clickable(role = Role.Button, onClickLabel = "Rename this device") { editName = deviceName }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(deviceName, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = .6f))
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = inset),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Column(
                    Modifier.padding(top = if (compact) 36.dp else 62.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("FAST, PRIVATE FILE SHARING", color = colors.primary, fontSize = 13.sp,
                        letterSpacing = 1.28.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        buildAnnotatedString {
                            append("Send any file, ")
                            withStyle(SpanStyle(brush = Brush.horizontalGradient(listOf(colors.primary, colors.secondary)))) {
                                append("any size")
                            }
                            append(", to any device.")
                        },
                        Modifier.widthIn(max = (titleSize * 9.5f).dp),
                        fontSize = titleSize.sp, lineHeight = (titleSize * 1.02f).sp,
                        letterSpacing = (-titleSize * .04f).sp, fontWeight = FontWeight(850)
                    )
                    Text(
                        "Straight from one device to another, encrypted end to end. No install, no sign-up, no ads. If the connection drops, it picks up where it stopped.",
                        Modifier.widthIn(max = 475.dp), color = colors.onSurfaceVariant, fontSize = 18.sp, lineHeight = 27.sp
                    )
                }
                if (compact) {
                    Choice(true, Modifier.fillMaxWidth(), onSend)
                    Choice(false, Modifier.fillMaxWidth(), onReceive)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Choice(true, Modifier.weight(1f), onSend)
                        Choice(false, Modifier.weight(1f), onReceive)
                    }
                }
                val steps = listOf("Open Vaayu Drop on both devices",
                    "Scan the QR code or type the 6-digit code", "Pick files. They go straight across")
                if (compact) {
                    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        steps.forEachIndexed { index, label -> Step(index, label, Modifier.fillMaxWidth()) }
                    }
                } else {
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        steps.forEachIndexed { index, label -> Step(index, label, Modifier.weight(1f)) }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    perks.chunked(perkColumns).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { perk ->
                                Column(Modifier.weight(1f).webCard(14).padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    WebIcon(perk.path, colors.primary, Modifier.padding(bottom = 8.dp).size(26.dp))
                                    Text(perk.title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                    Text(perk.detail, color = colors.onSurfaceVariant, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().webCard(20).clickable(role = Role.Button, onClick = onCounter)
                        .padding(horizontal = 22.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(46.dp).background(colors.primaryContainer, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center) {
                        WebIcon("M6 9V3h12v6M6 18H4v-7h16v7h-2M8 14h8v7H8z", colors.primary, Modifier.size(26.dp))
                    }
                    Text(buildAnnotatedString {
                        withStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold)) {
                            append("Run a print or xerox shop?")
                        }
                        append(" Set up a counter: customers scan your QR code and files come straight to your computer.")
                    }, fontSize = 16.sp, lineHeight = 25.sp)
                }
                Column(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    HorizontalDivider(color = colors.outlineVariant)
                    Text("Developed by Vinay Bihari", Modifier.padding(top = 18.dp),
                        color = colors.onSurfaceVariant, fontSize = 14.sp)
                }
            }
        }
    }
}

private val androidx.compose.material3.ColorScheme.statusSuccess: Color
    get() = if (background == Color(0xFF071917)) Color(0xFF7EE0B4) else Color(0xFF11734F)

private val androidx.compose.material3.ColorScheme.statusWaiting: Color
    get() = if (background == Color(0xFF071917)) Color(0xFFFFCF86) else Color(0xFF7D4A00)

@Composable
private fun Modifier.webCard(radius: Int): Modifier {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(radius.dp)
    return clip(shape).background(colors.surface).border(1.dp, colors.outlineVariant, shape)
}

@Composable
private fun Step(index: Int, label: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.webCard(14).padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
            Text((index + 1).toString(), color = colors.onPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Choice(send: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val foreground = if (send) colors.onPrimary else colors.onSurface
    val background = if (send) modifier.clip(shape)
        .background(Brush.linearGradient(listOf(colors.primary, colors.secondary))) else modifier.webCard(20)
    Box(background.clickable(role = Role.Button, onClick = onClick).padding(22.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                Modifier.padding(bottom = 10.dp).size(54.dp).background(
                    if (send) Color.White.copy(alpha = .18f) else colors.primaryContainer,
                    RoundedCornerShape(16.dp)
                ), contentAlignment = Alignment.Center
            ) {
                WebIcon(
                    if (send) "M12 16V4M6 10l6-6 6 6M4 20h16" else "M12 4v12M6 10l6 6 6-6M4 20h16",
                    if (send) foreground else colors.primary, Modifier.size(34.dp), 2f
                )
            }
            Text(if (send) "Send files" else "Receive files", color = foreground, fontSize = 22.sp,
                fontWeight = FontWeight(750), lineHeight = 34.sp)
            Text(if (send) "This device has the files" else "Files will come to this device",
                color = foreground.copy(alpha = .85f), fontSize = 15.sp, lineHeight = 24.sp)
        }
        Text("→", Modifier.align(Alignment.TopEnd), color = foreground.copy(alpha = .7f), fontSize = 24.sp)
    }
}

@Composable
private fun WebIcon(data: String, color: Color, modifier: Modifier, strokeWidth: Float = 1.8f) {
    val path = remember(data) { PathParser().parsePathString(data).toPath() }
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(path, color, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
