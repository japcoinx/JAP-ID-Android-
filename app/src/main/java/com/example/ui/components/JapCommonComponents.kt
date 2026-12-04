package com.example.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageDecoder
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.crypto.QrCodeUtils
import com.example.domain.ResolvedIdentityTheme
import com.example.ui.theme.JapBorder
import com.example.ui.theme.JapBorderStrong
import com.example.ui.theme.JapEmerald
import com.example.ui.theme.JapObsidian
import com.example.ui.theme.JapRed
import com.example.ui.theme.JapSurface
import com.example.ui.theme.JapSurfaceElevated
import com.example.ui.theme.JapSurfaceMuted
import com.example.ui.theme.JapTextPrimary
import com.example.ui.theme.JapTextSecondary
import com.example.ui.theme.LocalIdentityAccentColor
import com.example.ui.theme.MonoSmallStyle
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

fun sharePlainText(context: Context, title: String, content: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, content)
    }
    context.startActivity(Intent.createChooser(intent, title))
}

@Composable
fun JapIdLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    accentColor: Color = LocalIdentityAccentColor.current
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f

        val hex = Path().apply {
            moveTo(cx, h * 0.06f)
            lineTo(w * 0.90f, h * 0.27f)
            lineTo(w * 0.90f, h * 0.73f)
            lineTo(cx, h * 0.94f)
            lineTo(w * 0.10f, h * 0.73f)
            lineTo(w * 0.10f, h * 0.27f)
            close()
        }
        drawPath(
            path = hex,
            brush = Brush.linearGradient(
                listOf(accentColor.copy(alpha = 0.24f), JapSurfaceElevated)
            )
        )
        drawPath(
            path = hex,
            color = accentColor,
            style = Stroke(width = w * 0.065f, join = StrokeJoin.Round)
        )
        // Concentric biometric arc + keyhole
        drawCircle(
            color = accentColor.copy(alpha = 0.85f),
            radius = w * 0.17f,
            center = Offset(cx, cy - h * 0.04f),
            style = Stroke(width = w * 0.055f, cap = StrokeCap.Round)
        )
        drawLine(
            color = accentColor,
            start = Offset(cx, cy + h * 0.08f),
            end = Offset(cx, cy + h * 0.25f),
            strokeWidth = w * 0.075f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun JapCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    accentBorderColor: Color = LocalIdentityAccentColor.current,
    content: @Composable ColumnScope.() -> Unit
) {
    val borderCol = if (highlighted) accentBorderColor.copy(alpha = 0.55f) else JapBorder
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (highlighted) JapSurfaceElevated else JapSurface
        ),
        border = BorderStroke(1.dp, borderCol)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
fun JapBadge(
    text: String,
    color: Color = LocalIdentityAccentColor.current,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun JapSectionHeader(
    eyebrow: String,
    title: String,
    subtitle: String? = null
) {
    val accent = LocalIdentityAccentColor.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = eyebrow.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = accent
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = JapTextPrimary
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = JapTextSecondary
            )
        }
    }
}

