package com.cosmasbio.mark1.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/*
 * iOS 시스템 UI(UIAlertController 알럿, UIMenu 컨텍스트 메뉴) 모양의 공용 팝업.
 * iOS 앱(`alertSpec`, `Menu`)과 같은 값: 알럿 폭 270 / 모서리 14 / 버튼 높이 44, 메뉴 행 높이 44 / 모서리 14.
 */

private val IosBlue = Color(0xFF007AFF)
private val IosRed = Color(0xFFFF3B30)
private val IosLabel = Color(0xFF000000)
private val IosSeparator = Color(0x4D3C3C43)
private val IosPopupBackground = Color(0xFFF7F7F7)
private val IosPressed = Color(0x1F000000)

/**
 * iOS 알럿. 제목·본문은 가운데 정렬, 아래에 가로로 나란한 버튼 두 개(취소 = 굵은 파랑, 삭제 = 빨강).
 * [cancelText] 가 null 이면 확인 버튼 하나만 보인다.
 */
@Composable
fun IosAlertDialog(
    title: String?,
    message: String,
    confirmText: String,
    cancelText: String?,
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // iOS 알럿 뒤 어두운 막: 검정 40%.
        (LocalView.current.parent as? DialogWindowProvider)?.window?.setDimAmount(0.4f)

        // iOS 알럿이 나타날 때: 1.1배에서 1배로 줄어들며 페이드 인.
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val progress by animateFloatAsState(
            targetValue = if (shown) 1f else 0f,
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            label = "iosAlertIn",
        )

        Column(
            modifier = Modifier
                .width(270.dp)
                .graphicsLayer {
                    val scale = 1.1f - 0.1f * progress
                    scaleX = scale
                    scaleY = scale
                    alpha = progress
                }
                .clip(RoundedCornerShape(14.dp))
                .background(IosPopupBackground),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (!title.isNullOrEmpty()) {
                    Text(
                        text = title,
                        color = IosLabel,
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                }
                Text(
                    text = message,
                    color = IosLabel,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = if (title.isNullOrEmpty()) 0.dp else 4.dp),
                )
            }
            HairlineHorizontal()
            Row(modifier = Modifier.fillMaxWidth().height(44.dp)) {
                if (cancelText != null) {
                    IosAlertButton(
                        text = cancelText,
                        color = IosBlue,
                        weight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                        onClick = onDismiss,
                    )
                    Box(modifier = Modifier.width(0.5.dp).height(44.dp).background(IosSeparator))
                }
                IosAlertButton(
                    text = confirmText,
                    color = if (destructive) IosRed else IosBlue,
                    weight = if (cancelText == null) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.weight(1f),
                    onClick = onConfirm,
                )
            }
        }
    }
}

@Composable
private fun IosAlertButton(
    text: String,
    color: Color,
    weight: FontWeight,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = modifier
            .height(44.dp)
            .background(if (pressed) IosPressed else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = color, fontSize = 17.sp, fontWeight = weight)
    }
}

/**
 * iOS 컨텍스트 메뉴. 둥근 밝은 패널에 행 높이 44, 행마다 얇은 구분선, 항목 오른쪽에 아이콘.
 * [anchorWidth] 는 메뉴를 여는 버튼의 폭이다. 주면 메뉴 오른쪽 끝이 버튼 오른쪽 끝에 맞는다(iOS 와 같음).
 */
@Composable
fun IosDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    anchorWidth: Dp = 0.dp,
    menuWidth: Dp = 220.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = Modifier.width(menuWidth),
        offset = DpOffset(x = anchorWidth - menuWidth, y = 6.dp),
        shape = RoundedCornerShape(14.dp),
        containerColor = IosPopupBackground,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(0.5.dp, Color(0x1F000000)),
        content = content,
    )
}

/** [IosDropdownMenu] 의 한 행. [showDivider] 는 위쪽 구분선. */
@Composable
fun IosMenuItem(
    text: String,
    icon: ImageVector? = null,
    destructive: Boolean = false,
    showDivider: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (destructive) IosRed else IosLabel
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Column {
        if (showDivider) HairlineHorizontal()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .background(if (pressed) IosPressed else Color.Transparent)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = text, color = tint, fontSize = 17.sp, modifier = Modifier.weight(1f))
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.width(20.dp).height(20.dp))
            }
        }
    }
}

@Composable
private fun HairlineHorizontal() {
    Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(IosSeparator))
}
