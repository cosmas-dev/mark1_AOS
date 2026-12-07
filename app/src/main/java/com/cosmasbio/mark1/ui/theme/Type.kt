package com.cosmasbio.mark1.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R

/**
 * 앱 전체 글꼴(Pretendard). Figma 시안과 같은 글꼴이다.
 * `fontWeight` 를 지정한 Text 는 아래 굵기 중 가장 가까운 것으로 그려진다.
 */
val PretendardFamily = FontFamily(
    Font(R.font.pretendard_light, FontWeight.Light),
    Font(R.font.pretendard_regular, FontWeight.Normal),
    Font(R.font.pretendard_medium, FontWeight.Medium),
    Font(R.font.pretendard_semibold, FontWeight.SemiBold),
    Font(R.font.pretendard_bold, FontWeight.Bold),
    Font(R.font.pretendard_extrabold, FontWeight.ExtraBold),
)

// MaterialTheme 이 모든 Text 의 기본 스타일로 bodyLarge 를 쓰므로, 여기서 글꼴을 지정하면 앱 전체에 적용된다.
// 자간은 Figma 기준 0 이다. 줄 높이는 화면마다 시안 값을 따로 지정한다.
val Typography = Typography(
    bodyLarge = TextStyle(
        fontFamily = PretendardFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        letterSpacing = 0.sp,
    )
)
