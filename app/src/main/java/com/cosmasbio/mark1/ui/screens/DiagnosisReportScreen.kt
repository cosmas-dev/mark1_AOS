package com.cosmasbio.mark1.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.data.local.SyncStatus
import com.cosmasbio.mark1.model.ExamHistoryQuery
import com.cosmasbio.mark1.model.LegacyTSignal
import com.cosmasbio.mark1.model.legacyTSignal
import com.cosmasbio.mark1.model.ExamHistoryRow
import com.cosmasbio.mark1.model.ExamHistorySearchField
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

private val ReportTop = Color(0xFFE8EEF2) // 홈 배경 bg-3
private val ReportBottom = Color(0xFFBBC5CC) // 홈 배경 bg-4
private val ReportInk = Color(0xFF16181A)
private val ReportSubText = Color(0xFF868D93)
private val ReportTabTrack = Color(0xFFE3E7EB)

private enum class ReportPeriod { Day, Week, Month, Year }

@Composable
private fun reportPeriodLabel(period: ReportPeriod): String = when (period) {
    ReportPeriod.Day -> stringResource(R.string.diag_report_period_day)
    ReportPeriod.Week -> stringResource(R.string.diag_report_period_week)
    ReportPeriod.Month -> stringResource(R.string.diag_report_period_month)
    ReportPeriod.Year -> stringResource(R.string.diag_report_period_year)
}

@Composable
private fun reportSearchFilterLabel(filter: ExamHistorySearchField): String = when (filter) {
    ExamHistorySearchField.All -> stringResource(R.string.diag_report_filter_all)
    ExamHistorySearchField.Name -> stringResource(R.string.diag_report_filter_name)
    ExamHistorySearchField.DiagnosisType -> stringResource(R.string.diag_report_filter_diagnosis_type)
    ExamHistorySearchField.Organization -> stringResource(R.string.diag_report_filter_organization)
}

