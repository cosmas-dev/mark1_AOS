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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.model.CaptureResult

private val ReportTop = Color(0xFFE8F0F5)
private val ReportBottom = Color(0xFFC5D1D9)

@Composable
fun ReportResultScreen(
    profileName: String,
    captureResult: CaptureResult?,
    onBack: () -> Unit,
    onRestart: () -> Unit,
    onSaveAndAct: () -> Unit,
    onFindDoctor: (query: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var detailsSelected by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ReportTop, ReportBottom)))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
            ReportHeader(onBack)
            // 실제 검사(촬영) 시각. 결과를 아직 불러오지 못했으면 비워 둔다.
            val capturedAt = captureResult?.capturedAtMillis ?: 0L
            val datePattern = stringResource(R.string.report_result_date_pattern)
            val dateText = remember(capturedAt, datePattern) {
                if (capturedAt > 0L) {
                    java.text.SimpleDateFormat(datePattern, java.util.Locale.getDefault())
                        .format(java.util.Date(capturedAt))
                } else {
                    ""
                }
            }
            Text(dateText, color = Color(0xFF7D8589), fontSize = 12.sp, minLines = 1)
            Spacer(Modifier.height(5.dp))
            Text(stringResource(R.string.report_result_title), color = Color.Black, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            ReportTabs(detailsSelected) { detailsSelected = it }
            Spacer(Modifier.height(20.dp))
            if (detailsSelected) ReportDetails(profileName) else ReportSummary(captureResult)
        }
        Column(Modifier.align(Alignment.BottomCenter)) {
            if (!detailsSelected) ReportActionButtons(onSaveAndAct, onFindDoctor)
            ReportBottomActions(
                modifier = Modifier,
                onBack = onBack,
                onRestart = onRestart,
            )
        }
    }
}

