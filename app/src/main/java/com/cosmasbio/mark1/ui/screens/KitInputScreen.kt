package com.cosmasbio.mark1.ui.screens

import android.Manifest
import android.content.pm.PackageManager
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
import com.cosmasbio.mark1.analyzer.PhotometryResult
import com.cosmasbio.mark1.data.input.*
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import com.cosmasbio.mark1.data.reading.StoredExamIndex
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import java.text.DateFormat
import java.util.Date
import java.util.UUID

internal suspend fun readKitCode(image: InputImage): String {
    val options = BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
    return BarcodeScanning.getClient(options).use { scanner ->
        scanner.process(image).await().singleOrNull()?.rawValue
            ?: throw KitInputException(KitInputException.Reason.MALFORMED)
    }
}

@Composable
internal fun KitInputScreen(
    validate: suspend (String, String) -> KitQr,
    capture: suspend (String, KitQr) -> KitInputReceipt,
    lookup: suspend (String, Int?) -> KitInputReceipt?,
    listSaved: suspend () -> List<StoredExamIndex>,
    onReport: (String, Int) -> Unit,
    onLegacy: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val id = rememberSaveable { UUID.randomUUID().toString() }
    var openedId by rememberSaveable { mutableStateOf<String?>(null) }
    var openedRevision by rememberSaveable { mutableStateOf<Int?>(null) }
    var entries by remember { mutableStateOf<List<StoredExamIndex>?>(null) }
    var kit by remember { mutableStateOf<KitQr?>(null) }
    var saved by remember { mutableStateOf<KitInputReceipt?>(null) }
    var busy by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var error by remember { mutableIntStateOf(0) }
    fun runInput(action: suspend () -> Unit) {
        if (busy) return
        error = 0
        busy = true
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: KitInputException) {
                error = when (e.reason) {
                    KitInputException.Reason.EXPIRED -> R.string.s0_expired
                    KitInputException.Reason.UNKNOWN_LAYOUT -> R.string.s0_unknown
                    KitInputException.Reason.UNSUPPORTED_PANEL -> R.string.s0_panel
                    KitInputException.Reason.DUPLICATE -> R.string.s0_duplicate
                    KitInputException.Reason.MALFORMED -> R.string.s0_invalid
                    KitInputException.Reason.IMAGE -> R.string.s0_bad_frame
                }
            } catch (_: Exception) { error = R.string.s0_failed }
            finally { busy = false }
        }
    }
    LaunchedEffect(id) {
        try {
            saved = lookup(openedId ?: id, openedRevision)
            openedRevision = saved?.saved?.revision
            ready = true
        }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = R.string.s0_failed }
    }
    entries?.let { rows ->
        AlertDialog(onDismissRequest = { entries = null },
            title = { Text(stringResource(R.string.s7_receipts)) },
            text = {
                if (rows.isEmpty()) Text(stringResource(R.string.s7_no_receipts))
                else LazyColumn {
                    items(rows, key = { it.captureId }) { item ->
                        TextButton(onClick = {
                            entries = null
                            runInput {
                                val receipt = checkNotNull(lookup(item.captureId, item.revision))
                                saved = receipt
                                openedId = item.captureId
                                openedRevision = receipt.saved.revision
                            }
                        }) {
                            Column {
                                Text(DateFormat.getDateTimeInstance().format(Date(item.capturedAt)) + "\n" + item.captureId)
                                item.revision?.let { Text(stringResource(R.string.s8_revision, it)) }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { entries = null }) { Text(stringResource(R.string.s0_close)) } },
        )
    }
    fun scan(image: suspend () -> InputImage) {
        kit = null
        runInput { kit = validate(id, readKitCode(image())) }
    }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scan { withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) } }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null) scan { InputImage.fromBitmap(bitmap, 0) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) runCatching { camera.launch(null) }.onFailure { error = R.string.s0_camera_unavailable }
        else error = R.string.s0_camera_unavailable
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.s0_title), style = MaterialTheme.typography.headlineSmall)
        val receipt = saved
        val selected = kit
        if (receipt != null) {
            val row = receipt.input
            Text(stringResource(R.string.s0_saved))
            Text(stringResource(R.string.s0_receipt, row.captureId, row.imageFormat, row.width, row.height, row.imageSha256))
            Text(stringResource(R.string.s8_revision, receipt.saved.revision))
            Text(stringResource(readingStatusResource(receipt.photometry is PhotometryResult.Measured)))
            Text(stringResource(readingMessage(receipt.photometry)))
            Button(onClick = { onReport(row.captureId, receipt.saved.revision) }) { Text(stringResource(R.string.s8_detail)) }
        } else {
            Text(stringResource(R.string.s0_hint))
            Button(enabled = ready && !busy, onClick = {
                if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
                    runCatching { camera.launch(null) }.onFailure { error = R.string.s0_camera_unavailable }
                else permission.launch(Manifest.permission.CAMERA)
            }) { Text(stringResource(R.string.s0_camera)) }
            OutlinedButton(enabled = ready && !busy, onClick = { photo.launch("image/*") }) {
                Text(stringResource(R.string.s0_photo))
            }
            if (selected == null) {
                TextButton(enabled = ready && !busy, onClick = { runInput { entries = listSaved() } }) {
                    Text(stringResource(R.string.s7_receipts))
                }
            }
            if (selected != null) {
                Text(stringResource(R.string.s0_kit, selected.panel, selected.lot.toString(), selected.serial.toString(), selected.expires.toString()))
                Button(enabled = !busy, onClick = { runInput { saved = capture(id, selected); openedRevision = saved?.saved?.revision } }) {
                    Text(stringResource(R.string.s0_capture))
                }
            } else if (error == 0) {
                TextButton(enabled = ready && !busy, onClick = onLegacy) { Text(stringResource(R.string.s0_legacy)) }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error != 0) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
        TextButton(onClick = onClose) { Text(stringResource(R.string.s0_close)) }
    }
}
