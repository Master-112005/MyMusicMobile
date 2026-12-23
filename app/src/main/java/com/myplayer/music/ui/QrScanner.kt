package com.myplayer.music.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Full-screen in-app QR scanner for the pairing QR shown in the HomeTunes
 * desktop window (`hometunes://pair?host=...&port=...&code=...`).
 *
 * [onScanned] receives the decoded text and returns `null` when the code was
 * accepted (the overlay then closes), or an error message to keep scanning.
 */
@Composable
fun QrScannerOverlay(
    onScanned: (String) -> String?,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember { mutableStateOf(hasCameraPermission(context)) }
    var permissionDenied by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf("") }
    var cameraError by remember { mutableStateOf("") }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
        permissionDenied = !granted
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Pick up a grant made from system Settings when the user comes back.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = hasCameraPermission(context)
                hasPermission = granted
                if (granted) permissionDenied = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(onBack = onClose)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        if (hasPermission) {
            CameraPreview(
                modifier = Modifier.fillMaxSize(),
                onQr = { text ->
                    val error = onScanned(text)
                    if (error == null) {
                        onClose()
                    } else {
                        scanError = error
                    }
                },
                onCameraError = { message -> cameraError = message },
            )

            // Viewfinder corner brackets.
            Canvas(modifier = Modifier.fillMaxSize()) {
                val side = minOf(size.width * 0.72f, size.height * 0.46f)
                val left = (size.width - side) / 2f
                val top = (size.height - side) / 2f
                val length = side * 0.16f
                val stroke = 3.dp.toPx()
                val color = Color.White
                fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                    drawLine(color, Offset(x, y), Offset(x + length * dx, y), strokeWidth = stroke, cap = StrokeCap.Round)
                    drawLine(color, Offset(x, y), Offset(x, y + length * dy), strokeWidth = stroke, cap = StrokeCap.Round)
                }
                corner(left, top, 1f, 1f)
                corner(left + side, top, -1f, 1f)
                corner(left, top + side, 1f, -1f)
                corner(left + side, top + side, -1f, -1f)
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, bottom = 34.dp)
                    .widthIn(max = 420.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val message = when {
                    cameraError.isNotBlank() -> cameraError
                    scanError.isNotBlank() -> scanError
                    else -> ""
                }
                if (message.isNotBlank()) {
                    Text(
                        text = message,
                        color = Color(0xFFFFB4B4),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xCC3A1212))
                            .border(1.dp, Color(0x55FF6B6B), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Text(
                    text = "Point the camera at the QR code in the HomeTunes window",
                    color = Color.White,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x99000000))
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        } else if (permissionDenied) {
            CameraPermissionCard(
                modifier = Modifier.align(Alignment.Center),
                onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                onOpenSettings = {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}"),
                    )
                    context.startActivity(intent)
                },
                onCancel = onClose,
            )
        }

        // Top bar with the scanner title and close control.
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MusicIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Close scanner",
                onClick = onClose,
                tint = Color.White,
                background = Color(0x66000000),
                size = 44.dp,
                iconSize = 22.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Kicker("HOMETUNES", color = Color(0xCCFFFFFF))
                Text("Scan pairing QR", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Icon(
                imageVector = Icons.Rounded.QrCodeScanner,
                contentDescription = null,
                tint = Color(0xCCFFFFFF),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun CameraPermissionCard(
    modifier: Modifier = Modifier,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        modifier = modifier
            .padding(horizontal = 24.dp)
            .widthIn(max = 360.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF222222))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(22.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(Color(0x1FFFFFFF)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.CameraAlt,
                contentDescription = null,
                tint = MusicColors.Ink,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text("Camera access needed", color = MusicColors.Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Allow the camera so MyMusic can scan the pairing QR code shown in the HomeTunes window on your PC.",
            color = MusicColors.Muted,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PillButton(text = "Allow camera", onClick = onRequest, modifier = Modifier.fillMaxWidth())
            PillButton(text = "Open app settings", onClick = onOpenSettings, modifier = Modifier.fillMaxWidth(), primary = false)
            PillButton(text = "Cancel", onClick = onCancel, modifier = Modifier.fillMaxWidth(), primary = false)
        }
    }
}

@Composable
private fun CameraPreview(
    modifier: Modifier,
    onQr: (String) -> Unit,
    onCameraError: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val currentOnQr by rememberUpdatedState(onQr)
    val currentOnError by rememberUpdatedState(onCameraError)
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val lastAttempt = remember { AtomicLong(0L) }
    val pausedUntil = remember { AtomicLong(0L) }

    DisposableEffect(lifecycleOwner) {
        var disposed = false
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            if (disposed) return@Runnable
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().apply {
                    setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()
                val reader = MultiFormatReader().apply {
                    setHints(
                        mapOf(
                            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                            DecodeHintType.TRY_HARDER to true,
                        ),
                    )
                }
                analysis.setAnalyzer(executor) { image ->
                    try {
                        val now = SystemClock.elapsedRealtime()
                        if (now >= pausedUntil.get() && now - lastAttempt.get() >= 120L) {
                            lastAttempt.set(now)
                            val text = decodeQr(image, reader)
                            if (text != null) {
                                // Give the UI time to react before another frame reports.
                                pausedUntil.set(now + 1200L)
                                mainHandler.post { currentOnQr(text) }
                            }
                        }
                    } catch (_: Exception) {
                        // A bad frame is harmless; keep scanning.
                    } finally {
                        image.close()
                    }
                }
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis,
                )
            } catch (error: Exception) {
                mainHandler.post {
                    currentOnError(error.message?.let { "Camera unavailable: $it" } ?: "Camera unavailable")
                }
            }
        }
        providerFuture.addListener(listener, ContextCompat.getMainExecutor(context))
        onDispose {
            disposed = true
            try {
                if (providerFuture.isDone) providerFuture.get().unbindAll()
            } catch (_: Exception) {
                // Camera was already released.
            }
            executor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

/** Decode one QR code from the camera's Y plane. */
private fun decodeQr(image: ImageProxy, reader: MultiFormatReader): String? {
    val width = image.width
    val height = image.height
    if (width <= 0 || height <= 0) return null
    val luminance = yLuminance(image)
    val source = PlanarYUVLuminanceSource(luminance, width, height, 0, 0, width, height, false)
    val bitmap = BinaryBitmap(HybridBinarizer(source))
    return try {
        reader.decodeWithState(bitmap).text
    } catch (_: Exception) {
        null
    } finally {
        reader.reset()
    }
}

private fun yLuminance(image: ImageProxy): ByteArray {
    val plane = image.planes[0]
    val width = image.width
    val height = image.height
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val out = ByteArray(width * height)
    val buffer = plane.buffer.duplicate()
    if (pixelStride == 1) {
        if (rowStride == width) {
            buffer.get(out, 0, minOf(out.size, buffer.remaining()))
        } else {
            val row = ByteArray(minOf(rowStride, buffer.remaining()))
            for (y in 0 until height) {
                val remaining = buffer.remaining()
                if (remaining <= 0) break
                val length = minOf(rowStride, remaining)
                buffer.get(row, 0, length)
                System.arraycopy(row, 0, out, y * width, minOf(width, length))
            }
        }
    } else {
        val limit = buffer.limit()
        for (y in 0 until height) {
            val base = y * rowStride
            if (base >= limit) break
            for (x in 0 until width) {
                val index = base + x * pixelStride
                if (index >= limit) break
                out[y * width + x] = buffer.get(index)
            }
        }
    }
    return out
}

private fun hasCameraPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