@Composable
fun DiagnosisReportScreen(
    loadHistory: ExamHistoryLoader,
    latestExamTime: Long?,
    onMenuClick: () -> Unit,
    onAddClick: () -> Unit,
    onItemClick: (ExamHistoryRow) -> Unit,
    onMoreClick: (ExamHistoryRow) -> Unit,
    onHomeClick: () -> Unit,
    onChecklistClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onRetrySync: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // 홈 화면과 동일한 비율로 하단 내비게이션 크기를 맞추기 위한 값 (디자인 기준 360dp).
    val scale = com.cosmasbio.mark1.ui.theme.DESIGN_WIDTH_DP / 360f
    var selectedPeriod by remember { mutableStateOf(ReportPeriod.Day) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var didAutoJumpToLatest by remember { mutableStateOf(false) }
    var isSearchMode by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchFilter by remember { mutableStateOf(ExamHistorySearchField.All) }

    // 검색 모드에서는 기기 뒤로가기로 검색을 닫고 평소 헤더로 돌아간다.
    BackHandler(enabled = isSearchMode) {
        isSearchMode = false
        searchQuery = ""
        searchFilter = ExamHistorySearchField.All
    }

    // 오늘 날짜에 기록이 없는 경우가 많으므로, 데이터가 처음 로드되면
    // 가장 최근 검사가 있는 날짜로 한 번만 자동 이동한다(이후 수동 이동은 그대로 존중).
    LaunchedEffect(latestExamTime) {
        if (!didAutoJumpToLatest && latestExamTime != null) {
            selectedDate = Instant.ofEpochMilli(latestExamTime).atZone(ZoneId.systemDefault()).toLocalDate()
            didAutoJumpToLatest = true
        }
    }

    val query = remember(selectedDate, selectedPeriod, searchQuery, searchFilter) {
        val zone = ZoneId.systemDefault()
        val start = when (selectedPeriod) {
            ReportPeriod.Day -> selectedDate
            ReportPeriod.Week -> selectedDate.with(
                TemporalAdjusters.previousOrSame(WeekFields.of(Locale.getDefault()).firstDayOfWeek),
            )
            ReportPeriod.Month -> selectedDate.withDayOfMonth(1)
            ReportPeriod.Year -> selectedDate.withDayOfYear(1)
        }
        val nextStart = shiftDate(start, selectedPeriod, 1)
        ExamHistoryQuery(
            fromMillis = start.atStartOfDay(zone).toInstant().toEpochMilli(),
            throughMillis = nextStart.atStartOfDay(zone).toInstant().toEpochMilli() - 1,
            searchText = searchQuery.trim(),
            searchField = searchFilter,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ReportTop, ReportBottom)))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
        if (isSearchMode) {
            ReportSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                filter = searchFilter,
                onFilterChange = { searchFilter = it },
            )
        } else {
            ReportHeader(onMenuClick = onMenuClick, onSearchClick = { isSearchMode = true })
        }

        Spacer(Modifier.height(6.dp))

        ReportDateNavigator(
            date = selectedDate,
            onPrev = { selectedDate = shiftDate(selectedDate, selectedPeriod, -1) },
            onNext = { selectedDate = shiftDate(selectedDate, selectedPeriod, 1) },
        )

        Spacer(Modifier.height(14.dp))

        ReportPeriodSwitcher(
            selected = selectedPeriod,
            onSelect = { selectedPeriod = it },
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        key(query) {
            val listState = rememberLazyListState()
            val history = rememberExamHistory(query, listState, loadHistory)
            when {
                history == null -> Box(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                history.rows.isEmpty() -> {
                    val emptyModifier = Modifier.weight(1f).padding(bottom = 118.dp)
                    if (isSearchMode && searchQuery.isNotBlank()) {
                        ReportSearchEmptyState(modifier = emptyModifier, query = searchQuery)
                    } else {
                        ReportEmptyState(modifier = emptyModifier, onAddClick = onAddClick)
                    }
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, top = 18.dp, end = 16.dp, bottom = 128.dp),
                ) {
                    items(history.rows, key = { (if (it.readingRevision == null) "legacy/" else "reader/") + it.captureId }) { row ->
                        ReportCard(
                            row = row,
                            onClick = { onItemClick(row) },
                            onMoreClick = { onMoreClick(row) },
                            onRetrySync = { onRetrySync(row.captureId) },
                        )
                        Spacer(Modifier.height(14.dp))
                    }
                }
            }
        }

        }

        // 하단 내비게이션은 카드 목록 위에 떠 있고, 카드는 화면 맨 아래까지 이어져 내비게이션 뒤로 스크롤된다.
        FloatingBottomNavigation(
            selected = BottomNavKey.Document,
            onHomeClick = onHomeClick,
            onChecklistClick = onChecklistClick,
            onDocumentClick = {},
            onSettingsClick = onSettingsClick,
        )
    }
}

@Composable
private fun ReportHeader(onMenuClick: () -> Unit, onSearchClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 18.dp),
    ) {
        GlassCircleIconButton(
            modifier = Modifier.align(Alignment.CenterStart),
            onClick = onMenuClick,
            iconRes = R.drawable.ic_menu,
            contentDescription = stringResource(R.string.diag_report_menu_content_description),
        )

        Text(
            text = stringResource(R.string.diag_report_header_title),
            modifier = Modifier.align(Alignment.Center),
            color = ReportInk,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )

        GlassCircleIconButton(
            modifier = Modifier.align(Alignment.CenterEnd),
            onClick = onSearchClick,
            icon = Icons.Rounded.Search,
            contentDescription = stringResource(R.string.diag_report_search_content_description),
        )
    }
}

