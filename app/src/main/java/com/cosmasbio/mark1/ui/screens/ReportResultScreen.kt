package com.cosmasbio.mark1.ui.screens

import android.graphics.BitmapFactory
import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import kotlinx.coroutines.delay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.model.CaptureResult

private val ReportTop = Color(0xFFE8EEF2)
private val ReportBottom = Color(0xFFBBC5CC)

@Composable
fun ReportResultScreen(
    profileName: String,
    captureResult: CaptureResult?,
    onBack: () -> Unit,
    onRestart: () -> Unit,
    onSaveAndAct: () -> Unit,
    onOpenResultImage: () -> Unit,
    onFindDoctor: (query: String) -> Unit,
    modifier: Modifier = Modifier,
    showStoredSpotReplay: Boolean = false,
) {
    var detailsSelected by remember { mutableStateOf(false) }
    val bottomPadding = 8.dp
    Box(
        modifier = modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(ReportTop, ReportBottom)))
            .statusBarsPadding().navigationBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            ReportHeader(onBack, onOpenResultImage)
            Spacer(Modifier.height(20.dp))
            val capturedAt = captureResult?.capturedAtMillis ?: 0L
            val datePattern = stringResource(R.string.report_result_date_pattern)
            val dateText = remember(capturedAt, datePattern) {
                if (capturedAt > 0L) java.text.SimpleDateFormat(datePattern, java.util.Locale.getDefault())
                    .format(java.util.Date(capturedAt)) else ""
            }
            Text(dateText, color = Color(0xFF7D8589), fontSize = 14.sp, lineHeight = 22.sp, minLines = 1)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.report_result_title), color = Color.Black,
                fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            ReportTabs(detailsSelected) { detailsSelected = it }
            Spacer(Modifier.height(24.dp))
            if (detailsSelected) {
                ReportDetails(profileName, bottomOverlay = bottomPadding + 56.dp, modifier = Modifier.weight(1f))
            } else {
                ReportSummary(captureResult, bottomOverlay = bottomPadding + 56.dp, onSaveAndAct = onSaveAndAct, onFindDoctor = onFindDoctor, modifier = Modifier.weight(1f))
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            ReportBottomActions(Modifier, onBack, onRestart)
        }
    }
}

@Composable
private fun ReportHeader(onBack: () -> Unit, onOpenResultImage: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(56.dp)) {
        CircleAction(Modifier.align(Alignment.CenterStart), onBack) {
            FigmaBackIcon()
        }
        Text(
            stringResource(R.string.report_result_title_bar),
            Modifier.align(Alignment.Center),
            fontSize = 18.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Bold,
        )
        CircleAction(Modifier.align(Alignment.CenterEnd), onOpenResultImage) {
            Icon(Icons.Rounded.IosShare, stringResource(R.string.report_result_export), modifier = Modifier.size(24.dp), tint = FigmaIconInk)
        }
    }
}