@Composable
private fun ReportHeader(onBack: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(74.dp)) {
        CircleAction(Modifier.align(Alignment.CenterStart), onBack) {
            Icon(Icons.Rounded.ChevronLeft, stringResource(R.string.report_result_back), modifier = Modifier.size(26.dp))
        }
        Text(stringResource(R.string.report_result_title_bar), Modifier.align(Alignment.Center), fontSize = 17.sp, fontWeight = FontWeight.Bold)
        CircleAction(Modifier.align(Alignment.CenterEnd), {}) {
            Icon(Icons.Rounded.IosShare, stringResource(R.string.report_result_export), modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun ReportTabs(details: Boolean, onSelect: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(CircleShape).background(Color.White.copy(.52f)).padding(3.dp),
    ) {
        listOf(false to stringResource(R.string.report_result_tab_summary), true to stringResource(R.string.report_result_tab_details)).forEach { (value, title) ->
            Box(
                Modifier.weight(1f).fillMaxSize().clip(CircleShape)
                    .background(if (details == value) Color.White else Color.Transparent)
                    .clickable { onSelect(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(title, color = if (details == value) Color.Black else Color(0xFFB4BEC4), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ReportSummary(captureResult: CaptureResult?) {
    Column(
        Modifier.fillMaxWidth().padding(bottom = 110.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ResultCard(stringResource(R.string.report_result_substance_marijuana), "", "0.3", "ng/mL", true)
        ResultCard(stringResource(R.string.report_result_substance_fentanyl), "", "21.5", "ng/mL", false)
        // [임시 숨김] 값 확인용 섹션(촬영 이미지·분석 원본값). 테스트 때 다시 보려면 아래 두 줄의 주석을 푼다.
        // Spacer(Modifier.height(6.dp))
        // CaptureDebugSection(captureResult)
    }
}

/** "결과 저장 및 조치"·"의사 찾기" 버튼. 스크롤과 무관하게 하단의 취소·재검사 버튼 바로 위에 고정한다. */
@Composable
private fun ReportActionButtons(onSaveAndAct: () -> Unit, onFindDoctor: (query: String) -> Unit) {
    val findDoctorQuery = stringResource(R.string.report_result_find_doctor_query)

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(40.dp).clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(Color(0xFFE64E4E), Color(0xFFFF747A))))
                .clickable(onClick = onSaveAndAct),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.VerifiedUser,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                stringResource(R.string.report_result_save_and_act_button),
                color = Color.White,
                fontSize = 17.sp,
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
private fun ResultCard(initial: String, name: String, value: String, unit: String, negative: Boolean) {
    val fontScale = LocalDensity.current.fontScale
    val initialSize = (30f / fontScale).sp
    val nameSize = (18f / fontScale).sp
    val valueSize = (36f / fontScale).sp
    val unitSize = (9f / fontScale).sp
    val captionSize = (8f / fontScale).sp
    val badgeSize = (15f / fontScale).sp

    Box(
        Modifier
            .fillMaxWidth()
            .height(190.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = .66f))
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = .88f),
                shape = RoundedCornerShape(20.dp),
            ),
    ) {
        Row(
            Modifier.fillMaxSize().padding(start = 18.dp, end = 10.dp, top = 18.dp, bottom = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.width(140.dp).fillMaxSize()) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        initial,
                        modifier = Modifier.alignByBaseline(),
                        fontSize = initialSize,
                        lineHeight = (38f / fontScale).sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        name,
                        modifier = Modifier.alignByBaseline(),
                        fontSize = nameSize,
                        lineHeight = (20f / fontScale).sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        value,
                        modifier = Modifier.alignByBaseline(),
                        fontSize = valueSize,
                        lineHeight = (38f / fontScale).sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        unit,
                        modifier = Modifier.alignByBaseline(),
                        color = Color(0xFF737B80),
                        fontSize = unitSize,
                    )
                }
                Text(
                    stringResource(R.string.report_result_cutoff_value, cutoffValueFor(negative).toInt()),
                    color = Color(0xFF9CA4A8),
                    fontSize = captionSize,
                )
            }
            Spacer(Modifier.weight(1f))
            ResultDotPlot(negative, value.toDoubleOrNull() ?: 0.0, cutoffValueFor(negative))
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
                fontSize = badgeSize,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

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

@Composable
private fun ResultDotPlot(negative: Boolean, value: Double, cutoff: Double) {
    val reveal = remember(negative) { Animatable(0f) }
    // 반복 버전: 한 번 다 퍼진 뒤 잠깐 멈췄다가 처음부터 다시 퍼지는 걸 계속 반복한다.
    // 이 화면에 들어와서 첫 번째 퍼짐만 천천히(FIRST_REVEAL_MILLIS), 두 번째부터는 기존 속도(REVEAL_MILLIS)로 퍼진다.
    // 기존(한 번만 퍼지고 끝) 버전은 바로 아래에 주석으로 남겨뒀다 — 비교해보고 선택할 것.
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
    // 기존 코드(한 번만 퍼지고 그 상태로 멈춤):
    // LaunchedEffect(negative) {
    //     reveal.snapTo(0f)
    //     reveal.animateTo(1f, animationSpec = tween(2800, easing = LinearEasing))
    // }

    Canvas(Modifier.size(158.dp)) {
        val center = Offset(size.width / 2, size.height / 2)
        val maxRadius = size.minDimension * .44f
        repeat(4) { i ->
            drawCircle(
                Color(0xFF9AA5AA).copy(.28f),
                maxRadius * (i + 1) / 4f,
                center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(1f),
            )
        }

        val labelPaint = Paint().apply {
            color = android.graphics.Color.argb(90, 90, 100, 105)
            textSize = 7.dp.toPx()
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        listOf("100", "10", "1", "0").forEachIndexed { index, label ->
            drawContext.canvas.nativeCanvas.drawText(
                label,
                center.x,
                center.y - maxRadius * (4 - index) / 4f + 8.dp.toPx(),
                labelPaint,
            )
        }

        // Wavefront sweeps outward from the center as `reveal` goes 0 -> 1; each dot
        // fades/grows in once the front passes its own distance, so the cluster looks
        // like it's spreading outward rather than popping in all at once.
        val frontHalfWidth = .16f
        val front = reveal.value * (1f + 2f * frontHalfWidth)

        if (negative) {
            for (row in -7..7) for (column in -7..7) {
                val distance = kotlin.math.sqrt((row * row + column * column).toFloat())
                if (distance <= 7.4f) {
                    val normDistance = distance / 7.4f
                    val dotReveal = ((front - normDistance) / (2f * frontHalfWidth)).coerceIn(0f, 1f)
                    if (dotReveal <= 0f) continue
                    val alpha = (1f - distance / 9f).coerceIn(.18f, .9f) * dotReveal
                    val radius = 1.55.dp.toPx() * (.35f + .65f * dotReveal)
                    drawCircle(
                        Color(0xFF34D066).copy(alpha),
                        radius,
                        Offset(center.x + column * 2.15.dp.toPx(), center.y + row * 2.15.dp.toPx()),
                    )
                }
            }
        } else {
            val redMix = ((reveal.value - redStartProgress(value, cutoff)) / RED_BLEND).coerceIn(0f, 1f)
            for (row in -18..18) for (column in -18..18) {
                val distance = kotlin.math.sqrt((row * row + column * column).toFloat())
                if (distance <= 18.3f) {
                    val normDistance = distance / 18.3f
                    val dotReveal = ((front - normDistance) / (2f * frontHalfWidth)).coerceIn(0f, 1f)
                    if (dotReveal <= 0f) continue
                    val alpha = (.42f + (1f - distance / 18.3f) * .48f).coerceIn(0f, 1f) * dotReveal
                    val radius = 1.25.dp.toPx() * (.35f + .65f * dotReveal)
                    // 점은 초록으로 퍼지다가, 수치가 cut-off 에 이르는 지점(redStartProgress)을 넘으면
                    // 이미 퍼진 초록 점들까지 모두 빨강으로 바뀐다(RED_BLEND 만큼 서서히 섞임).
                    drawCircle(
                        lerp(Color(0xFF34D066), Color(0xFFFF5D68), redMix).copy(alpha),
                        radius,
                        Offset(center.x + column * 2.05.dp.toPx(), center.y + row * 2.05.dp.toPx()),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReportDetails(profileName: String) {
    Column(
        Modifier.fillMaxWidth().padding(bottom = 92.dp).verticalScroll(rememberScrollState())
            .clip(RoundedCornerShape(20.dp)).background(Color.White.copy(.63f)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        DetailSection(stringResource(R.string.report_result_detail_section_diagnostic_product))
        DetailRow(stringResource(R.string.report_result_detail_label_model), "COSMAS001  ›")
        DetailRow(stringResource(R.string.report_result_detail_label_kit), "COSMAS001 KIT  ›")
        DetailRow(stringResource(R.string.report_result_detail_label_location), "서울 관악구 봉천로")
        Spacer(Modifier.height(8.dp)); DetailSection(stringResource(R.string.report_result_detail_section_profile))
        DetailRow(stringResource(R.string.report_result_detail_label_name), profileName.ifBlank { stringResource(R.string.report_result_default_profile_name) })
        DetailRow(stringResource(R.string.report_result_detail_label_age), "31")
        DetailRow(stringResource(R.string.report_result_detail_label_email), "cosmas@cosmas.com")
        DetailRow(stringResource(R.string.report_result_detail_label_phone), "+82-10-1234-5678")
        DetailRow(stringResource(R.string.report_result_detail_label_address), "서울 관악구 봉천로")
        Spacer(Modifier.height(8.dp)); DetailSection(stringResource(R.string.report_result_detail_section_company))
        DetailRow(stringResource(R.string.report_result_detail_label_company_name), "고스마")
        DetailRow(stringResource(R.string.report_result_detail_label_car_type), "Truck")
        DetailRow(stringResource(R.string.report_result_detail_label_plate_number), "123가 4567")
    }
}

@Composable private fun DetailSection(text: String) = Text(text, color = Color(0xFF4B5155), fontWeight = FontWeight.Bold)
@Composable private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(.38f), color = Color(0xFF7C858A))
        Text(value, Modifier.weight(.62f), textAlign = TextAlign.End, color = Color(0xFF25282A))
    }
}

@Composable
private fun ReportBottomActions(modifier: Modifier, onBack: () -> Unit, onRestart: () -> Unit) {
    Row(modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(.28f).height(50.dp).shadow(7.dp, CircleShape).clip(CircleShape).background(Color.White).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.report_result_cancel_button), fontWeight = FontWeight.Bold)
        }
        Box(Modifier.weight(.72f).height(50.dp).clip(CircleShape).background(Color.Black).clickable(onClick = onRestart), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.report_result_restart_button), color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable private fun CircleAction(modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(modifier.size(38.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(Color.White.copy(.7f)).border(1.dp, Color.White, CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { content() }
}
