package com.cosmasbio.mark1.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R

private val ProductsTop = Color(0xFFE8EEF2) // 홈 배경 bg-3
private val ProductsBottom = Color(0xFFBBC5CC) // 홈 배경 bg-4
private val ProductsInk = Color(0xFF16181A)
private val ProductsSubText = Color(0xFF868D93)
private val ProductsTabTrack = Color(0xFFE3E7EB)
private val ProductsLinkBlue = Color(0xFF2563EB)

private enum class ProductsTab { Reader, Kits }

@Composable
fun ProductsScreen(
    onMenuClick: () -> Unit,
    onNotificationClick: () -> Unit,
    onBackToHome: () -> Unit,
    onOpenReaderSettings: () -> Unit,
    onAddNewReader: () -> Unit,
    onOpenKitDetails: () -> Unit,
    onOpenDiagnosisReport: () -> Unit,
    onOpenDiagnosisManagement: () -> Unit,
    readerName: String,
    isReaderRegistered: Boolean,
    modifier: Modifier = Modifier,
) {
    var selectedTab by rememberSaveable { mutableStateOf(ProductsTab.Reader) }

    // 홈 화면과 동일한 비율로 하단 내비게이션 크기를 맞추기 위한 값 (디자인 기준 360dp).
    val scale = com.cosmasbio.mark1.ui.theme.DESIGN_WIDTH_DP / 360f

    // 하단 내비게이션은 카드 목록 위에 떠 있다(Figma 댓글 "짤리네여": 카드가 내비 위에서 딱 잘리지 않고 뒤로 이어진다).
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ProductsTop, ProductsBottom)))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
      Column(Modifier.fillMaxSize()) {
        ProductsHeader(onMenuClick = onMenuClick, onNotificationClick = onNotificationClick)

        Spacer(Modifier.height(10.dp))

        ProductsTabSwitcher(
            selected = selectedTab,
            onSelect = { selectedTab = it },
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(18.dp))

            when (selectedTab) {
                ProductsTab.Reader -> {
                    if (isReaderRegistered) {
                        ReaderCard(name = readerName, onOpenReaderSettings = onOpenReaderSettings)
                    } else {
                        RegisterReaderCard(onAddNew = onAddNewReader)
                    }
                    // Figma: 카드 사이 간격 16.
                    Spacer(Modifier.height(16.dp))
                    ReaderLinksCard()
                }
                ProductsTab.Kits -> {
                    KitCard(onClick = onOpenKitDetails)
                    // Figma: 카드 사이 간격 16, 목록 제목과 카드 사이 8.
                    Spacer(Modifier.height(16.dp))
                    FigmaSectionTitle(stringResource(R.string.products_kit_usage_history_title))
                    KitUsageHistoryCard()
                }
            }

            // 끝까지 스크롤하면 마지막 카드가 내비 위 14 에서 끝난다(14 + 내비 72 + 아래 10).
            Spacer(Modifier.height(14.dp + 72.dp + 10.dp))
        }
      }

        FloatingBottomNavigation(
            selected = BottomNavKey.Settings,
            onHomeClick = onBackToHome,
            onChecklistClick = onOpenDiagnosisManagement,
            onDocumentClick = onOpenDiagnosisReport,
            onSettingsClick = {},
        )
    }
}