@Composable
private fun ReportSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    filter: ExamHistorySearchField,
    onFilterChange: (ExamHistorySearchField) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    var isFilterMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .height(64.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White)
                    .clickable { isFilterMenuOpen = true }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = reportSearchFilterLabel(filter), color = ReportInk, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = ReportInk,
                    modifier = Modifier.size(18.dp),
                )
            }

            DropdownMenu(
                expanded = isFilterMenuOpen,
                onDismissRequest = { isFilterMenuOpen = false },
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White),
            ) {
                ExamHistorySearchField.entries.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = reportSearchFilterLabel(option),
                                color = ReportInk,
                                fontSize = 14.sp,
                                fontWeight = if (option == filter) FontWeight.Bold else FontWeight.Medium,
                            )
                        },
                        onClick = {
                            onFilterChange(option)
                            isFilterMenuOpen = false
                        },
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .height(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = ReportSubText,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(text = stringResource(R.string.diag_report_search_placeholder), color = ReportSubText, fontSize = 14.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    textStyle = TextStyle(color = ReportInk, fontSize = 14.sp),
                    singleLine = true,
                    cursorBrush = SolidColor(ReportInk),
                )
            }
        }
    }
}

@Composable
private fun ReportSearchEmptyState(modifier: Modifier = Modifier, query: String) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.diag_report_search_empty, query),
            textAlign = TextAlign.Center,
            color = ReportSubText,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun ReportCircleButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .shadow(5.dp, CircleShape)
            .clip(CircleShape)
            .background(Color.White)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun ReportDateNavigator(date: LocalDate, onPrev: () -> Unit, onNext: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.ChevronLeft,
            contentDescription = stringResource(R.string.diag_report_prev_content_description),
            tint = ReportInk,
            modifier = Modifier
                .size(24.dp)
                .clickable(onClick = onPrev),
        )
        Text(
            text = date.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH)),
            color = ReportInk,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
        )
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = stringResource(R.string.diag_report_next_content_description),
            tint = ReportInk,
            modifier = Modifier
                .size(24.dp)
                .clickable(onClick = onNext),
        )
    }
}

@Composable
private fun ReportPeriodSwitcher(
    selected: ReportPeriod,
    onSelect: (ReportPeriod) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(ReportTabTrack)
            .padding(4.dp),
    ) {
        ReportPeriod.entries.forEach { period ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (period == selected) Color.White else Color.Transparent)
                    .clickable { onSelect(period) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = reportPeriodLabel(period),
                    color = if (period == selected) ReportInk else ReportSubText,
                    fontSize = 14.sp,
                    fontWeight = if (period == selected) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun ReportEmptyState(modifier: Modifier = Modifier, onAddClick: () -> Unit) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.diag_report_empty_message),
            textAlign = TextAlign.Center,
            color = ReportInk,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 21.sp,
        )
        Spacer(Modifier.height(24.dp))
        Box(
            modifier = Modifier
                .size(56.dp)
                .blackButtonShadow(CircleShape)
                .clip(CircleShape)
                .background(Color.Black)
                .clickable(onClick = onAddClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.diag_report_add_content_description),
                tint = Color.White,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
private fun ReportCard(row: ExamHistoryRow, onClick: () -> Unit, onMoreClick: () -> Unit, onRetrySync: () -> Unit) {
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
                    Text(text = formatCardDate(row.capturedAt), color = ReportSubText, fontSize = 15.sp)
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
                                text = "N",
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
                    text = row.personName.ifBlank { stringResource(R.string.diag_report_no_name) },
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
                        contentDescription = stringResource(R.string.diag_report_more_content_description),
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
        ReportDetailRow(label = stringResource(R.string.diag_report_type_label), value = row.diagnosisType.ifBlank { "-" })
        Spacer(Modifier.height(8.dp))
        ReportDetailRow(label = stringResource(R.string.diag_report_items_label), value = row.diagnosisItems.ifBlank { "-" })
        Spacer(Modifier.height(8.dp))
        val signalRes = when (row.legacyTSignal()) {
            LegacyTSignal.NO_ANALYSIS -> R.string.history_no_analysis
            LegacyTSignal.UNAVAILABLE -> R.string.history_signal_unavailable
            LegacyTSignal.DETECTED -> R.string.history_signal_detected
            LegacyTSignal.WEAK -> R.string.history_signal_weak
            LegacyTSignal.NOT_DETECTED -> R.string.history_signal_not_detected
        }
        ReportDetailRow(stringResource(R.string.history_t_signal), stringResource(signalRes))
        Spacer(Modifier.height(8.dp))
        SyncStatusRow(row.syncStatus, row.interpretationStatus, onRetry = onRetrySync)
    }
}