@Composable
private fun ReportTabs(details: Boolean, onSelect: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(52.dp).clip(CircleShape).background(Color.White.copy(.52f)).padding(3.dp),
    ) {
        listOf(false to stringResource(R.string.report_result_tab_summary), true to stringResource(R.string.report_result_tab_details)).forEach { (value, title) ->
            Box(
                Modifier.weight(1f).fillMaxSize().clip(CircleShape)
                    .background(if (details == value) Color.White else Color.Transparent)
                    .clickable { onSelect(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    title,
                    color = if (details == value) Color.Black else Color(0xFFB4BEC4),
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private val ResultCardMaxHeight = 200.dp
private val ResultCardMinHeight = 184.dp

/** Only the summary content scrolls; the original header and floating actions remain fixed. */
@Composable
private fun ReportSummary(captureResult: CaptureResult?, bottomOverlay: Dp, onSaveAndAct: () -> Unit, onFindDoctor: (String) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Reserve space for the collapsed kit header without shrinking the plots below their readable size.
        val cardHeight = ((maxHeight - bottomOverlay - 92.dp - 32.dp - 16.dp) / 2)
            .coerceIn(ResultCardMinHeight, ResultCardMaxHeight)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = bottomOverlay + 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AnalyteResults { rows ->
                rows.forEach { row ->
                    ResultCard(row.name, "", row.value, row.unit, row.negative, cardHeight)
                }
            }
            KitAnalysisPanel(captureResult)
            ReportActionButtons(onSaveAndAct, onFindDoctor, canSave = captureResult != null)
        }
    }
}

/** Control Center follows Kit analysis; only Cancel and Restart float. */
@Composable
private fun ReportActionButtons(onSaveAndAct: () -> Unit, onFindDoctor: (query: String) -> Unit, canSave: Boolean) {
    val findDoctorQuery = stringResource(R.string.report_result_find_doctor_query)

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            // iOS 와 같은 값: 높이 48, 완전 둥글게, 가로 그라데이션 #E64E4E → #FF747A,
            // 아이콘 location_on 24 + 간격 7 + 글자 Bold 20(줄 높이 28, 흰색).
            modifier = Modifier.fillMaxWidth().height(48.dp).clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(Color(0xFFE64E4E), Color(0xFFFF747A))))
                .clickable(enabled = canSave, onClick = onSaveAndAct),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.LocationOn,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                stringResource(R.string.report_result_save_and_act_button),
                color = Color.White,
                fontSize = 20.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        // [임시 숨김: 전시회 시연용] "의사 찾기" 버튼. 다시 쓰려면 아래 블록의 주석을 푼다.
        // Row(
        //     modifier = Modifier.fillMaxWidth().height(40.dp).clip(CircleShape)
        //         .background(Brush.horizontalGradient(listOf(Color(0xFFE64E4E), Color(0xFFFF747A))))
        //         .clickable(onClick = { onFindDoctor(findDoctorQuery) }),
        //     horizontalArrangement = Arrangement.Center,
        //     verticalAlignment = Alignment.CenterVertically,
        // ) {
        //     Icon(
        //         imageVector = Icons.Rounded.LocationOn,
        //         contentDescription = null,
        //         tint = Color.White,
        //         modifier = Modifier.size(18.dp),
        //     )
        //     Spacer(Modifier.width(7.dp))
        //     Text(
        //         stringResource(R.string.report_result_find_doctor_button),
        //         color = Color.White,
        //         fontSize = 17.sp,
        //         fontWeight = FontWeight.Bold,
        //     )
        // }
    }
}

/** 값 확인용 임시 섹션. 촬영 이미지와 분석 원본값을 그대로 나열한다. */
@Composable
private fun CaptureDebugSection(captureResult: CaptureResult?) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.report_result_debug_section_title), color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)

        if (captureResult == null) {
            Text(stringResource(R.string.report_result_debug_no_result), color = Color(0xFF7D8589), fontSize = 12.sp)
            return@Column
        }

        val bitmap = remember(captureResult.imagePath) {
            runCatching { BitmapFactory.decodeFile(captureResult.imagePath) }.getOrNull()
        }
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.report_result_captured_image_description),
                modifier = Modifier.fillMaxWidth(),
                contentScale = ContentScale.FillWidth,
            )
        } else {
            Text(stringResource(R.string.report_result_image_load_failed), color = Color(0xFFE64E4E), fontSize = 12.sp)
        }

        DebugValue("imagePath", captureResult.imagePath)
        DebugValue("name", captureResult.name)
        DebugValue("type", captureResult.type)
        DebugValue("info", captureResult.info)

        val analysis = captureResult.analysis
        if (analysis == null) {
            Text(stringResource(R.string.report_result_no_analysis_result), color = Color(0xFFE64E4E), fontSize = 12.sp)
            return@Column
        }

        Spacer(Modifier.height(4.dp))
        DebugValue("tDetected", analysis.tDetected.toString())
        DebugValue("tWeak", analysis.tWeak.toString())
        DebugValue("cPosition", analysis.cPosition?.toString() ?: "null")
        DebugValue("cSnr", analysis.cSnr?.toString() ?: "null")
        DebugValue("tPosition", analysis.tPosition?.toString() ?: "null")
        DebugValue("tSnr", analysis.tSnr?.toString() ?: "null")
        DebugValue("noiseSigma", analysis.noiseSigma.toString())
        DebugValue("numPeaks", analysis.numPeaks.toString())
        DebugValue("peakSeparationPx", analysis.peakSeparationPx.toString())
        DebugValue("h1SplitValid", analysis.h1SplitValid.toString())
        DebugValue("channelName", analysis.channelName)
        DebugValue("image", "${analysis.imageWidth} x ${analysis.imageHeight}")
        DebugValue("roi", "x=${analysis.roiX} y=${analysis.roiY} w=${analysis.roiW} h=${analysis.roiH}")
        DebugValue("analysis.imagePath", analysis.imagePath)

        Spacer(Modifier.height(4.dp))
        Text("rawJson", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(analysis.rawJson, color = Color(0xFF25282A), fontSize = 10.sp)
    }
}

