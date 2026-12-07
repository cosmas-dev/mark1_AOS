package com.cosmasbio.mark1.analyzer

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.cosmasbio.mark1.BuildConfig
import com.cosmasbio.mark1.data.auth.ServerCredentialStore
import com.cosmasbio.mark1.data.local.Mark1Database
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ReplayResult(val image: ImageBitmap, val calls: List<DotPresenceAnalyzer.Call>)

@Composable
internal fun DotReplayPanel(currentImagePath: String? = null) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var busy by remember(currentImagePath) { mutableStateOf(false) }
    var message by remember(currentImagePath) { mutableStateOf<String?>(null) }
    var source by remember(currentImagePath) { mutableStateOf<DotStoredCaptureSource.Capture?>(null) }
    var corners by remember(currentImagePath) { mutableStateOf(emptyList<Offset>()) }
    var result by remember(currentImagePath) { mutableStateOf<ReplayResult?>(null) }

    suspend fun perform(errorMessage: String, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = null
        try {
            action()
        } catch (error: CancellationException) {
            throw error
        } catch (error: IllegalArgumentException) {
            message = error.message ?: errorMessage
        } catch (_: Exception) {
            message = errorMessage
        } finally {
            busy = false
        }
    }

    suspend fun loadCapture() = perform("Could not open or analyze the saved image.") {
        val previousPath = source?.path ?: currentImagePath
        source = null
        corners = emptyList()
        result = null
        val account = ServerCredentialStore(context).userId()
        if (account == null && !BuildConfig.READER_TEST_MODE) {
            message = "Sign in to open saved captures."
            return@perform
        }
        val capture = withContext(Dispatchers.IO) {
            val captures = Mark1Database.getInstance(context).captureDao()
            val stored = DotStoredCaptureSource(captures, File(context.filesDir, "captures"))
            stored.forReport(currentImagePath, account, BuildConfig.READER_TEST_MODE, previousPath) {
                !BuildConfig.OFFLINE_DEMO || DotReferenceFrame.matches(it)
            }
        }
        if (capture == null) {
            message = if (currentImagePath != null) {
                "The current test image could not be opened as a 4-spot image."
            } else if (BuildConfig.OFFLINE_DEMO) {
                "No aligned 4-spot image is available for automatic detection."
            } else {
                "No saved reader image is available."
            }
            return@perform
        }
        source = capture
        result = withContext(Dispatchers.Default) {
            if (BuildConfig.OFFLINE_DEMO || DotReferenceFrame.matches(capture.bitmap)) {
                renderResult(context.assets, capture.bitmap)
            } else {
                null
            }
        }
    }

    suspend fun analyze(bitmap: Bitmap) = perform("4-spot detection failed.") {
        val selected = corners
        result = withContext(Dispatchers.Default) {
            renderResult(context.assets, bitmap, DotCaptureAlignment.fromCorners(selected))
        }
    }

    LaunchedEffect(currentImagePath) { loadCapture() }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("4-Spot Detection Results", style = MaterialTheme.typography.titleMedium)
            if (currentImagePath == null) {
                Text("Saved image check · Separate from the current test")
                Button(onClick = { scope.launch { loadCapture() } }, enabled = !busy) {
                    Text(if (source == null) "Load Saved Image" else "Load Another Saved Image")
                }
            } else if (!busy && source == null && message != null) {
                Button(onClick = { scope.launch { loadCapture() } }) {
                    Text("Load Saved Image")
                }
            }
            if (busy) Text("Processing…")
            message?.let { Text(it) }
            val output = result
            if (output != null) {
                ResultView(output)
            } else if (!busy && !BuildConfig.OFFLINE_DEMO) {
                source?.bitmap?.let { bitmap ->
                    Text("Select the four corners around both white lanes, starting at the top left and moving clockwise.")
                    AlignmentImage(bitmap, corners, busy) { point ->
                        if (corners.size < 4) corners = corners + point
                    }
                    Button(onClick = { scope.launch { analyze(bitmap) } }, enabled = !busy && corners.size == 4) {
                        Text("Detect Spots")
                    }
                    if (corners.isNotEmpty()) {
                        Button(onClick = { corners = emptyList(); message = null }, enabled = !busy) {
                            Text("Reset Corners")
                        }
                    }
                }
            }
        }
    }
}

private fun renderResult(
    assets: AssetManager,
    bitmap: Bitmap,
    alignment: DotCaptureAlignment? = null,
): ReplayResult {
    val aligned = alignment?.normalize(bitmap) ?: bitmap
    try {
        val calls = DotPresenceAnalyzer.analyze(assets, aligned)
        val overlay = DotDetectionOverlay.render(bitmap, calls, alignment?.referenceToSource ?: Matrix())
        return ReplayResult(overlay.asImageBitmap(), calls)
    } finally {
        if (aligned !== bitmap) aligned.recycle()
    }
}

@Composable
private fun AlignmentImage(
    bitmap: Bitmap,
    corners: List<Offset>,
    busy: Boolean,
    onCorner: (Offset) -> Unit,
) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height)
            .pointerInput(bitmap, busy) {
                detectTapGestures { point ->
                    if (!busy) onCorner(Offset(
                        point.x * bitmap.width / size.width,
                        point.y * bitmap.height / size.height,
                    ))
                }
            },
    ) {
        Image(bitmap.asImageBitmap(), "Original saved capture", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Canvas(Modifier.matchParentSize()) {
            val points = corners.map {
                Offset(it.x * size.width / bitmap.width, it.y * size.height / bitmap.height)
            }
            points.zipWithNext().forEach { (a, b) -> drawLine(Color.Cyan, a, b, 2.dp.toPx()) }
            if (points.size == 4) drawLine(Color.Cyan, points.last(), points.first(), 2.dp.toPx())
            points.forEach { drawCircle(Color.Cyan, 5.dp.toPx(), it) }
        }
    }
}


@Composable
private fun ResultView(output: ReplayResult) {
    val leftValid = output.calls.single { it.spot == DotPresenceAnalyzer.Spot.LEFT_C }.present
    val rightValid = output.calls.single { it.spot == DotPresenceAnalyzer.Spot.RIGHT_C }.present
    Text("Left lane: ${validity(leftValid)} · Right lane: ${validity(rightValid)}")
    Text("Overall: ${validity(leftValid && rightValid)}")
    output.calls.forEach { call ->
        val label = if (call.present) "Present" else "Absent"
        val score = String.format(Locale.ROOT, "%.4f", call.score)
        Text("${call.spot.label}: $label · Score $score")
    }
    Image(
        bitmap = output.image,
        contentDescription = "Result window, lanes, and detected C/T spots",
        modifier = Modifier.fillMaxWidth().aspectRatio(output.image.width.toFloat() / output.image.height),
    )
}


private fun validity(valid: Boolean) = if (valid) "Valid" else "Invalid"
