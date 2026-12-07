package com.cosmasbio.mark1.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Figma "Menu List" 목록 카드(메뉴, 제품 > Reader·Kits, 키트 정보, 리더 설정)에서 잰 값.
 *
 * - 카드: 폭 380(화면 좌우 16), 모서리 20, 안쪽 여백 8, 흰색 80%→40% 가로 그라데이션, 그림자 X0 Y4 블러 8 검정 8%.
 * - 행: 폭 364. 한 줄 행은 높이 48·좌우 16, 두 줄 행은 위아래 8·좌우 16(값이 한 줄이면 높이 64).
 * - 구분선: 폭 364(행 폭 그대로), 높이 1, #C8C7CC.
 *   행과 구분선이 카드 안쪽 여백 8 안에 놓여서 구분선이 카드 왼쪽·오른쪽 끝에서 똑같이 8 떨어진다.
 * - 글자: 한 줄 행 16 Regular #17191A, 굵은 행 16 Bold, 캡션 14 Regular #757B80(줄 20), 값 16 Bold #17191A(줄 24).
 * - 화살표: 24 칸 안에 7.59x13.06, #464A4D.
 */

internal val FigmaRowText = Color(0xFF17191A)
internal val FigmaRowSubText = Color(0xFF757B80)
internal val FigmaChevronColor = Color(0xFF464A4D)
internal val FigmaSeparatorColor = Color(0xFFC8C7CC)
internal val FigmaSectionTitleColor = Color(0xFF717679)
internal val FigmaLinkColor = Color(0xFF406EC9)
internal val FigmaDangerColor = Color(0xFFE1322E)

/** Figma 카드 배경: 모서리 20, 흰색 80%→40% 그라데이션, 그림자 X0 Y4 블러 8 검정 8%. */
internal fun Modifier.figmaCardBackground(cornerRadius: Dp = 20.dp): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    return this
        .figmaShadow(shape)
        .clip(shape)
        .background(FigmaGlassBrush)
}

/** Figma 목록 카드. 안쪽 여백 8 안에 폭 364 행과 구분선을 넣는다. */
@Composable
internal fun FigmaListCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .figmaCardBackground()
            .padding(8.dp),
        content = content,
    )
}

/** Figma "Separator": 행 폭 그대로, 높이 1, #C8C7CC. */
@Composable
internal fun FigmaSeparator() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(FigmaSeparatorColor),
    )
}

/** Figma 목록 제목("App", "Help", "Kit Usage History"): 14 Regular, 줄 20, #717679, 카드와 간격 8. */
@Composable
internal fun FigmaSectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        color = FigmaSectionTitleColor,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
}

/** Figma 화살표: 24 칸 가운데 7.59x13.06, 획 1.5, 끝 둥글게, #464A4D. */
@Composable
internal fun FigmaChevron() {
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(width = 7.59.dp, height = 13.06.dp)) {
            val w = 1.5.dp.toPx()
            val a = w / 2f
            val path = Path().apply {
                moveTo(a, a)
                lineTo(size.width - a, size.height / 2f)
                lineTo(a, size.height - a)
            }
            drawPath(path, FigmaChevronColor, style = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Figma "Menu List" 한 줄 행: 높이 48, 좌우 16, 글자 16 Regular #17191A, 오른쪽 화살표. */
@Composable
internal fun FigmaMenuRow(title: String, onClick: () -> Unit = {}) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            color = FigmaRowText,
            fontSize = 16.sp,
            lineHeight = 24.sp,
        )
        Spacer(Modifier.width(8.dp))
        FigmaChevron()
    }
}

enum class FigmaTitleRowStyle { Plain, Link, Danger }

/** Figma 한 줄 굵은 행(Kit Manual, Buy Kit, Delete ...): 높이 48, 좌우 16, 16 Bold. 삭제 행은 화살표가 없다. */
@Composable
internal fun FigmaTitleRow(title: String, style: FigmaTitleRowStyle = FigmaTitleRowStyle.Plain, onClick: () -> Unit = {}) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            color = when (style) {
                FigmaTitleRowStyle.Plain -> FigmaRowText
                FigmaTitleRowStyle.Link -> FigmaLinkColor
                FigmaTitleRowStyle.Danger -> FigmaDangerColor
            },
            fontSize = 16.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Bold,
        )
        if (style != FigmaTitleRowStyle.Danger) {
            Spacer(Modifier.width(8.dp))
            FigmaChevron()
        }
    }
}

/** Figma 두 줄 행: 위아래 8, 좌우 16, 캡션 14 #757B80 / 값 16 Bold #17191A, 간격 4. */
@Composable
internal fun FigmaCaptionRow(
    caption: String,
    value: String,
    showChevron: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = caption, color = FigmaRowSubText, fontSize = 14.sp, lineHeight = 20.sp)
            Spacer(Modifier.height(4.dp))
            Text(text = value, color = FigmaRowText, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
        }
        if (showChevron) {
            Spacer(Modifier.width(8.dp))
            FigmaChevron()
        }
    }
}