@Composable
private fun ProductsHeader(onMenuClick: () -> Unit, onNotificationClick: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth()) {
        // HomeScreen과 완전히 같은 버튼 크기·간격을 쓰기 위해 TopActions를 그대로 재사용한다.
        TopActions(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            onMenuClick = onMenuClick,
            onNotificationClick = onNotificationClick,
        )

        Text(
            text = stringResource(R.string.products_header_title),
            modifier = Modifier.align(Alignment.Center),
            color = ProductsInk,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ProductsCircleButton(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(size)
            .figmaShadow(CircleShape)
            .clip(CircleShape)
            .background(Color.White)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun ProductsTabSwitcher(
    selected: ProductsTab,
    onSelect: (ProductsTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(ProductsTabTrack)
            .padding(4.dp),
    ) {
        ProductsTabItem(
            title = stringResource(R.string.products_tab_reader),
            selected = selected == ProductsTab.Reader,
            modifier = Modifier.weight(1f),
            onClick = { onSelect(ProductsTab.Reader) },
        )
        ProductsTabItem(
            title = stringResource(R.string.products_tab_kits),
            selected = selected == ProductsTab.Kits,
            modifier = Modifier.weight(1f),
            onClick = { onSelect(ProductsTab.Kits) },
        )
    }
}

@Composable
private fun ProductsTabItem(
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            color = if (selected) ProductsInk else ProductsSubText,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun ReaderCard(name: String, onOpenReaderSettings: () -> Unit) {
    val displayName = stringResource(R.string.products_reader_display_name, name)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .figmaCardBackground()
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Image(
                painter = painterResource(R.drawable.device),
                contentDescription = displayName,
                modifier = Modifier.size(64.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = stringResource(R.string.products_reader_model_label), color = ProductsSubText, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = displayName,
                    color = ProductsInk,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            ProductsCircleButton(size = 32.dp, onClick = onOpenReaderSettings) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = stringResource(R.string.products_cd_more),
                    tint = ProductsInk,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        Text(text = stringResource(R.string.products_reader_registration_date_label), color = ProductsSubText, fontSize = 13.sp)
        Spacer(Modifier.height(4.dp))
        Text(text = "Mar 20, 2025  ·  v0.0.0.1", color = ProductsInk, fontSize = 15.sp)

        Spacer(Modifier.height(18.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(CircleShape)
                .background(Color.Black)
                .clickable { /* TODO: 리더 재등록 플로우 */ },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.products_button_re_register),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun RegisterReaderCard(onAddNew: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .figmaCardBackground()
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Image(
                painter = painterResource(R.drawable.device),
                contentDescription = stringResource(R.string.products_register_reader_title),
                modifier = Modifier.size(64.dp),
                alpha = 0.5f,
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.products_register_reader_title),
                    color = ProductsInk,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(ProductsTabTrack)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(text = stringResource(R.string.products_no_device_found), color = ProductsSubText, fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(CircleShape)
                .background(Color.Black)
                .clickable(onClick = onAddNew),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.products_button_add_new),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Figma: 행·구분선이 카드 안쪽 여백 8 안에 있어 구분선이 카드 양쪽에서 똑같이 8 떨어진다. */
@Composable
private fun ReaderLinksCard() {
    FigmaListCard {
        FigmaMenuRow(stringResource(R.string.products_link_guides)) { /* TODO: 가이드 */ }
        FigmaSeparator()
        FigmaMenuRow(stringResource(R.string.products_link_usage_history)) { /* TODO: 사용 기록 */ }
        FigmaSeparator()
        FigmaMenuRow(stringResource(R.string.products_link_firmware_update)) { /* TODO: 펌웨어 업데이트 */ }
    }
}

/*
 * Figma "7.2.1_제품관리_키트 사용내역 > 목록" 키트 카드에서 잰 값(1px = 1dp).
 * - 카드: 폭 380, 모서리 20, 위아래 여백 16. 높이 309 = 16 + 머리 60 + 8 + 키트 정보 209 + 16.
 * - 머리: 좌우 16, 높이 60, 간격 10. 그림 칸 60x60(키트 그림 50x41 가운데), 오른쪽에 글자 블록(높이 44)과 번호 배지(위쪽 맞춤).
 *   시리얼 12 Light #757B80(줄 20), Cosmas 16 Bold #17191A(줄 24), 번호 배지 높이 24·좌우 8·모서리 4·#E8EEF2, 글자 12 Bold #406EC9.
 * - 키트 정보: 좌우 16, 윗선 1 #E8EEF2, 위 여백 8, 묶음 사이 8, 라벨과 값 사이 4.
 *   라벨 16 Regular #757B80, 값 16 Regular #17191A(둘 다 줄 높이 180%).
 * - 진단항목 칩: 높이 20, 좌우 8, 모서리 4, #BBC5CC, 12 Bold #17191A. 칩 줄은 위아래 4.
 */
private val KitDivider = Color(0xFFE8EEF2)
private val KitChipBg = Color(0xFFBBC5CC)

@Composable
private fun KitCard(onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .figmaCardBackground()
            .clickable(onClick = onClick)
            .padding(vertical = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 그림 칸 60x60. 그림 파일은 240 칸 중 200 이 키트라서 60 칸에 그리면 키트가 50 폭이 된다(시안 50x41).
            Image(
                painter = painterResource(R.drawable.kits),
                contentDescription = stringResource(R.string.products_cd_cosmas_kit),
                modifier = Modifier.size(60.dp),
            )
            Row(
                modifier = Modifier.weight(1f).height(44.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.products_kit_serial_label),
                        color = FigmaRowSubText,
                        fontSize = 12.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Light,
                    )
                    Text(
                        text = "Cosmas",
                        color = FigmaRowText,
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Box(
                    modifier = Modifier
                        .height(24.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(KitDivider)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "#43",
                        color = FigmaLinkColor,
                        fontSize = 12.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(KitDivider))
            Spacer(Modifier.height(8.dp))
            KitInfoField(label = stringResource(R.string.products_kit_info_test_date_label), value = "Jan 1, 2025, 4:55 PM")
            Spacer(Modifier.height(8.dp))
            KitInfoField(label = stringResource(R.string.products_kit_info_kit_type_label), value = "5-in-1 Infectious Disease Kit")
            Spacer(Modifier.height(8.dp))

            KitInfoLabel(stringResource(R.string.products_test_items_label))
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    R.string.products_test_item_covid19,
                    R.string.products_test_item_flu_a,
                    R.string.products_test_item_flu_b,
                    R.string.products_test_item_rsv,
                ).forEach { itemRes ->
                    KitItemChip(stringResource(itemRes))
                }
            }
        }
    }
}

@Composable
private fun KitInfoLabel(text: String) {
    Text(text = text, color = FigmaRowSubText, fontSize = 16.sp, lineHeight = 28.8.sp)
}

@Composable
private fun KitInfoField(label: String, value: String) {
    Column {
        KitInfoLabel(label)
        Spacer(Modifier.height(4.dp))
        Text(text = value, color = FigmaRowText, fontSize = 16.sp, lineHeight = 28.8.sp)
    }
}

@Composable
private fun KitItemChip(text: String) {
    Box(
        modifier = Modifier
            .height(20.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(KitChipBg)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = FigmaRowText,
            fontSize = 12.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** Figma 두 줄 행(높이 64): 날짜 14 #757B80 / 제목 16 Bold, 행·구분선은 카드 안쪽 여백 8 안. */
@Composable
private fun KitUsageHistoryCard() {
    val onRowClick = { /* TODO: 검사 상세 */ }
    FigmaListCard {
        FigmaCaptionRow(caption = "Jan 23, 2025, 4:55 PM", value = "5-in-1 Infectious Disease Test", showChevron = true, onClick = onRowClick)
        FigmaSeparator()
        FigmaCaptionRow(caption = "Jan 23, 2025, 4:55 PM", value = "5-Panel Drug Test", showChevron = true, onClick = onRowClick)
        FigmaSeparator()
        FigmaCaptionRow(caption = "Jan 23, 2025, 4:55 PM", value = "5-in-1 Chronic Disease Test", showChevron = true, onClick = onRowClick)
    }
}
