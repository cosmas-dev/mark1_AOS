package com.cosmasbio.mark1.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/** Figma 시안(리더기 시연_영문)의 화면 폭(px). 코드의 dp/sp 값은 이 폭 기준의 시안 값과 같다. */
const val DESIGN_WIDTH_DP = 412f

/**
 * 화면 폭이 어떤 기기든 앱 안에서는 폭이 [DESIGN_WIDTH_DP]dp 인 것처럼 그린다.
 * 모든 dp/sp 가 같은 비율로 커지거나 줄어들어, 기기가 달라도 시안과 같은 모양(글자 크기·줄바꿈·간격)이 된다.
 * 글자 크기 접근성 설정(fontScale)은 그대로 유지한다.
 */
@Composable
fun DesignScale(content: @Composable () -> Unit) {
    val base = LocalDensity.current
    val widthDp = LocalConfiguration.current.screenWidthDp
    val scale = widthDp / DESIGN_WIDTH_DP
    CompositionLocalProvider(
        LocalDensity provides Density(density = base.density * scale, fontScale = base.fontScale),
        content = content,
    )
}