@Composable
private fun DebugValue(label: String, value: String) {
    Text("$label: $value", color = Color(0xFF25282A), fontSize = 12.sp)
}

@Composable
private fun ResultCard(initial: String, name: String, value: String, unit: String, negative: Boolean, height: Dp = ResultCardMaxHeight) {
    // iOS ResultCard 와 같은 값: 모서리 20, 흰색 66%, 흰 테두리 88%. 점 그래프 158 은 오른쪽 24·위 16.
    // 이름은 첫 글자 SemiBold 40, 나머지 Medium 23(한 줄). 글자 영역 폭 156, 여백 위 18·왼쪽 18·아래 15.
    val fullName = initial + name
    val first = fullName.take(1)
    val rest = fullName.drop(1)
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = .66f))
            .border(1.dp, Color.White.copy(alpha = .88f), RoundedCornerShape(20.dp)),
    ) {
        ResultDotPlot(
            negative,
            value.toDoubleOrNull() ?: 0.0,
            cutoffValueFor(negative),
            Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 24.dp),
        )

        Column(
            Modifier
                .padding(start = 18.dp, top = 18.dp, bottom = 15.dp)
                .width(156.dp)
                .fillMaxHeight(),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    first,
                    modifier = Modifier.alignByBaseline(),
                    color = ResultOnSurface,
                    fontSize = 40.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    rest,
                    modifier = Modifier.alignByBaseline(),
                    color = ResultOnSurface,
                    fontSize = 23.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    value,
                    modifier = Modifier.alignByBaseline(),
                    color = ResultOnSurface,
                    fontSize = 40.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    unit,
                    modifier = Modifier.alignByBaseline(),
                    color = Color(0xFF737B80),
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                )
            }
            Text(
                stringResource(R.string.report_result_cutoff_value, cutoffValueFor(negative).toInt()),
                color = Color(0xFF9CA4A8),
                fontSize = 10.sp,
                lineHeight = 12.sp,
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 13.dp, end = 14.dp)
                .size(25.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (negative) Color(0xFFDFFFF0) else Color(0xFFFFDDDF)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (negative) "N" else "P",
                color = if (negative) Color(0xFF2ECF64) else Color(0xFFFF4E59),
                fontSize = 18.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

private val ResultOnSurface = Color(0xFF16181A)

/** 점이 퍼지는 시간(ms). 화면 진입 후 첫 번째만 느리게, 이후는 기존 속도. */
private const val FIRST_REVEAL_MILLIS = 6000
private const val REVEAL_MILLIS = 2800

/** 초록 → 빨강으로 바뀌는 구간의 길이(퍼짐 정도 0~1 기준). */
private const val RED_BLEND = 0.2f

/** 카드에 표시하는 Cut-off Value(ng/mL). 카드 하단 문구와 점 색 기준이 같은 값을 쓴다. */
private fun cutoffValueFor(negative: Boolean): Double = if (negative) 2.0 else 1.0

/**
 * 점도표 눈금에서 수치(ng/mL)가 놓이는 위치(바깥 원 대비 0~1). 눈금 라벨 0·1·10·100 이 바깥 원의 1/4·2/4·3/4·4/4 에 있다:
 * 0~1 은 선형, 1 이상은 로그.
 */
private fun axisFraction(value: Double): Double = when {
    value <= 0.0 -> 0.25
    value < 1.0 -> 0.25 + 0.25 * value
    else -> 0.5 + 0.25 * kotlin.math.log10(value)
}

/**
 * 점이 퍼지는 중 색이 초록에서 빨강으로 바뀌기 시작하는 퍼짐 정도(0~1).
 * 수치가 기준(cut-off)에 이르는 지점 = 눈금에서 cut-off 위치 ÷ 수치 위치. 수치가 기준 이하면 1 을 넘어 빨강이 되지 않는다.
 */
private fun redStartProgress(value: Double, cutoff: Double): Float =
    (axisFraction(cutoff) / axisFraction(value)).toFloat()

/**
 * 결과 카드 점 그래프(iOS ResultDotPlot 과 같은 값). 158x158, 원 4개(바깥 반지름 = 158 x 0.44).
 * 초록 점 무늬가 가운데에서 퍼지고, 양성은 표시 진행값이 cut-off 에 이르면 빨간색으로 바뀐다.
 */
@Composable
private fun ResultDotPlot(negative: Boolean, value: Double, cutoff: Double, modifier: Modifier = Modifier) {
    val reveal = remember(negative) { Animatable(0f) }
    // 첫 번째 퍼짐만 천천히(FIRST_REVEAL_MILLIS), 이후는 기존 속도(REVEAL_MILLIS)로 반복하고 사이에 0.5초 멈춘다.
    LaunchedEffect(negative) {
        var first = true
        while (true) {
            reveal.snapTo(0f)
            val millis = if (first) FIRST_REVEAL_MILLIS else REVEAL_MILLIS
            reveal.animateTo(1f, animationSpec = tween(millis, easing = LinearEasing))
            first = false
            delay(500)
        }
    }

    Canvas(modifier.size(158.dp)) {
        val center = Offset(size.width / 2, size.height / 2)
        val maxRadius = size.minDimension * .44f
        for (i in 1..4) {
            drawCircle(
                Color(0xFF9AA5AA).copy(alpha = .28f),
                maxRadius * i / 4f,
                center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(1f),
            )
        }

        // 숫자 7, #5A6469(알파 90/255). 글자 아래쪽이 각 원 위쪽 끝에서 8 아래에 온다.
        val labelPaint = Paint().apply {
            color = android.graphics.Color.argb(90, 0x5A, 0x64, 0x69)
            textSize = 7.dp.toPx()
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        listOf("100", "10", "1", "0").forEachIndexed { index, label ->
            drawContext.canvas.nativeCanvas.drawText(
                label,
                center.x,
                center.y - maxRadius * (4 - index) / 4f + 8.dp.toPx() - labelPaint.descent(),
                labelPaint,
            )
        }

        // 퍼짐 앞쪽이 가운데에서 바깥으로 지나가며 각 점이 커지고 진해진다.
        val frontHalfWidth = .16f
        val front = reveal.value * (1f + 2f * frontHalfWidth)
        val redMix = ((reveal.value - redStartProgress(value, cutoff)) / RED_BLEND).coerceIn(0f, 1f)
        val tint = if (negative) Color(0xFF34D066) else lerp(Color(0xFF34D066), Color(0xFFFF5D68), redMix)
        val cells = if (negative) 7 else 18
        val limit = if (negative) 7.4f else 18.3f
        val pitch = (if (negative) 2.15f else 2.05f).dp.toPx()
        val baseRadius = (if (negative) 1.55f else 1.25f).dp.toPx()
        for (row in -cells..cells) for (column in -cells..cells) {
            val distance = kotlin.math.sqrt((row * row + column * column).toFloat())
            if (distance > limit) continue
            val dotReveal = ((front - distance / limit) / (2f * frontHalfWidth)).coerceIn(0f, 1f)
            if (dotReveal <= 0f) continue
            val alpha = if (negative) {
                (1f - distance / 9f).coerceIn(.18f, .9f) * dotReveal
            } else {
                (.42f + (1f - distance / 18.3f) * .48f).coerceIn(0f, 1f) * dotReveal
            }
            drawCircle(
                tint.copy(alpha = alpha),
                baseRadius * (.35f + .65f * dotReveal),
                Offset(center.x + column * pitch, center.y + row * pitch),
            )
        }
    }
}

@Composable
private fun ReportDetails(profileName: String, bottomOverlay: Dp, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(20.dp)).background(Color.White.copy(.63f))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DetailSection(stringResource(R.string.report_result_detail_section_diagnostic_product))
            DetailRow(stringResource(R.string.report_result_detail_label_model), "COSMAS001", showChevron = true)
            DetailRow(stringResource(R.string.report_result_detail_label_kit), "COSMAS001 KIT", showChevron = true)
            DetailRow(stringResource(R.string.report_result_detail_label_location), stringResource(R.string.report_result_detail_value_location), address = true, labelMinWidth = 64.dp)
            DetailSection(stringResource(R.string.report_result_detail_section_profile), Modifier.padding(top = 24.dp))
            DetailRow(stringResource(R.string.report_result_detail_label_name), profileName.ifBlank { stringResource(R.string.report_result_default_profile_name) })
            DetailRow(stringResource(R.string.report_result_detail_label_age), "31")
            DetailRow(stringResource(R.string.report_result_detail_label_email), "cosmas@cosmas.com")
            DetailRow(stringResource(R.string.report_result_detail_label_phone), "+82-10-1234-5678")
            DetailRow(stringResource(R.string.report_result_detail_label_address), stringResource(R.string.report_result_detail_value_address), address = true)
            DetailSection(stringResource(R.string.report_result_detail_section_company), Modifier.padding(top = 24.dp))
            DetailRow(stringResource(R.string.report_result_detail_label_company_name), stringResource(R.string.report_result_detail_value_company))
            DetailRow(stringResource(R.string.report_result_detail_label_car_type), "Truck")
            DetailRow(stringResource(R.string.report_result_detail_label_plate_number), stringResource(R.string.report_result_detail_value_plate_number))
        }
        Spacer(Modifier.height(bottomOverlay + 48.dp))
    }
}

