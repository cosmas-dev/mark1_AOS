package com.cosmasbio.mark1.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.data.integrity.ResultGalleryExporter
import com.cosmasbio.mark1.data.local.ResultStatus
import com.cosmasbio.mark1.model.CaptureResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GrayScaleResultScreen(
    captureResult: CaptureResult,
    onPrepareResult: suspend (String) -> CaptureResult?,
    onRetry: () -> Unit,
    onBackHome: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember(captureResult.captureId) { mutableStateOf(captureResult) }
    var busy by remember(captureResult.captureId) { mutableStateOf(false) }
    var message by remember(captureResult.captureId) { mutableStateOf<String?>(null) }

    suspend fun prepare() {
        busy = true
        message = null
        try {
            result = onPrepareResult(result.captureId) ?: result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = context.getString(R.string.result_image_operation_failed)
        } finally { busy = false }
    }

    // Resume interrupted generation on entry; immutable READY files are checked, never regenerated.
    LaunchedEffect(captureResult.captureId) {
        if (result.resultStatus == ResultStatus.PENDING || result.resultStatus == ResultStatus.READY) prepare()
    }

    fun saveImage() {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                ResultGalleryExporter.save(context, result)
                message = context.getString(R.string.gray_result_save_success)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = context.getString(R.string.result_image_operation_failed)
            } finally { busy = false }
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) saveImage() else message = context.getString(R.string.gray_result_permission_required)
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.gray_result_title)) }, navigationIcon = {
            TextButton(onClick = onBackHome) { Text(stringResource(R.string.result_image_back)) }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (result.imagePath != result.resultImagePath) Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.result_image_original_preview))
                    ResultPreview(result.imagePath, crop = true)
                }
            }
            Text(stringResource(R.string.gray_result_name_label, result.name))
            Text(stringResource(R.string.gray_result_type_label, result.type))
            Text(stringResource(R.string.gray_result_info_label, result.info.ifBlank { "-" }))
            result.analysis?.let {
                Text(stringResource(R.string.gray_result_c_snr_label, it.cSnr?.toString() ?: "-"))
                Text(stringResource(R.string.gray_result_t_snr_label, it.tSnr?.toString() ?: "-"))
                Text(stringResource(R.string.gray_result_t_detected_label,
                    stringResource(if (it.tDetected) R.string.gray_result_detected else R.string.gray_result_not_detected)))
                Text(stringResource(R.string.gray_result_t_weak_label,
                    stringResource(if (it.tWeak) R.string.gray_result_yes else R.string.gray_result_no)))
            }
            Text(stringResource(when (result.resultStatus) {
                ResultStatus.LEGACY -> R.string.result_image_legacy
                ResultStatus.PENDING -> R.string.result_image_pending
                ResultStatus.FAILED -> R.string.result_image_failed
                ResultStatus.READY -> if (result.resultError == null) R.string.result_image_ready else R.string.result_image_file_error
            }))
            result.resultSerial?.let {
                Text(it, style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
            }
            if (result.resultStatus == ResultStatus.READY && result.resultError == null) {
                result.resultImagePath?.let { ResultPreview(it, crop = false) }
                Text(stringResource(R.string.result_image_upload_status_hint))
            }
            if (busy) Text(stringResource(R.string.result_image_working))
            Button(enabled = !busy && result.resultStatus == ResultStatus.READY && result.resultError == null,
                modifier = Modifier.fillMaxWidth(), onClick = {
                    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P && ContextCompat.checkSelfPermission(
                            context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                        permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    } else saveImage()
                }) { Text(stringResource(R.string.gray_result_save_to_gallery_button)) }
            if (result.resultStatus == ResultStatus.PENDING || result.resultStatus == ResultStatus.FAILED ||
                (result.resultStatus == ResultStatus.READY && result.resultError != null)) {
                Button(enabled = !busy, onClick = { scope.launch { prepare() } }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (result.resultStatus == ResultStatus.READY) R.string.result_image_recheck else R.string.result_image_retry))
                }
            }
            message?.let { Text(it) }
            Button(onClick = onRetry, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.gray_result_retry_button))
            }
        }
    }
}

@Composable
private fun ResultPreview(path: String, crop: Boolean) {
    val bitmap by produceState<Bitmap?>(null, path, crop) {
        value = withContext(Dispatchers.IO) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1200) sample *= 2
                val source = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?: return@withContext null
                if (!crop) source else {
                    val width = (source.width * 0.3f).toInt().coerceAtLeast(1)
                    val height = (source.height * 0.3f).toInt().coerceAtLeast(1)
                    val cropped = Bitmap.createBitmap(source, (source.width - width) / 2, (source.height - height) / 2, width, height)
                    if (cropped !== source) source.recycle()
                    cropped
                }
            } catch (e: Exception) { null }
        }
    }
    bitmap?.let {
        Image(it.asImageBitmap(), contentDescription = stringResource(if (crop)
            R.string.gray_result_cropped_image_content_description else R.string.result_image_full_preview),
            modifier = Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
    } ?: Text(stringResource(R.string.gray_result_image_unavailable))
}
