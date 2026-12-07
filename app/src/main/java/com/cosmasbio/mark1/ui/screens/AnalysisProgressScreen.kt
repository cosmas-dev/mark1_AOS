package com.cosmasbio.mark1.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.model.CaptureUiState
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val AnalysisTop = Color(0xFFE8EEF2)
private val AnalysisBottom = Color(0xFFBBC5CC)
private val AnalysisInk = Color(0xFF1E2022)
private val AnalysisBlue = Color(0xFF647B8A)

/** 리더기 촬영/분석 진행 단계. 값이 클수록 뒤쪽 단계이며 되돌아가지 않는다. */
private const val STAGE_PREPARING = 0
private const val STAGE_CAPTURING = 1
private const val STAGE_ANALYZING = 2
private const val STAGE_DONE = 3

@Composable
fun AnalysisProgressScreen(
    captureUiState: CaptureUiState,
    analysisDone: Boolean,
    onStartCapture: () -> Unit,
    onDismissError: () -> Unit,
    onClose: () -> Unit,
    onCancel: () -> Unit,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnComplete by rememberUpdatedState(onComplete)
    val latestOnStartCapture by rememberUpdatedState(onStartCapture)

    // 재시도할 때마다 진행 상태를 처음부터 다시 시작한다.
    var attempt by remember { mutableIntStateOf(0) }
    val progress = remember(attempt) { Animatable(0f) }

    LaunchedEffect(attempt) { latestOnStartCapture() }

    val failed = captureUiState.error != null

    // ViewModel은 분석이 끝나면 상태를 idle로 되돌리므로, 도달한 최대 단계를 따로 기억해
    // 진행률이 뒤로 밀리지 않게 한다.
    val rawStage = when {
        analysisDone -> STAGE_DONE
        captureUiState.analyzing -> STAGE_ANALYZING
        captureUiState.capturing && captureUiState.remainingSeconds == 0 -> STAGE_CAPTURING
        else -> STAGE_PREPARING
    }
    var stage by remember(attempt) { mutableIntStateOf(STAGE_PREPARING) }
    LaunchedEffect(rawStage, attempt) {
        if (rawStage > stage) stage = rawStage
    }

    // 각 단계마다 목표 진행률까지 천천히 채우고, 다음 단계로 넘어가면 이어서 진행한다.
    LaunchedEffect(stage, failed, attempt) {
        if (failed) return@LaunchedEffect
        when (stage) {
            STAGE_PREPARING -> progress.animateTo(.08f, tween(1_200, easing = LinearEasing))
            STAGE_CAPTURING -> progress.animateTo(.55f, tween(9_000, easing = LinearEasing))
            STAGE_ANALYZING -> progress.animateTo(.92f, tween(12_000, easing = LinearEasing))
            else -> {
                progress.animateTo(1f, tween(500, easing = LinearEasing))
                delay(400)
                latestOnComplete()
            }
        }
    }

    val percent = (progress.value * 100f).roundToInt().coerceIn(0, 100)

    // Figma 시안(리더기 시연_영문, 412px 폭)의 값을 그대로 쓴다. 시안의 y 좌표는 화면 맨 위(상태 표시줄 포함)가 기준이다.
    val statusInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(AnalysisTop, AnalysisBottom)))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // 시안: 헤더 Top 48, 좌우 16.
                .padding(start = 16.dp, end = 16.dp, top = (48.dp - statusInset).coerceAtLeast(0.dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnalysisHeader(onClose)
            // 시안: 제목 Top 136. Title 1: Pretendard Bold 24, 줄 높이 125%.
            Spacer(Modifier.height(24.dp))
            Text(
                text = when {
                    failed -> stringResource(R.string.analysis_progress_title_failed)
                    stage == STAGE_DONE -> stringResource(R.string.analysis_progress_title_done)
                    else -> stringResource(R.string.analysis_progress_title_analyzing)
                },
                color = AnalysisInk,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            // 시안 Body 2: Pretendard Regular 14, 줄 높이 180%.
            Text(
                text = when {
                    failed -> captureUiState.error.orEmpty()
                    // 시안(분석 완료 화면)에는 부제가 없다.
                    stage == STAGE_DONE -> ""
                    captureUiState.remainingSeconds > 0 -> stringResource(R.string.analysis_progress_countdown_seconds, captureUiState.remainingSeconds)
                    else -> stringResource(R.string.analysis_progress_time_estimate)
                },
                color = AnalysisInk,
                fontSize = 14.sp,
                lineHeight = 25.2.sp,
                textAlign = TextAlign.Center,
            )
        }

        // 시안: 원형 진행 표시(점 장식 380x380, 링 바깥 지름 약 233)의 중심이 화면 위에서 458.5.
        CircularAnalysisProgress(
            progress.value,
            percent,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = (268.5.dp - statusInset).coerceAtLeast(0.dp)),
        )

        // 시안: 상태 문구("Analyzing..." / "Complete") 가운데가 화면 위에서 약 737. Title 2: Pretendard Bold 20.
        Text(
            text = when {
                failed -> stringResource(R.string.analysis_progress_status_failed)
                stage == STAGE_DONE -> stringResource(R.string.analysis_progress_status_done)
                stage == STAGE_ANALYZING -> stringResource(R.string.analysis_progress_status_analyzing)
                stage == STAGE_CAPTURING -> stringResource(R.string.analysis_progress_status_capturing)
                else -> stringResource(R.string.analysis_progress_status_preparing)
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = (724.dp - statusInset).coerceAtLeast(0.dp)),
            color = Color(0xFF757B80),
            fontSize = 20.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight.Bold,
        )

        // 시안: 버튼 높이 56, 좌우 16, 아래쪽은 화면 아래에서 39(시스템 내비게이션 바가 있으면 그만큼 뺀다). 글자 Button 1: Bold 16.
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = (39.dp - navInset).coerceAtLeast(16.dp),
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (failed) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .blackButtonShadow(CircleShape)
                        .clip(CircleShape)
                        .background(Color.Black)
                        .clickable {
                            onDismissError()
                            attempt++
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.analysis_progress_retry_button), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp)
                    .figmaShadow(CircleShape)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = .92f))
                    .clickable(onClick = onCancel),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.analysis_progress_cancel_button), color = AnalysisInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CircularAnalysisProgress(progress: Float, percent: Int, modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(380.dp), contentAlignment = Alignment.Center) {
        // Figma 점 장식 + 가운데에서 퍼지는 흰 물결(iOS `AnalysisDotField` 와 같은 값).
        AnalysisDotField(modifier = Modifier.fillMaxSize())

        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            // 시안: 링 바깥 지름 약 233, 두께 12 → 중심선 반지름 110.5.
            val innerRadius = 110.5.dp.toPx()

            val stroke = 12.dp.toPx()
            drawCircle(
                color = Color.White.copy(alpha = .82f),
                radius = innerRadius,
                style = Stroke(stroke),
            )
            drawArc(
                color = AnalysisBlue,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                topLeft = Offset(center.x - innerRadius, center.y - innerRadius),
                size = androidx.compose.ui.geometry.Size(innerRadius * 2f, innerRadius * 2f),
                style = Stroke(stroke, cap = StrokeCap.Butt),
            )
        }
        Text(
            text = stringResource(R.string.analysis_progress_percent_label, percent),
            color = AnalysisBlue,
            // 시안: 진행률 숫자 Pretendard Bold 약 48.
            fontSize = 48.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * 분석 중·분석 완료 화면의 점 장식(iOS `AnalysisDotField` 와 같은 값). Figma "08_Scan_ analysis" Vector(380x380).
 * - 반지름 2 점이 15 간격 격자에 놓이고(가운데 점 없이 ±7.5 에서 시작), 반지름 190 원 안쪽만 보인다.
 * - 색은 Radial Gradient #F9F9F9(가운데) → #9FABB2(반지름 190).
 * - 가운데에서 흰 물결이 바깥(200)으로 점점 느려지며 퍼지고, 지나가는 점을 하얗고 크게 만든다. 주기 2초.
 *   로딩 링 안쪽(반지름 104.5 미만)은 평소 비워 두고 물결이 지나갈 때만 흰 점이 잠깐 보인다.
 */
@Composable
private fun AnalysisDotField(modifier: Modifier = Modifier) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "analysis_dots")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = tween(2_000, easing = LinearEasing),
        ),
        label = "analysis_wave",
    )

    Canvas(modifier = modifier) {
        val unit = size.minDimension / 380f
        val center = Offset(size.width / 2f, size.height / 2f)
        val clipRadius = 190f
        val dot = 2f
        val pitch = 15f
        val ringInner = 104.5f
        val innerRgb = floatArrayOf(0xF9.toFloat(), 0xF9.toFloat(), 0xF9.toFloat())
        val outerRgb = floatArrayOf(0x9F.toFloat(), 0xAB.toFloat(), 0xB2.toFloat())

        val waveFront = 200f * (1f - Math.pow((1f - progress).toDouble(), 1.5).toFloat())
        val waveStrength = Math.pow((1f - progress).toDouble(), 0.6).toFloat()

        val brush = Brush.radialGradient(
            colors = listOf(Color(0xFFF9F9F9), Color(0xFF9FABB2)),
            center = center,
            radius = clipRadius * unit,
        )
        val clip = androidx.compose.ui.graphics.Path().apply {
            addOval(
                androidx.compose.ui.geometry.Rect(
                    center = center,
                    radius = clipRadius * unit,
                )
            )
        }

        clipPath(clip) {
            val half = (clipRadius / pitch).toInt()
            for (row in -half until half) {
                for (column in -half until half) {
                    val x = (column + 0.5f) * pitch
                    val y = (row + 0.5f) * pitch
                    val distance = kotlin.math.sqrt(x * x + y * y)
                    if (distance >= clipRadius + dot) continue
                    val point = Offset(center.x + x * unit, center.y + y * unit)
                    val offset = (distance - waveFront) / 16f
                    val strength = waveStrength * kotlin.math.exp(-offset * offset)
                    val insideRing = distance < ringInner
                    if (strength > 0.03f) {
                        // 물결이 지나가는 점은 원래 색에서 흰색 쪽으로 섞고 조금 키운다.
                        // 링 안쪽은 평소에 비어 있으므로 흰 점이 물결 세기만큼 나타났다 사라진다.
                        val radius = (dot + 1.1f * strength) * unit
                        val color = if (insideRing) {
                            Color.White.copy(alpha = minOf(1f, strength * 1.2f))
                        } else {
                            val t = minOf(1f, distance / clipRadius)
                            val w = minOf(1f, strength)
                            fun channel(i: Int): Float {
                                val base = innerRgb[i] + (outerRgb[i] - innerRgb[i]) * t
                                return (base + (255f - base) * w) / 255f
                            }
                            Color(channel(0), channel(1), channel(2))
                        }
                        drawCircle(color = color, radius = radius, center = point)
                    } else if (!insideRing) {
                        drawCircle(brush = brush, radius = dot * unit, center = point)
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalysisHeader(onClose: () -> Unit) {
    // 시안: 헤더 높이 64, 제목 Pretendard Bold 18(#0D0D0D), 닫기 버튼 40x40.
    Box(Modifier.fillMaxWidth().height(64.dp)) {
        Text(
            stringResource(R.string.analysis_progress_header_title),
            modifier = Modifier.align(Alignment.Center),
            color = Color(0xFF0D0D0D),
            fontSize = 18.sp,
            lineHeight = 22.5.sp,
            fontWeight = FontWeight.Bold,
        )
        FigmaCircleButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterEnd)) {
            // 시안: X 모양 14 (#0D0D0D). Material Close 는 24 칸 안에서 14 를 쓴다.
            FigmaCloseIcon()
        }
    }
}