@Composable
private fun DetailSection(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier,
    color = Color(0xFF4B5155),
    fontSize = 16.sp,
    lineHeight = 24.sp,
    fontWeight = FontWeight.Bold,
)

@Composable
private fun DetailRow(
    label: String,
    value: String,
    showChevron: Boolean = false,
    address: Boolean = false,
    labelMinWidth: Dp = 80.dp,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            label,
            Modifier.widthIn(min = labelMinWidth),
            color = Color(0xFF7C858A),
            fontSize = 16.sp,
            lineHeight = 28.8.sp,
            maxLines = 1,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            value,
            Modifier.weight(1f),
            color = Color(0xFF25282A),
            fontSize = 16.sp,
            lineHeight = 28.8.sp,
            textAlign = TextAlign.End,
            textDecoration = if (address) androidx.compose.ui.text.style.TextDecoration.Underline else null,
        )
        if (showChevron) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.height(28.8.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(width = 7.59.dp, height = 13.06.dp)) {
                    val w = 1.5.dp.toPx()
                    val path = Path().apply {
                        moveTo(w / 2, w / 2)
                        lineTo(size.width - w / 2, size.height / 2)
                        lineTo(w / 2, size.height - w / 2)
                    }
                    drawPath(
                        path,
                        FigmaChevronColor,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            w,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            join = androidx.compose.ui.graphics.StrokeJoin.Round,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReportBottomActions(modifier: Modifier, onBack: () -> Unit, onRestart: () -> Unit) {
    // iOS: 취소 27% · 재검사 73%, 간격 12, 좌우 16, 높이 56.
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(.27f).height(56.dp).figmaShadow(CircleShape).clip(CircleShape).background(Color.White).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.report_result_cancel_button), color = ResultOnSurface, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.weight(.73f).height(56.dp).blackButtonShadow(CircleShape).clip(CircleShape).background(Color.Black).clickable(onClick = onRestart), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.report_result_restart_button), color = Color.White, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable private fun CircleAction(modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) =
    FigmaCircleButton(onClick, modifier, content = content)
