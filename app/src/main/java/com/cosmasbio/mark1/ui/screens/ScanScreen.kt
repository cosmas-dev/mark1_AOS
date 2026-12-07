package com.cosmasbio.mark1.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R
import kotlinx.coroutines.delay

private val ScanTop = Color(0xFFE8EEF2)
private val ScanBottom = Color(0xFFBBC5CC)
private val ScanInk = Color(0xFF1E2022)
private val ScanBlue = Color(0xFF91A3C3)

@Composable
fun ScanScreen(
    onClose: () -> Unit,
    onCancel: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var scanComplete by remember { mutableStateOf(false) }
    var interactionBoost by remember { mutableStateOf(false) }

    // UI preview timing. Replace this with the real device completion state later.
    LaunchedEffect(Unit) {
        delay(7_000)
        scanComplete = true
    }
    LaunchedEffect(interactionBoost) {
        if (interactionBoost) {
            delay(1_200)
            interactionBoost = false
        }
    }

    // Figma 시안(리더기 시연_영문, 412px 폭)의 값을 그대로 쓴다. 시안의 y 좌표는 화면 맨 위(상태 표시줄 포함)가 기준이다.
    val statusInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ScanTop, ScanBottom)))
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
            ScanHeader(onClose = onClose)
            // 시안: 제목 Top 136. Title 1: Pretendard Bold 24, 줄 높이 125%.
            Spacer(Modifier.height(24.dp))

            Text(
                text = if (scanComplete) {
                    stringResource(R.string.scan_result_title)
                } else {
                    stringResource(R.string.scan_scanning_title)
                },
                color = ScanInk,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            // 시안 Body 2: Pretendard Regular 14, 줄 높이 180%.
            Text(
                text = if (scanComplete) stringResource(R.string.scan_complete_subtitle) else stringResource(R.string.scan_time_estimate),
                color = ScanInk,
                fontSize = 14.sp,
                lineHeight = 25.2.sp,
            )
        }

        // 시안(06_Scan_loding): 키트 그림 높이 296.29, 위쪽 끝 281.75(중심 약 430).
        // 스캔 완료(07_Scan_complete)에서도 키트 위쪽 끝을 같은 자리에 둔다(요청: 06 에 맞춤).
        val kitCenter = 430.dp
        AnimatedKit(
            scanComplete = scanComplete,
            interactionBoost = interactionBoost,
            onTap = {
                if (!scanComplete) interactionBoost = true
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = (kitCenter - 150.dp - statusInset).coerceAtLeast(0.dp)),
        )

        // 시안(07_Scan_complete): 키트 아래 "2 types / Drug test kit" 안내. Pretendard Medium 14, 줄 높이 150%, 가운데 정렬, 위에서 592.5.
        if (scanComplete) {
            Text(
                text = stringResource(R.string.scan_kit_caption),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = (592.5.dp - statusInset).coerceAtLeast(0.dp)),
                color = Color(0xFF757B80),
                fontSize = 14.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
        }

        // 시안: 상태 문구("Scanning..." / "Scan complete") 위쪽이 화면 위에서 722(높이 25). Title 2: Pretendard Bold 20.
        Text(
            text = if (scanComplete) stringResource(R.string.scan_status_complete) else stringResource(R.string.scan_status_scanning),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = (722.dp - statusInset).coerceAtLeast(0.dp)),
            color = Color(0xFF757B80),
            fontSize = 20.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight.Bold,
        )

        ScanActions(
            enabled = scanComplete,
            onCancel = onCancel,
            onContinue = onContinue,
            // 시안: 버튼 높이 56, 좌우 16, 아래쪽은 화면 아래에서 39(시스템 내비게이션 바가 있으면 그만큼 뺀다).
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = (39.dp - navInset).coerceAtLeast(16.dp),
                ),
        )
    }
}

