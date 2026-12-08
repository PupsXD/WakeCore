package com.wakecore.app.missions

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.wakecore.app.domain.model.Difficulty
import com.wakecore.app.domain.model.MissionConfig
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun BarcodeMissionUi(
    config: MissionConfig,
    onMissionCompleted: (MissionCompletionStats) -> Unit,
    modifier: Modifier = Modifier,
) {
    var bypass by remember(config) { mutableStateOf(false) }
    var finished by remember(config) { mutableStateOf(false) }
    var mismatch by remember(config) { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    if (bypass) {
        MissionContent(modifier) {
            Text("Решите пять примеров", style = MaterialTheme.typography.titleMedium)
            MathMissionUi(config.copy(difficulty = Difficulty.BRUTAL, count = 5), onMissionCompleted)
        }
    } else {
        MissionContent(modifier) {
            MissionProgress(if (finished) 1 else 0, 1)
            Text(
                config.barcodeValue ?: "Любой штрихкод/QR",
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (!finished) {
                CameraScanner(
                    onCode = { code ->
                        if (!bypass && !finished) {
                            if (config.barcodeValue == null || config.barcodeValue == code) {
                                finished = true
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                onMissionCompleted(MissionCompletionStats())
                            } else if (!mismatch) {
                                mismatch = true
                                haptic.performHapticFeedback(HapticFeedbackType.Reject)
                            }
                        }
                    },
                )
            }
            if (mismatch && !finished) {
                Text("Наведите камеру на сохранённый код", color = MaterialTheme.colorScheme.error)
            }
            TextButton(
                enabled = !finished,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    bypass = true
                },
            ) {
                Text("Нет штрихкода рядом?")
            }
        }
    }
}

@Composable
fun BarcodeScannerDialog(onScanned: (String) -> Unit, onDismiss: () -> Unit) {
    var delivered by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сканировать код") },
        text = {
            if (!delivered) {
                CameraScanner(onCode = { code ->
                    if (!delivered) {
                        delivered = true
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onScanned(code)
                    }
                })
            } else {
                Text("Код считан")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

@Composable
private fun CameraScanner(onCode: (String) -> Unit) {
    val context = LocalContext.current
    var granted by remember(context) {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    if (!granted) {
        FilledTonalButton(onClick = { permission.launch(Manifest.permission.CAMERA) }) {
            Text("Разрешить доступ к камере")
        }
        return
    }

    val owner = LocalLifecycleOwner.current
    val currentOnCode by rememberUpdatedState(onCode)
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val view = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    var unavailable by remember(context, owner) { mutableStateOf(false) }

    DisposableEffect(context, owner, view) {
        val active = AtomicBoolean(true)
        val executor = Executors.newSingleThreadExecutor()
        val future = ProcessCameraProvider.getInstance(context)
        val preview = Preview.Builder().build().apply { setSurfaceProvider(view.surfaceProvider) }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageRotationEnabled(true)
            .build()
        val decoder = BarcodeFrameDecoder()
        var provider: ProcessCameraProvider? = null
        var lastCode: String? = null
        var lastDispatchMs = 0L
        analysis.setAnalyzer(executor) { image ->
            val code = try {
                if (active.get()) decoder.decode(image) else null
            } finally {
                image.close()
            }
            val now = SystemClock.elapsedRealtime()
            if (code != null && (code != lastCode || now - lastDispatchMs >= 750L)) {
                lastCode = code
                lastDispatchMs = now
                mainExecutor.execute { if (active.get()) currentOnCode(code) }
            }
        }
        future.addListener({
            if (active.get()) {
                try {
                    val cameraProvider = future.get()
                    provider = cameraProvider
                    val camera = if (cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    } else {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    }
                    analysis.targetRotation = view.display?.rotation ?: android.view.Surface.ROTATION_0
                    preview.targetRotation = analysis.targetRotation
                    cameraProvider.bindToLifecycle(owner, camera, preview, analysis)
                } catch (_: Exception) {
                    unavailable = true
                }
            }
        }, mainExecutor)
        onDispose {
            active.set(false)
            analysis.clearAnalyzer()
            provider?.unbind(preview, analysis)
            executor.shutdown()
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth().height(220.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (unavailable) {
                Text("Камера недоступна", textAlign = TextAlign.Center)
            } else {
                AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
                Canvas(Modifier.fillMaxSize().padding(24.dp)) {
                    val length = 21.dp.toPx()
                    val stroke = 2.dp.toPx()
                    for (left in listOf(true, false)) {
                        for (top in listOf(true, false)) {
                            val x = if (left) 0f else size.width
                            val y = if (top) 0f else size.height
                            val dx = if (left) length else -length
                            val dy = if (top) length else -length
                            drawLine(Color.White, Offset(x, y), Offset(x + dx, y), stroke)
                            drawLine(Color.White, Offset(x, y), Offset(x, y + dy), stroke)
                        }
                    }
                }
            }
        }
    }
}

private class BarcodeFrameDecoder {
    private val reader = MultiFormatReader().apply {
        setHints(mapOf(
            DecodeHintType.POSSIBLE_FORMATS to listOf(
                BarcodeFormat.QR_CODE, BarcodeFormat.EAN_13, BarcodeFormat.EAN_8,
                BarcodeFormat.UPC_A, BarcodeFormat.CODE_128, BarcodeFormat.CODE_39,
            ),
            DecodeHintType.TRY_HARDER to true,
        ))
    }
    private var luminance = ByteArray(0)

    fun decode(image: ImageProxy): String? {
        val plane = image.planes.first()
        val width = image.width
        val height = image.height
        if (plane.pixelStride != 1 || width == 0 || height == 0) return null
        val buffer = plane.buffer
        val start = buffer.position()
        if (start + (height - 1) * plane.rowStride + width > buffer.limit()) return null
        if (luminance.size != width * height) luminance = ByteArray(width * height)
        repeat(height) { row ->
            buffer.position(start + row * plane.rowStride)
            buffer.get(luminance, row * width, width)
        }
        val source = PlanarYUVLuminanceSource(luminance, width, height, 0, 0, width, height, false)
        return try {
            reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
        } catch (_: ReaderException) {
            null
        } finally {
            reader.reset()
        }
    }
}

