package com.cosmasbio.mark1.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.model.ExamHistoryQuery
import com.cosmasbio.mark1.model.ExamHistoryRow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DiagnosisMgmtTop = Color(0xFFE8EEF2) // 홈 배경 bg-3
private val DiagnosisMgmtBottom = Color(0xFFBBC5CC) // 홈 배경 bg-4
private val DiagnosisMgmtInk = Color(0xFF16181A)
private val DiagnosisMgmtSubText = Color(0xFF868D93)

@Composable
fun DiagnosisManagementScreen(
    loadHistory: ExamHistoryLoader,
    onMenuClick: () -> Unit,
    onNotificationClick: () -> Unit,
    onCreateClick: () -> Unit,
    onItemClick: (ExamHistoryRow) -> Unit,
    onMoreClick: (ExamHistoryRow) -> Unit,
    onHomeClick: () -> Unit,
    onDocumentClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 홈 화면과 동일한 비율로 하단 내비게이션 크기를 맞추기 위한 값 (디자인 기준 360dp).
    val scale = com.cosmasbio.mark1.ui.theme.DESIGN_WIDTH_DP / 360f
    val navigationBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val listState = rememberLazyListState()
    val history = rememberExamHistory(ExamHistoryQuery(), listState, loadHistory)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(DiagnosisMgmtTop, DiagnosisMgmtBottom)))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
        DiagnosisManagementHeader(onMenuClick = onMenuClick, onNotificationClick = onNotificationClick)

        if (history == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (history.rows.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(start = 28.dp, end = 28.dp, bottom = 118.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stringResource(R.string.diag_mgmt_empty_message),
                    textAlign = TextAlign.Center,
                    color = DiagnosisMgmtInk,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 22.sp,
                )

                Spacer(Modifier.height(28.dp))
                Image(
                    painter = painterResource(R.drawable.empty_graphic),
                    contentDescription = null,
                    modifier = Modifier.size(96.dp),
                )
                Spacer(Modifier.height(28.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .blackButtonShadow(CircleShape)
                        .clip(CircleShape)
                        .background(Color.Black)
                        .clickable(onClick = onCreateClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.diag_mgmt_create_button),
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        } else {
            Box(modifier = Modifier.weight(1f)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, top = 18.dp, end = 16.dp, bottom = 128.dp),
                ) {
                    items(history.rows, key = { (if (it.readingRevision == null) "legacy/" else "reader/") + it.captureId }) { row ->
                        DiagnosisManagementCard(row = row, onClick = { onItemClick(row) }, onMoreClick = { onMoreClick(row) })
                        Spacer(Modifier.height(14.dp))
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        // Figma 댓글(#133): + 버튼 아래 끝이 하단 내비게이션 윗면에서 24 위. 내비게이션 윗면은 화면 아래에서 32+72.
                        .padding(end = 20.dp, bottom = (32.dp - navigationBarInset).coerceAtLeast(0.dp) + 72.dp + 24.dp)
                        .size(56.dp)
                        .blackButtonShadow(CircleShape)
                        .clip(CircleShape)
                        .background(Color.Black)
                        .clickable(onClick = onCreateClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.diag_mgmt_add_content_description),
                        tint = Color.White,
                        modifier = Modifier.size(36.dp),
                    )
                }
            }
        }

        }

        // 하단 내비게이션은 카드 목록 위에 떠 있고, 카드는 화면 맨 아래까지 이어져 내비게이션 뒤로 스크롤된다.
        FloatingBottomNavigation(
            selected = BottomNavKey.Checklist,
            onHomeClick = onHomeClick,
            onChecklistClick = {},
            onDocumentClick = onDocumentClick,
            onSettingsClick = onSettingsClick,
        )
    }
}

@Composable
private fun DiagnosisManagementHeader(onMenuClick: () -> Unit, onNotificationClick: () -> Unit) {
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
            text = stringResource(R.string.diag_mgmt_header_title),
            modifier = Modifier.align(Alignment.Center),
            color = DiagnosisMgmtInk,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun DiagnosisManagementCard(row: ExamHistoryRow, onClick: () -> Unit, onMoreClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Figma 카드: 모서리 20, 흰색 80%→40% 그라데이션, 그림자 X0 Y4 블러 8 검정 8%.
            .figmaCardBackground(20.dp)
            .clickable(onClick = onClick)
            // iOS 와 같은 카드 안쪽 여백 16.
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = formatCardDate(row.capturedAt), color = DiagnosisMgmtSubText, fontSize = 15.sp)
                    if (row.localDate() == LocalDate.now()) {
                        Spacer(Modifier.size(7.dp))
                        Box(
                            modifier = Modifier
                                .size(15.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF5B65)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "N",
                                color = Color.White,
                                fontSize = 9.sp,
                                lineHeight = 9.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                style = LocalTextStyle.current.copy(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    lineHeightStyle = LineHeightStyle(
                                        alignment = LineHeightStyle.Alignment.Center,
                                        trim = LineHeightStyle.Trim.Both,
                                    ),
                                ),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(9.dp))
                Text(
                    text = row.personName.ifBlank { stringResource(R.string.diag_mgmt_no_name) },
                    color = Color(0xFF151719),
                    fontSize = 24.sp,
                    lineHeight = 29.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (row.readingRevision == null) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = .92f))
                        .clickable(onClick = onMoreClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = stringResource(R.string.diag_mgmt_more_content_description),
                        tint = Color.Black,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(13.dp))
        if (row.readingRevision != null) {
            ReadingHistorySummary(row)
            return@Column
        }
        DiagnosisManagementDetailRow(label = stringResource(R.string.diag_mgmt_type_label), value = row.diagnosisType.ifBlank { "-" })
        Spacer(Modifier.height(8.dp))
        DiagnosisManagementDetailRow(label = stringResource(R.string.diag_mgmt_items_label), value = row.diagnosisItems.ifBlank { "-" })
    }
}

@Composable
private fun DiagnosisManagementDetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = DiagnosisMgmtInk, fontSize = 14.sp)
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            color = DiagnosisMgmtSubText,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
        )
    }
}

private fun ExamHistoryRow.localDate(): LocalDate =
    Instant.ofEpochMilli(capturedAt).atZone(ZoneId.systemDefault()).toLocalDate()

private fun formatCardDate(capturedAt: Long): String =
    Instant.ofEpochMilli(capturedAt).atZone(ZoneId.systemDefault()).toLocalDate()
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ENGLISH))
