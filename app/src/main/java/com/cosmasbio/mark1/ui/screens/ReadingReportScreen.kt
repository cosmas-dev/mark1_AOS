package com.cosmasbio.mark1.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.analyzer.KitAlignment
import com.cosmasbio.mark1.analyzer.PhotometryResult
import com.cosmasbio.mark1.data.input.KitInputReceipt
import com.cosmasbio.mark1.data.integrity.ResultGalleryExporter
import com.cosmasbio.mark1.model.ExamHistoryRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.DateFormat
import java.util.Date

internal fun readingMessage(result: PhotometryResult): Int = when (result) {
    is PhotometryResult.Measured -> if (result.lanes.any { it.qc.isNotEmpty() })
        R.string.s2_quality_hold else R.string.s2_measured
    is PhotometryResult.Held -> when (result.upstream) {
        KitAlignment.Reason.LOSSY_JPEG -> R.string.s0_jpeg_hold
        KitAlignment.Reason.UNVERIFIED_FRAME -> R.string.s0_crop_hold
        KitAlignment.Reason.NO_PROFILE -> R.string.s1_profile_pending
        else -> if (result.reason == PhotometryResult.Hold.NO_CALIBRATION ||
            result.reason == PhotometryResult.Hold.INVALID_CALIBRATION)
            R.string.s2_calibration_hold else R.string.s2_quality_hold
    }
}

internal fun readingStatusResource(measured: Boolean) = if (measured) R.string.s8_provisional else R.string.s8_held

@Composable
internal fun ReadingHistorySummary(row: ExamHistoryRow) {
    Text(stringResource(R.string.s8_id, row.captureId))
    Text(stringResource(R.string.s8_revision, requireNotNull(row.readingRevision)))
    Text(stringResource(readingStatusResource(row.hasReadingLanes)))
}

// This display contract carries only fields authorized for a local S2 receipt.
internal data class ReadingDisplay(val captureId: String, val revision: Int, val title: String, val lines: List<String>) {
    companion object {
        fun from(context: Context, receipt: KitInputReceipt): ReadingDisplay {
            val result = receipt.photometry
            val saved = receipt.saved
            val input = receipt.input
            val lines = buildList {
                add(context.getString(R.string.s8_id, input.captureId))
                add(context.getString(R.string.s8_revision, saved.revision))
                add(context.getString(readingStatusResource(result is PhotometryResult.Measured)))
                add(context.getString(readingMessage(result)))
                add(DateFormat.getDateTimeInstance().format(Date(input.receivedAt)))
                if (result is PhotometryResult.Measured) {
                    for (lane in result.lanes) {
                        val status = if (lane.qc.isEmpty()) context.getString(R.string.s8_lane_measured)
                            else lane.qc.joinToString(", ") { it.code }
                        add(context.getString(R.string.s8_lane, lane.lane, lane.analyte, status))
                    }
                }
                saved.run.calibration?.let { add(context.getString(R.string.s8_calibration, it)) }
                saved.run.alignment?.let { add(context.getString(R.string.s8_alignment, it)) }
                add(context.getString(R.string.s8_method, saved.run.method))
            }
            return ReadingDisplay(input.captureId, saved.revision, context.getString(R.string.s8_detail), lines)
        }
    }

    fun png(): ByteArray {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 34f }
        val body = (listOf(title) + lines).joinToString("\n\n")
        val layout = StaticLayout.Builder.obtain(body, 0, body.length, paint, 1000)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(true).build()
        val bitmap = Bitmap.createBitmap(1080, layout.height + 80, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            canvas.translate(40f, 40f)
            layout.draw(canvas)
            return ByteArrayOutputStream().use { bytes ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes))
                bytes.toByteArray()
            }
        } finally { bitmap.recycle() }
    }
}

@Composable
internal fun ReadingReportRoute(id: String, revision: Int, load: suspend (String, Int) -> KitInputReceipt?, onBack: () -> Unit) {
    val context = LocalContext.current
    var report by remember(id, revision) { mutableStateOf<ReadingDisplay?>(null) }
    var failed by remember(id, revision) { mutableStateOf(false) }
    LaunchedEffect(id, revision) {
        try {
            val receipt = load(id, revision)
            if (receipt == null || receipt.input.captureId != id || receipt.saved.revision != revision) failed = true
            else report = ReadingDisplay.from(context, receipt)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val display = report
        when {
            display != null -> key(id, revision) { ReadingReportContent(display) }
            failed -> Text(stringResource(R.string.s8_unavailable))
            else -> CircularProgressIndicator()
        }
        TextButton(onClick = onBack) { Text(stringResource(R.string.s0_close)) }
    }
}

@Composable
internal fun ReadingReportContent(report: ReadingDisplay) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saved by rememberSaveable(report.captureId, report.revision) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun save() {
        if (busy || saved) return
        busy = true
        failed = false
        scope.launch {
            try {
                val png = withContext(Dispatchers.Default) { report.png() }
                ResultGalleryExporter.saveReading(context, report.captureId, report.revision, png)
                saved = true
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) save() else failed = true
    }
    Text(if (saved) stringResource(R.string.s8_image_saved) else report.title, style = MaterialTheme.typography.titleLarge)
    report.lines.forEach { Text(it) }
    if (!saved) Button(enabled = !busy, onClick = {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        else save()
    }) { Text(stringResource(R.string.s8_export)) }
    if (busy) LinearProgressIndicator()
    if (failed) Text(stringResource(R.string.s8_export_failed))
}
