package com.cosmasbio.mark1.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R

private val ReaderSettingsTop = Color(0xFFE8EEF2) // 홈 배경 bg-3
private val ReaderSettingsBottom = Color(0xFFBBC5CC) // 홈 배경 bg-4
private val ReaderSettingsInk = Color(0xFF16181A)
private val ReaderSettingsSubText = Color(0xFF868D93)
private val ReaderSettingsDanger = Color(0xFFE53935)

@Composable
fun ReaderSettingsScreen(
    onBack: () -> Unit,
    onOpenReaderName: () -> Unit,
    onOpenReaderInfo: () -> Unit,
    onDeleteConfirmed: () -> Unit,
    readerName: String = "Cosma",
    modifier: Modifier = Modifier,
) {
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(ReaderSettingsTop, ReaderSettingsBottom)))
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            ReaderSettingsHeader(onBack = onBack)

            // Figma "7.1.3 리더기 관리 > 설정": 카드는 헤더 바로 아래, 값은 FigmaListCard 와 같다.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(Modifier.height(4.dp))

                FigmaListCard {
                    FigmaCaptionRow(
                        caption = stringResource(R.string.reader_settings_owner_reader_caption),
                        value = readerName,
                        showChevron = true,
                        onClick = onOpenReaderName,
                    )
                    FigmaSeparator()
                    FigmaCaptionRow(
                        caption = stringResource(R.string.reader_settings_change_network_caption),
                        value = "cosmas001",
                        showChevron = true,
                        onClick = { /* TODO: 네트워크 변경 */ },
                    )
                    FigmaSeparator()
                    FigmaTitleRow(
                        title = stringResource(R.string.reader_settings_reader_info_title),
                        onClick = onOpenReaderInfo,
                    )
                    FigmaSeparator()
                    FigmaTitleRow(
                        title = stringResource(R.string.reader_settings_delete_device_title),
                        style = FigmaTitleRowStyle.Danger,
                        onClick = { showDeleteConfirm = true },
                    )
                }

                Spacer(Modifier.height(40.dp))
            }
        }

        if (showDeleteConfirm) {
            DeleteDeviceDialog(
                onCancel = { showDeleteConfirm = false },
                onConfirm = {
                    showDeleteConfirm = false
                    onDeleteConfirmed()
                },
            )
        }
    }
}

@Composable
private fun DeleteDeviceDialog(onCancel: () -> Unit, onConfirm: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onCancel,
            ),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .padding(top = 210.dp, start = 16.dp, end = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                )
                .padding(20.dp),
        ) {
            Text(text = "COSMAS", color = ReaderSettingsInk, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.reader_settings_delete_confirm_message),
                color = ReaderSettingsSubText,
                fontSize = 15.sp,
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFFEDEFF2))
                        .clickable(onClick = onCancel)
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                ) {
                    Text(text = stringResource(R.string.reader_settings_cancel), color = ReaderSettingsInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(ReaderSettingsDanger)
                        .clickable(onClick = onConfirm)
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                ) {
                    Text(text = stringResource(R.string.reader_settings_delete), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ReaderSettingsHeader(onBack: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 12.dp),
    ) {
        ReaderSettingsCircleButton(Modifier.align(Alignment.CenterStart), onClick = onBack) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = stringResource(R.string.reader_settings_back),
                tint = ReaderSettingsInk,
                modifier = Modifier.size(26.dp),
            )
        }

        Text(
            text = stringResource(R.string.reader_settings_header_title),
            modifier = Modifier.align(Alignment.Center),
            color = ReaderSettingsInk,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ReaderSettingsCircleButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    // Figma 원형 버튼(Ellipse 242) 40x40 반투명 원.
    FigmaCircleButton(onClick = onClick, modifier = modifier, content = content)
}

