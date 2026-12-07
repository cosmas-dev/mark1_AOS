package com.cosmasbio.mark1.ui.screens

import android.graphics.BitmapFactory
import android.graphics.Paint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.data.integrity.IntegrityHasher
import com.cosmasbio.mark1.model.CaptureResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val KitMint = Color(0xFF98EBD5)
private val KitMuted = Color(0xFF747D84)
private data class KitPreview(val image: ImageBitmap?, val spots: List<KitSpotResult>?)

@Composable
internal fun KitAnalysisPanel(capture: CaptureResult?, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(capture?.captureId, capture?.imagePath) { mutableStateOf(false) }
    var preview by remember(capture) { mutableStateOf<KitPreview?>(null) }
    val angle by animateFloatAsState(if (expanded) 180f else 0f, tween(220), label = "kitChevron")
    val shape = RoundedCornerShape(20.dp)
    val expandedDescription = stringResource(if (expanded) R.string.kit_analysis_expanded else R.string.kit_analysis_collapsed)
    LaunchedEffect(expanded, capture) {
        if (expanded && preview == null) {
            preview = withContext(Dispatchers.IO) {
                val path = capture?.imagePath.orEmpty()
                val file = File(path)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                if (!file.isFile || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    KitPreview(null, null)
                } else {
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
                    val bitmap = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                    val matches = capture?.imageSha256.isNullOrBlank() ||
                        runCatching { IntegrityHasher.sha256(file) == capture?.imageSha256 }.getOrDefault(false)
                    val scores = if (matches && capture != null) storedKitResults(capture, bounds.outWidth, bounds.outHeight) else null
                    KitPreview(bitmap?.asImageBitmap(), scores)
                }
            }
        }
    }
    Column(
        modifier.fillMaxWidth().testTag("kitAnalysisPanel").figmaShadow(shape).clip(shape)
            .background(FigmaGlassBrush).border(1.dp, Color.White.copy(.88f), shape)
            .animateContentSize(tween(260)),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 92.dp)
                .testTag("kitAnalysisToggle")
                .semantics { stateDescription = expandedDescription }
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScanCornerIcon(Modifier.size(48.dp))
            Spacer(Modifier.width(16.dp))
            Box(Modifier.width(1.dp).height(52.dp).background(Color(0xFFBFC6CB)))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.kit_analysis_title), color = Color.Black, fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(3.dp))
                Text(stringResource(R.string.kit_analysis_subtitle), color = KitMuted, fontSize = 16.sp, lineHeight = 22.sp)
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(28.dp).rotate(angle), tint = Color(0xFF171B1E))
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val data = preview
                when {
                    data == null -> Text(stringResource(R.string.kit_analysis_loading), color = KitMuted, modifier = Modifier.padding(12.dp))
                    data.image == null -> Text(stringResource(R.string.kit_analysis_image_missing), color = KitMuted, modifier = Modifier.padding(12.dp))
                    else -> {
                        KitOverlayImage(data.image, data.spots)
                        Spacer(Modifier.height(0.dp))
                        if (data.spots == null) {
                            Text(stringResource(R.string.kit_analysis_unavailable), color = KitMuted, fontSize = 14.sp, lineHeight = 20.sp)
                        } else {
                            KitLaneRow(stringResource(R.string.kit_analysis_left), data.spots.single { it.spot == KitSpot.LC }, data.spots.single { it.spot == KitSpot.LT })
                            KitLaneRow(stringResource(R.string.kit_analysis_right), data.spots.single { it.spot == KitSpot.RC }, data.spots.single { it.spot == KitSpot.RT })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanCornerIcon(modifier: Modifier) {
    Canvas(modifier) {
        val arm = size.width * .32f
        val inset = 1.5.dp.toPx()
        val stroke = 3.dp.toPx()
        for (right in listOf(false, true)) for (bottom in listOf(false, true)) {
            val x = if (right) size.width - inset else inset
            val y = if (bottom) size.height - inset else inset
            drawLine(KitMint, Offset(x, y), Offset(x + if (right) -arm else arm, y), stroke, StrokeCap.Round)
            drawLine(KitMint, Offset(x, y), Offset(x, y + if (bottom) -arm else arm), stroke, StrokeCap.Round)
        }
    }
}

/** Image and every overlay share one transform, so resizing never detaches markers from the photograph. */
@Composable
private fun KitOverlayImage(image: ImageBitmap, spots: List<KitSpotResult>?) {
    val context = LocalContext.current
    val face = remember { ResourcesCompat.getFont(context, R.font.pretendard_regular) }
    val description = stringResource(R.string.kit_analysis_image_description)
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("kitAnalysisImage")) {
        val pictureWidth = maxWidth * (240f / 340f)
        val pictureHeight = pictureWidth * image.height / image.width
        Box(Modifier.fillMaxWidth().height(pictureHeight)) {
            Image(image, description, Modifier.width(pictureWidth).fillMaxHeight().align(Alignment.Center).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit)
            if (spots != null) Canvas(Modifier.matchParentSize()) {
                val unit = size.width / 340f
                scale(unit, unit, pivot = Offset.Zero) {
                    val ratio = 240f / 820f
                    fun point(x: Float, y: Float) = Offset(50f + x * ratio, y * ratio)
                    val windowStart = point(112f, 70f)
                    val windowEnd = point(603f, 719f)
                    for (right in listOf(false, true)) for (bottom in listOf(false, true)) {
                        val x = if (right) windowEnd.x else windowStart.x
                        val y = if (bottom) windowEnd.y else windowStart.y
                        drawLine(KitMint, Offset(x, y), Offset(x + if (right) -20f else 20f, y), 1.5f, StrokeCap.Round)
                        drawLine(KitMint, Offset(x, y), Offset(x, y + if (bottom) -20f else 20f), 1.5f, StrokeCap.Round)
                    }
                    for ((left, right) in listOf(266f to 366f, 389f to 487f)) {
                        val start = point(left, 113f)
                        val end = point(right, 650f)
                        drawRect(Color(0xFFF3F0E7), start, Size(end.x - start.x, end.y - start.y), style = Stroke(1f))
                    }
                    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = 11f; color = android.graphics.Color.WHITE; textAlign = Paint.Align.CENTER }
                    for (call in spots) {
                        val center = point(call.spot.x, call.spot.y)
                        val radius = 32f * ratio
                        drawCircle(if (call.present) KitMint else Color(0xFFF3F0E7), radius, center,
                            style = Stroke(1.4f, pathEffect = if (call.present) null else PathEffect.dashPathEffect(floatArrayOf(4f, 3f))))
                        drawContext.canvas.nativeCanvas.drawText(call.spot.label, center.x, center.y - radius - 8f, textPaint)
                        val isLeft = call.spot == KitSpot.LC || call.spot == KitSpot.LT
                        val labelY = center.y + if (call.spot == KitSpot.LC || call.spot == KitSpot.RC) -30f else 28f
                        val labelX = if (isLeft) 12f else 227f
                        val edge = Offset(if (isLeft) labelX + 82f else labelX, labelY)
                        val anchor = Offset(center.x + if (isLeft) -radius else radius, center.y)
                        drawLine(KitMint, edge, anchor, 1.3f)
                        drawCircle(KitMint, 2.5f, anchor)
                        drawRoundRect(Color(0xFF202D2B), Offset(labelX, labelY - 13f), Size(82f, 26f), CornerRadius(13f))
                        drawRoundRect(KitMint, Offset(labelX, labelY - 13f), Size(82f, 26f), CornerRadius(13f), style = Stroke(.6f))
                        drawCircle(KitMint, 2.2f, edge)
                        textPaint.textSize = 13f
                        drawContext.canvas.nativeCanvas.drawText("${call.spot.label} ${scoreText(call.score)}", labelX + 41f, labelY - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
                        textPaint.textSize = 11f
                    }
                }
            }
        }
    }
}

@Composable
private fun KitLaneRow(title: String, control: KitSpotResult, test: KitSpotResult) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(.62f)).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(.31f), color = Color.Black, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
        Box(Modifier.width(1.dp).height(40.dp).background(Color(0xFFBDC4CA)))
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(.69f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            KitScoreRow("C", control)
            KitScoreRow("T", test)
        }
    }
}

@Composable
private fun KitScoreRow(label: String, result: KitSpotResult) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(22.dp), color = KitMuted, fontSize = 16.sp)
        Text(scoreText(result.score), color = KitMuted, fontSize = 16.sp)
        Text("  ·  ", color = KitMuted, fontSize = 16.sp)
        Text(stringResource(if (result.present) R.string.kit_analysis_present else R.string.kit_analysis_absent), color = if (result.present) Color(0xFF3658BE) else KitMuted, fontSize = 16.sp)
    }
}

private fun scoreText(score: Double) = String.format(Locale.ROOT, "%.4f", score)
