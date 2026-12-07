package com.cosmasbio.mark1.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R

private val MenuTop = Color(0xFFE8EEF2) // 홈 배경 bg-3
private val MenuBottom = Color(0xFFBBC5CC) // 홈 배경 bg-4
private val MenuInk = Color(0xFF16181A)
private val MenuLinkBlue = Color(0xFF2563EB)
private val MenuToggleOn = Color(0xFF2F6BE8)

@Composable
fun MenuScreen(
    onBack: () -> Unit,
    onNotifications: () -> Unit,
    onLogout: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    // 아직 저장소와 연결되지 않은 화면 전용 상태.
    var saveHistory by rememberSaveable { mutableStateOf(true) }

    val openAdminConsole = rememberOpenAdminConsole()

    // 홈 화면과 같은 비율로 상단 버튼 크기·여백을 맞추기 위한 값 (디자인 기준 360dp).
    val scale = com.cosmasbio.mark1.ui.theme.DESIGN_WIDTH_DP / 360f

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(MenuTop, MenuBottom)))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        MenuHeader(onBack = onBack, onNotifications = onNotifications, scale = scale)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // Figma "메뉴_로그인": 묶음 사이 28, 제목과 카드 사이 8, 카드·행·구분선은 FigmaListCard 값.
            Spacer(Modifier.height(6.dp))
            FigmaSectionTitle(stringResource(R.string.menu_section_app))
            FigmaListCard {
                MenuToggleRow(
                    title = stringResource(R.string.menu_save_diagnosis_history),
                    checked = saveHistory,
                    onCheckedChange = { saveHistory = it },
                )
                FigmaSeparator()
                FigmaMenuRow(stringResource(R.string.menu_notification_settings), onClick = onNotifications)
                FigmaSeparator()
                FigmaMenuRow(stringResource(R.string.menu_change_language)) { /* TODO: 언어 선택 */ }
            }

            Spacer(Modifier.height(28.dp))
            FigmaSectionTitle(stringResource(R.string.menu_section_help))
            FigmaListCard {
                FigmaMenuRow(stringResource(R.string.menu_app_info)) { /* TODO: 앱 정보 */ }
                FigmaSeparator()
                FigmaMenuRow(stringResource(R.string.menu_customer_support)) { /* TODO: 고객지원 */ }
                FigmaSeparator()
                FigmaMenuRow(stringResource(R.string.menu_service_guide)) { /* TODO: 서비스 안내 */ }
            }

            if (onLogout != null) {
                // 서버 로그아웃과 저장된 서버 토큰 삭제. 전송 대기 중인 검사 원본은 지우지 않는다.
                Spacer(Modifier.height(28.dp))
                FigmaListCard {
                    FigmaMenuRow(stringResource(R.string.menu_logout), onClick = onLogout)
                }
            }

            Spacer(Modifier.height(40.dp))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 26.dp)
                .clickable(onClick = openAdminConsole),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.menu_view_in_admin_console),
                color = MenuLinkBlue,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.OpenInNew,
                contentDescription = null,
                tint = MenuLinkBlue,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun MenuHeader(onBack: () -> Unit, onNotifications: () -> Unit, scale: Float = 1f) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // 홈 화면 TopActions와 동일하게 고정 높이 대신 여백으로만 크기를 정해서
            // 버튼의 화면상 위치가 홈과 똑같아지게 한다.
            .padding(horizontal = 18.dp * scale, vertical = 18.dp * scale),
    ) {
        // 홈 화면 상단 버튼과 동일한 크기·디자인을 쓰기 위해 GlassCircleIconButton을 그대로 재사용한다.
        GlassCircleIconButton(
            modifier = Modifier.align(Alignment.CenterStart),
            onClick = onBack,
            icon = Icons.Rounded.ChevronLeft,
            iconTint = MenuInk,
            contentDescription = stringResource(R.string.menu_back_content_description),
            size = 40.dp * scale,
        )

        Text(
            text = stringResource(R.string.menu_title),
            modifier = Modifier.align(Alignment.Center),
            color = MenuInk,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
        )

        // 홈 화면과 동일한 알림 아이콘(drawable)을 그대로 사용한다.
        GlassCircleIconButton(
            modifier = Modifier.align(Alignment.CenterEnd),
            onClick = onNotifications,
            iconRes = R.drawable.ic_notification,
            contentDescription = stringResource(R.string.menu_notifications_content_description),
            size = 40.dp * scale,
        )
    }
}

/** Figma 토글 행: 높이 48, 좌우 16, 글자 16 Regular #17191A. */
@Composable
private fun MenuToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            color = FigmaRowText,
            fontSize = 16.sp,
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MenuToggleOn,
                checkedBorderColor = MenuToggleOn,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFFD6DBE0),
                uncheckedBorderColor = Color(0xFFD6DBE0),
            ),
        )
    }
}
