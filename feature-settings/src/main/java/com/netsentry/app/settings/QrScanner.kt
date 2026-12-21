package com.netsentry.app.settings

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.netsentry.app.design.SunsetOrange
import com.netsentry.app.design.Motion
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.Radii
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Full-screen camera that reads one QR code (a provider's WireGuard config) and hands back its text.
 * Decoding is ZXing on the device; nothing is sent anywhere. Closes itself on the first code found.
 */
@Composable
internal fun QrScanDialog(onResult: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val done = remember { AtomicBoolean() }
    val worker = remember { Executors.newSingleThreadExecutor() }
    val reader = remember {
        MultiFormatReader().apply {
            setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true))
        }
    }
    val preview = remember { PreviewView(context) }
    DisposableEffect(Unit) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val provider = future.get()
            val shown = Preview.Builder().build().also { it.surfaceProvider = preview.surfaceProvider }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(worker) { image ->
                val text = image.use { decode(reader, it) }
                if (text != null && done.compareAndSet(false, true)) {
                    ContextCompat.getMainExecutor(context).execute { onResult(text) }
                }
            }
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, shown, analysis)
            }.onFailure { ContextCompat.getMainExecutor(context).execute(onDismiss) } // no usable camera
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            runCatching { future.get().unbindAll() }
            worker.shutdown()
        }
    }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView({ preview }, Modifier.fillMaxSize())
            // A frame to aim at; the whole picture is searched anyway.
            ScanFrame(Modifier.align(Alignment.Center).size(248.dp))
            Text(
                stringResource(R.string.wg_scan_hint),
                Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = Spacing.xxl, start = Spacing.xl, end = Spacing.xl),
                style = NetSentry.type.body,
                color = Color.White,
            )
            NetSentryButton(
                stringResource(R.string.settings_cancel),
                onDismiss,
                Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(Spacing.xl),
                kind = ButtonKind.Tonal,
            )
        }
    }
}

/**
 * The aim: four teal corner brackets and a soft scan line gliding top to bottom (still, mid-frame,
 * with reduce motion). The line is read in the draw phase only.
 */
@Composable
private fun ScanFrame(modifier: Modifier) {
    val reduceMotion = NetSentry.reduceMotion
    val sweep = if (reduceMotion) {
        null
    } else {
        rememberInfiniteTransition("scan").animateFloat(
            0.08f,
            0.92f,
            infiniteRepeatable(tween(SCAN_MS, easing = Motion.Emphasized), RepeatMode.Reverse),
            "line",
        )
    }
    Canvas(modifier) {
        val arm = size.minDimension * 0.18f
        val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
        val teal = SunsetOrange
        listOf(
            Offset(0f, 0f) to Offset(1f, 1f),
            Offset(size.width, 0f) to Offset(-1f, 1f),
            Offset(0f, size.height) to Offset(1f, -1f),
            Offset(size.width, size.height) to Offset(-1f, -1f),
        ).forEach { (corner, dir) ->
            drawLine(teal, corner, corner + Offset(arm * dir.x, 0f), stroke.width, StrokeCap.Round)
            drawLine(teal, corner, corner + Offset(0f, arm * dir.y), stroke.width, StrokeCap.Round)
        }
        val y = size.height * (sweep?.value ?: 0.5f)
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, teal.copy(alpha = 0.35f), Color.Transparent), y - 24.dp.toPx(), y + 24.dp.toPx()),
            Offset(size.width * 0.06f, y - 24.dp.toPx()),
            androidx.compose.ui.geometry.Size(size.width * 0.88f, 48.dp.toPx()),
        )
        drawLine(teal, Offset(size.width * 0.08f, y), Offset(size.width * 0.92f, y), 1.5.dp.toPx())
    }
}

private const val SCAN_MS = 1600

/** The QR text in one camera frame, or null. Uses only the brightness plane (Y of YUV), which is all ZXing needs. */
private fun decode(reader: MultiFormatReader, image: ImageProxy): String? {
    val plane = image.planes[0]
    val bytes = ByteArray(plane.buffer.remaining()).also { plane.buffer.get(it) }
    val source = PlanarYUVLuminanceSource(bytes, plane.rowStride, image.height, 0, 0, image.width, image.height, false)
    return try {
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
    } catch (_: NotFoundException) {
        null
    } finally {
        reader.reset()
    }
}