@Composable
fun CopyableMonoChip(
    value: String,
    displayValue: String = value,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600L)
            copied = false
        }
    }

    val chipTint by animateColorAsState(
        targetValue = if (copied) JapEmerald else JapBorderStrong,
        label = "copyTint"
    )

    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clip(RoundedCornerShape(10.dp))
            .clickable {
                clipboard.setText(AnnotatedString(value))
                copied = true
            },
        color = JapSurfaceMuted,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, chipTint)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = displayValue,
                style = MonoSmallStyle,
                color = JapTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                contentDescription = if (copied) "Copied" else "Copy to clipboard",
                tint = if (copied) JapEmerald else JapTextSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun QrDisplayDialog(
    title: String,
    subtitle: String,
    payload: String,
    theme: ResolvedIdentityTheme,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    val qrBitmap = remember(payload, theme.accentHex) {
        QrCodeUtils.generateQrBitmap(payload, sizePx = 640, lightComposeColor = theme.qrLightColor)
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = JapSurface),
            border = BorderStroke(1.dp, theme.accentColor.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.QrCode2,
                            contentDescription = null,
                            tint = theme.accentColor
                        )
                        Text(title, style = MaterialTheme.typography.titleMedium)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close QR dialog")
                    }
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = JapTextSecondary
                )

                Box(
                    modifier = Modifier
                        .size(230.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(theme.qrFrameBgColor)
                        .border(1.dp, theme.accentColor.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = title,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp))
                        )
                    }
                }

                CopyableMonoChip(
                    value = payload,
                    displayValue = if (payload.length > 52) "${payload.take(48)}..." else payload,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(payload))
                            copied = true
                        },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (copied) "Copied" else "Copy")
                    }
                    Button(
                        onClick = { sharePlainText(context, title, payload) },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = theme.accentColor,
                            contentColor = JapObsidian
                        )
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun QrScannerDialog(
    title: String = "Scan JAP ID / Credential QR",
    onPayloadScanned: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val accent = LocalIdentityAccentColor.current

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraEnabled by remember { mutableStateOf(hasCameraPerm) }
    var rawPaste by remember { mutableStateOf("") }
    var decodeError by remember { mutableStateOf<String?>(null) }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPerm = granted
        cameraEnabled = granted
        if (!granted) {
            decodeError = "Camera permission denied. Use Pick QR Image or paste the raw payload below."
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                @Suppress("DEPRECATION")
                val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val src = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
                        decoder.isMutableRequired = true
                    }
                } else {
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
                val softwareBmp = bmp.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                QrCodeUtils.decodeQrFromBitmap(softwareBmp)
            }.onSuccess { decoded ->
                if (!decoded.isNullOrBlank()) {
                    onPayloadScanned(decoded)
                    onDismiss()
                } else {
                    decodeError = "No QR code detected inside the selected image."
                }
            }.onFailure {
                decodeError = "Unable to decode selected image: ${it.message}"
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = JapSurface),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close scanner")
                    }
                }

                if (cameraEnabled && hasCameraPerm) {
                    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
                    DisposableEffect(Unit) {
                        onDispose { cameraExecutor.shutdown() }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    ) {
                        var alreadyScanned by remember { mutableStateOf(false) }
                        AndroidView(
                            factory = { ctx ->
                                val previewView = PreviewView(ctx)
                                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                                cameraProviderFuture.addListener({
                                    val provider = cameraProviderFuture.get()
                                    val preview = Preview.Builder().build().apply {
                                        surfaceProvider = previewView.surfaceProvider
                                    }
                                    val analysis = ImageAnalysis.Builder()
                                        .setTargetResolution(Size(960, 720))
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()
                                        .apply {
                                            setAnalyzer(cameraExecutor) { imageProxy ->
                                                if (!alreadyScanned) {
                                                    val buffer = imageProxy.planes[0].buffer
                                                    val bytes = ByteArray(buffer.remaining())
                                                    buffer.get(bytes)
                                                    val text = QrCodeUtils.decodeQrFromYuv(
                                                        bytes,
                                                        imageProxy.width,
                                                        imageProxy.height
                                                    )
                                                    if (!text.isNullOrBlank()) {
                                                        alreadyScanned = true
                                                        previewView.post {
                                                            onPayloadScanned(text)
                                                            onDismiss()
                                                        }
                                                    }
                                                }
                                                imageProxy.close()
                                            }
                                        }
                                    runCatching {
                                        provider.unbindAll()
                                        provider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            analysis
                                        )
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = { cameraPermLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("enable_camera_scanner_button")
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Enable Live Camera QR Scanner")
                    }
                }

                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("pick_qr_image_button")
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Decode QR Image from Gallery")
                }

                OutlinedTextField(
                    value = rawPaste,
                    onValueChange = { rawPaste = it },
                    label = { Text("Or paste VC JSON / QR URI payload") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 96.dp)
                        .testTag("qr_paste_input")
                )

                if (!decodeError.isNullOrBlank()) {
                    Text(
                        text = decodeError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = JapRed
                    )
                }

                Button(
                    onClick = {
                        if (rawPaste.isBlank()) {
                            decodeError = "Paste a QR payload or scan an image first."
                        } else {
                            onPayloadScanned(rawPaste.trim())
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("submit_qr_payload_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = JapObsidian
                    )
                ) {
                    Text("Import Payload", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
