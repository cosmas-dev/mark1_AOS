package com.cosmasbio.mark1.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp

/** Figma 카드·원형 버튼 공통 채우기: 흰색 80% → 40%(가로 그라데이션). */
internal val FigmaGlassBrush: Brush =
    Brush.horizontalGradient(listOf(Color.White.copy(alpha = .8f), Color.White.copy(alpha = .4f)))

/**
 * Figma 그림자: X0 Y4 블러 8 검정 8%.
 *
 * Figma 처럼 도형 바깥에만 그린다("투명한 부분 뒤 그림자" 꺼짐). 그래서 반투명 채우기 아래로
 * 그림자가 비치지 않고, 채우기 투명도와 상관없이 그림자 진하기가 같다.
 */
/** 검정 버튼 전용: 어두운 면 아래에서도 보이도록 Figma 그림자(8%)보다 진하게(35%) 그린다. */
internal fun Modifier.blackButtonShadow(shape: Shape): Modifier = figmaShadow(shape, alpha = .35f)

internal fun Modifier.figmaShadow(shape: Shape, alpha: Float = .08f): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val offsetY = 4.dp.toPx()
    // Figma 블러 8 = 가우스 시그마 4.
    val sigma = 4.dp.toPx()
    clipPath(path, ClipOp.Difference) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.BLACK
                // Skia: sigma = radius * 0.57735 + 0.5
                setShadowLayer(
                    ((sigma - .5f) / .57735f).coerceAtLeast(1f), 0f, offsetY,
                    Color.Black.copy(alpha = alpha).toArgb(),
                )
            }
            drawIntoCanvas { it.nativeCanvas.drawPath(path.asAndroidPath(), paint) }
        } else {
            // 하드웨어 가속에서 그림자 레이어를 못 쓰는 기기: 겹친 도형으로 흐림을 흉내 낸다.
            val steps = 16
            val blur = 2f * sigma
            for (i in 1..steps) {
                val grow = -blur + 2f * blur * i / steps
                val o = shape.createOutline(
                    Size(size.width + 2 * grow, size.height + 2 * grow), layoutDirection, this,
                )
                translate(-grow, -grow + offsetY) {
                    drawOutline(o, Color.Black.copy(alpha = alpha / steps))
                }
            }
        }
    }
}

/** Figma 원형 버튼 배경(Ellipse 242): 흰색 80%→40% 그라데이션, 그림자 X0 Y4 블러 8 검정 8%. */
internal fun Modifier.figmaCircleBackground(): Modifier = this
    .figmaShadow(CircleShape)
    .clip(CircleShape)
    .background(FigmaGlassBrush)

/**
 * 헤더 원형 버튼(뒤로가기, 공유, 닫기 X). Figma 원형 버튼(Ellipse 242) 값을 그대로 쓴다.
 * 40x40, 흰색 80%→40% 반투명 그라데이션, 그림자 X0 Y4 블러 8 검정 8%. 아이콘 색은 #0D0D0D.
 */
@Composable
internal fun FigmaCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .size(size)
            .figmaCircleBackground()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

internal val FigmaIconInk = Color(0xFF0D0D0D)

/** 시안 close 아이콘: 14x14 박스, 획 2, 끝 둥글게, #0D0D0D. */
@Composable
internal fun FigmaCloseIcon(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier.size(14.dp)) {
        val w = 2.dp.toPx()
        val a = 1.dp.toPx()
        val b = size.width - a
        val cap = androidx.compose.ui.graphics.StrokeCap.Round
        drawLine(FigmaIconInk, Offset(a, a), Offset(b, b), w, cap)
        drawLine(FigmaIconInk, Offset(b, a), Offset(a, b), w, cap)
    }
}

/** 시안 chevron-left 아이콘: 가로 8 x 세로 14, 획 2, 끝 둥글게, #0D0D0D. */
@Composable
internal fun FigmaBackIcon(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier.size(width = 8.dp, height = 14.dp)) {
        val w = 2.dp.toPx()
        val a = 1.dp.toPx()
        val path = Path().apply {
            moveTo(size.width - a, a)
            lineTo(a, size.height / 2f)
            lineTo(size.width - a, size.height - a)
        }
        drawPath(
            path, FigmaIconInk,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = w,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round,
            ),
        )
    }
}
