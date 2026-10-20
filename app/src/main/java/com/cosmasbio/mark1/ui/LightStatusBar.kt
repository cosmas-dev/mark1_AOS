package com.cosmasbio.mark1.ui

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * 이 컴포저블이 화면에 있는 동안 상태바의 시계·아이콘을 어두운 색으로 바꾼다.
 * 밝은 배경 위에서 흰 글자가 안 보이는 문제를 막고, 화면을 떠나면 원래 값으로 되돌린다.
 */
@Composable
fun LightStatusBarEffect() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        if (window == null) return@DisposableEffect onDispose { }
        val controller = WindowCompat.getInsetsController(window, view)
        val previous = controller.isAppearanceLightStatusBars
        controller.isAppearanceLightStatusBars = true
        onDispose { controller.isAppearanceLightStatusBars = previous }
    }
}