/** 서버 전송 상태 한 줄. 서버의 "전송 완료"는 한 묶음 접수 완료이며 판독이나 웹 등록 완료가 아니다. */
@Composable
private fun SyncStatusRow(status: SyncStatus, interpretationStatus: String?, onRetry: () -> Unit) {
    val (labelRes, color) = when (status) {
        SyncStatus.LOCAL, SyncStatus.UPLOAD_PENDING -> R.string.sync_status_pending to ReportSubText
        SyncStatus.UPLOADING -> R.string.sync_status_uploading to ReportSubText
        SyncStatus.FAILED -> R.string.sync_status_retrying to Color(0xFFE08A00)
        SyncStatus.ACTION_REQUIRED -> R.string.sync_status_action_required to Color(0xFFE64E4E)
        SyncStatus.REVIEW_RECEIVED -> R.string.sync_status_review to Color(0xFF3D6BFF)
        SyncStatus.CONFLICT -> R.string.sync_status_conflict to Color(0xFFE64E4E)
        // "전송 완료"는 서버가 한 묶음을 접수했다는 뜻이다. 판독(검사 판정)이 끝났는지는 서버의 판독 상태로 따로 보여준다.
        SyncStatus.SYNCED -> when {
            interpretationStatus == null -> R.string.sync_status_done to Color(0xFF22B455)
            interpretationStatus.equals("uninterpreted", ignoreCase = true) -> R.string.sync_status_done_uninterpreted to Color(0xFF22B455)
            else -> R.string.sync_status_done_interpreted to Color(0xFF22B455)
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.sync_status_label), color = ReportInk, fontSize = 14.sp)
        Spacer(Modifier.weight(1f))
        Text(text = if (com.cosmasbio.mark1.BuildConfig.OFFLINE_DEMO) "DEMO · Local only" else stringResource(labelRes), color = color, fontSize = 14.sp, textAlign = TextAlign.End)
        // 사용자 조치가 필요해 멈춘 건은 같은 묶음으로 다시 시도할 수 있다.
        if (status == SyncStatus.ACTION_REQUIRED) {
            Spacer(Modifier.size(10.dp))
            Text(
                text = stringResource(R.string.sync_status_retry),
                color = Color(0xFF3D6BFF),
                fontSize = 14.sp,
                modifier = Modifier.clickable(onClick = onRetry),
            )
        }
    }
}

@Composable
private fun ReportDetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = ReportInk, fontSize = 14.sp)
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            color = ReportSubText,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
        )
    }
}

private fun ExamHistoryRow.localDate(): LocalDate =
    Instant.ofEpochMilli(capturedAt).atZone(ZoneId.systemDefault()).toLocalDate()

private fun shiftDate(date: LocalDate, period: ReportPeriod, amount: Long): LocalDate =
    when (period) {
        ReportPeriod.Day -> date.plusDays(amount)
        ReportPeriod.Week -> date.plusWeeks(amount)
        ReportPeriod.Month -> date.plusMonths(amount)
        ReportPeriod.Year -> date.plusYears(amount)
    }

private fun formatCardDate(capturedAt: Long): String =
    Instant.ofEpochMilli(capturedAt).atZone(ZoneId.systemDefault()).toLocalDate()
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ENGLISH))
