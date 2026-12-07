package com.cosmasbio.mark1.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R

private val KitDetailsTop = Color(0xFFE8EEF2) // 홈 배경 bg-3
private val KitDetailsBottom = Color(0xFFBBC5CC) // 홈 배경 bg-4
private val KitDetailsInk = Color(0xFF16181A)

@Composable
fun KitDetailsScreen(
    onBack: () -> Unit,
    onKitManual: () -> Unit = {},
    onBuyKit: () -> Unit = {},
    onDeleteKitHistory: () -> Unit = {},
    testDate: String = "Jan 1, 2025, 4:55 PM",
    kitModel: String = "COSMAS KIT 001",
    kitName: String = "Cosmas",
    detectedConditions: String = "COVID-19, Influenza A, Influenza B, RSV, and Flu Panel (5 Targets)",
    category: String = "Multiplex Rapid Infectious Disease Test",
    manufacturingDate: String = "Jan 1, 2025",
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(KitDetailsTop, KitDetailsBottom)))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        KitDetailsHeader(onBack = onBack)

        // Figma "7.2.2.1 키트 정보": 날짜 14 Regular #464A4D, 헤더 아래 14, 카드 위 18.
        Text(
            text = testDate,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp, bottom = 18.dp),
            color = Color(0xFF464A4D),
            fontSize = 14.sp,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // 행·구분선은 카드 안쪽 여백 8 안에 있어 구분선이 카드 양쪽에서 똑같이 8 떨어진다.
            FigmaListCard {
                FigmaCaptionRow(caption = stringResource(R.string.kit_details_caption_model), value = kitModel)
                FigmaSeparator()
                FigmaCaptionRow(caption = stringResource(R.string.kit_details_caption_name), value = kitName, showChevron = true)
                FigmaSeparator()
                FigmaCaptionRow(
                    caption = stringResource(R.string.kit_details_caption_detected_conditions),
                    value = detectedConditions,
                )
                FigmaSeparator()
                FigmaCaptionRow(caption = stringResource(R.string.kit_details_caption_category), value = category)
                FigmaSeparator()
                FigmaCaptionRow(
                    caption = stringResource(R.string.kit_details_caption_manufacturing_date),
                    value = manufacturingDate,
                )
                FigmaSeparator()
                FigmaTitleRow(title = stringResource(R.string.kit_details_row_kit_manual), onClick = onKitManual)
                FigmaSeparator()
                FigmaTitleRow(title = stringResource(R.string.kit_details_row_buy_kit), style = FigmaTitleRowStyle.Link, onClick = onBuyKit)
                FigmaSeparator()
                FigmaTitleRow(
                    title = stringResource(R.string.kit_details_row_delete_kit_history),
                    style = FigmaTitleRowStyle.Danger,
                    onClick = onDeleteKitHistory,
                )
            }

            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun KitDetailsHeader(onBack: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 12.dp),
    ) {
        FigmaCircleButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.CenterStart),
            size = 40.dp,
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = stringResource(R.string.kit_details_cd_back),
                tint = KitDetailsInk,
                modifier = Modifier.size(26.dp),
            )
        }

        Text(
            text = stringResource(R.string.kit_details_header_title),
            modifier = Modifier.align(Alignment.Center),
            color = KitDetailsInk,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