@Composable
private fun AnimatedKit(
    scanComplete: Boolean,
    interactionBoost: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "kit_scan")
    val lightSweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (interactionBoost) 3_100 else 3_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "kit_light_sweep",
    )
    val pulse by transition.animateFloat(
        initialValue = .25f,
        targetValue = .68f,
        animationSpec = infiniteRepeatable(
            animation = tween(1_300),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scan_pulse",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(300.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTap,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.kit),
            contentDescription = stringResource(R.string.scan_kit_content_description),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .height(297.dp)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    if (!scanComplete) {
                        val bandHeight = 150.dp.toPx()
                        val offsetY = -bandHeight + lightSweep * (size.height + bandHeight)
                        translate(top = offsetY) {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.5f to Color.White.copy(alpha = .9f),
                                    1f to Color.Transparent,
                                    startY = 0f,
                                    endY = bandHeight,
                                ),
                                size = androidx.compose.ui.geometry.Size(size.width, bandHeight),
                                blendMode = BlendMode.SrcAtop,
                            )
                        }
                    }
                },
        )

        // 시안(06/07): 키트를 둘러싼 타원 궤도 3개와 점 3개. 색은 모두 #5A6C7E 5%.
        // 위쪽(뒤쪽) 호는 키트에 가려져 가운데가 끊기고, 아래쪽(앞쪽) 호는 키트 앞을 그대로 지난다.
        // 좌표는 키트 중심(화면 위에서 420 기준)에서의 거리이며 키트와 함께 움직인다.
        Canvas(Modifier.fillMaxSize()) {
            val orbitColor = Color(0xFF5A6C7E).copy(alpha = .05f)
            val strokeWidth = 2.dp.toPx()
            val cx = size.width / 2f
            val cy = size.height / 2f
            // (바깥 폭, 바깥 높이, 중심 y 오프셋, 끊기는 구간 절반 폭) — 단위 dp
            listOf(
                floatArrayOf(210f, 73.96f, -87f, 50f),
                floatArrayOf(242f, 85.23f, 1.6f, 57f),
                floatArrayOf(222f, 78.19f, 95.6f, 52f),
            ).forEach { (w, h, dy, gap) ->
                val rx = (w / 2f - 1f).dp.toPx()
                val ry = (h / 2f - 1f).dp.toPx()
                val top = Offset(cx - rx, cy + dy.dp.toPx() - ry)
                val oval = androidx.compose.ui.geometry.Size(rx * 2f, ry * 2f)
                val stroke = Stroke(width = strokeWidth)
                val edge = Math.toDegrees(kotlin.math.acos((gap.dp.toPx() / rx).toDouble())).toFloat()
                drawArc(orbitColor, 0f, 180f, false, top, oval, style = stroke)
                drawArc(orbitColor, 180f, edge, false, top, oval, style = stroke)
                drawArc(orbitColor, 360f - edge, edge, false, top, oval, style = stroke)
            }
            listOf(79f to -63f, -76f to 32f, -71f to 124f).forEach { (dx, dy) ->
                drawCircle(orbitColor, radius = 8.dp.toPx(), center = Offset(cx + dx.dp.toPx(), cy + dy.dp.toPx()))
            }
        }
    }
}

@Composable
private fun ScanHeader(onClose: () -> Unit) {
    // 시안: 헤더 높이 64, 제목 Pretendard Bold 18(#0D0D0D), 닫기 버튼 40x40.
    Box(Modifier.fillMaxWidth().height(64.dp)) {
        Text(
            text = stringResource(R.string.scan_header_title),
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

@Composable
private fun ScanActions(
    enabled: Boolean,
    onCancel: () -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val continueColor by animateColorAsState(
        targetValue = if (enabled) Color.Black else Color(0xFFA5A5A5),
        label = "continue_color",
    )
    // 시안: 버튼 높이 56, 취소 100 · 간격 12 · 나머지는 분석 시작 버튼. 글자 Button 1: Pretendard Bold 16.
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .height(56.dp)
                .width(100.dp)
                .figmaShadow(RoundedCornerShape(28.dp))
                .clip(RoundedCornerShape(28.dp))
                .background(Color.White.copy(alpha = .82f))
                .clickable(onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.scan_cancel_button), color = ScanInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Box(
            modifier = Modifier
                .height(56.dp)
                .weight(1f)
                .then(if (enabled) Modifier.blackButtonShadow(RoundedCornerShape(28.dp)) else Modifier)
                .clip(RoundedCornerShape(28.dp))
                .background(continueColor)
                .clickable(enabled = enabled, onClick = onContinue),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.scan_continue_button),
                color = if (enabled) Color.White else Color.White.copy(alpha = .38f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
