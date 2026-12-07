package com.cosmasbio.mark1.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R

data class DiagnosisProfile(
    val date: String,
    val name: String,
    val diagnosisType: String,
    val diagnosisItems: String,
    val isNew: Boolean = true,
    // 저장된 대상자의 id. 목록에서 고르면 촬영이 이 사람에 연결되고, "..."에서 수정하면 이 레코드가 갱신된다.
    val personId: String? = null,
    // 서버(persons 테이블)로 함께 전송되는 대상자 정보.
    // 비워두면 이름만 저장되므로 목록에서 선택한 검사도 반드시 채워서 넘긴다.
    val dateOfBirth: String = "",
    val email: String = "",
    val phoneNumber: String = "",
    val organization: String = "",
)

private val DiagnoseTop = Color(0xFFE8EEF2)
private val DiagnoseBottom = Color(0xFFBBC5CC)
private val DiagnoseText = Color(0xFF1E2022)
private val DiagnoseMutedText = Color(0xFF555A5E)

@Composable
fun DiagnoseScreen(
    profiles: List<DiagnosisProfile>,
    onClose: () -> Unit,
    onProfileClick: (DiagnosisProfile) -> Unit,
    onAddClick: () -> Unit,
    onMoreClick: (DiagnosisProfile) -> Unit,
    onDeleteClick: (DiagnosisProfile) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Figma 시안(리더기 시연_영문, 412px 폭)의 값을 그대로 쓴다. 시안의 y 좌표는 화면 맨 위(상태 표시줄 포함)가 기준이다.
    val statusInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = Color.Transparent,
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(DiagnoseTop, DiagnoseBottom)))
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            if (profiles.isEmpty()) {
                // Figma "02_진단하기_진단정보 선택_Empty": 등록된 대상자가 하나도 없을 때의 빈 화면.
                DiagnoseEmptyState(onClose = onClose, onAddClick = onAddClick, statusInset = statusInset)
                return@Box
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    // 시안: 헤더 Top 48.
                    top = (48.dp - statusInset).coerceAtLeast(0.dp),
                    bottom = 96.dp,
                ),
                // 시안: 카드 사이 간격 16.
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    DiagnoseHeader(onClose = onClose)
                    // Figma "05_진단하기_진단정보 선택": 안내 문구 영역 위아래 여백 24, 제목-부제 간격 4, 왼쪽 정렬.
                    // 아래 여백 24 = 8 + 목록 간격 16.
                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = stringResource(R.string.diagnose_title),
                        modifier = Modifier.fillMaxWidth(),
                        color = DiagnoseText,
                        // 시안 Title 1: Pretendard Bold 24, 줄 높이 125%.
                        fontSize = 24.sp,
                        lineHeight = 30.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Start,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.diagnose_subtitle),
                        modifier = Modifier.fillMaxWidth(),
                        color = DiagnoseText,
                        // 시안 Body 1: Pretendard Regular 16, 줄 높이 180%.
                        fontSize = 16.sp,
                        lineHeight = 28.8.sp,
                        textAlign = TextAlign.Start,
                    )
                    Spacer(Modifier.height(8.dp))
                }

                items(profiles, key = { it.personId ?: it.name }) { profile ->
                    DiagnosisProfileCard(
                        profile = profile,
                        onClick = { onProfileClick(profile) },
                        onEditClick = { onMoreClick(profile) },
                        onDeleteClick = { onDeleteClick(profile) },
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    // 시안: 56x56, 오른쪽 16, 아래쪽은 화면 아래에서 35(시스템 내비게이션 바가 있으면 그만큼 뺀다).
                    .padding(end = 16.dp, bottom = (35.dp - navInset).coerceAtLeast(16.dp))
                    .size(56.dp)
                    .blackButtonShadow(CircleShape)
                    .clip(CircleShape)
                    .background(Color.Black)
                    .clickable(onClick = onAddClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.diagnose_add_content_description),
                    tint = Color.White,
                    // 시안: + 모양 21.33. Material Add 는 24 칸 안에서 14 만 쓰므로 36 칸으로 그린다.
                    modifier = Modifier.size(36.dp),
                )
            }
        }
    }
}

@Composable
private fun DiagnoseHeader(onClose: () -> Unit) {
    // 시안: 헤더 높이 64, 제목 Pretendard Bold 18(#0D0D0D), 닫기 버튼 40x40 오른쪽 끝.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
    ) {
        Text(
            text = stringResource(R.string.diagnose_header_title),
            modifier = Modifier.align(Alignment.Center),
            color = Color(0xFF0D0D0D),
            fontSize = 18.sp,
            lineHeight = 22.5.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )

        FigmaCircleButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterEnd)) {
            // 시안: X 모양 14 (#0D0D0D). Material Close 는 24 칸 안에서 14 를 쓴다.
            FigmaCloseIcon()
        }
    }
}

@Composable
private fun DiagnosisProfileCard(
    profile: DiagnosisProfile,
    onClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmDelete) {
        IosAlertDialog(
            title = stringResource(R.string.diagnose_delete_title),
            message = stringResource(R.string.diagnose_delete_message, profile.name),
            confirmText = stringResource(R.string.diagnose_delete_confirm),
            cancelText = stringResource(R.string.diagnose_delete_cancel),
            destructive = true,
            onConfirm = { confirmDelete = false; onDeleteClick() },
            onDismiss = { confirmDelete = false },
        )
    }

    // 시안: 카드 안쪽 여백 16, 모서리 20, 배경 흰색 80% → 40% 그라데이션, 그림자 (0, 4, blur 8, 검정 8%).
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .figmaCardBackground(20.dp)
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                // 날짜 줄 높이 24, 이름 높이 30.
                Row(
                    modifier = Modifier.height(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        profile.date,
                        color = DiagnoseMutedText,
                        // 시안 Caption S: Pretendard Light 12, 줄 높이 20 (Figma에서 글자 폭 65px로 확인).
                        fontSize = 12.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Light,
                    )
                    if (profile.isNew) {
                        Spacer(Modifier.size(6.dp))
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF5B65)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "N",
                                color = Color.White,
                                fontSize = 8.sp,
                                lineHeight = 8.sp,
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
                Text(
                    text = profile.name,
                    color = DiagnoseText,
                    // 시안 Title 1: Pretendard Bold 24, 줄 높이 125%(30).
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            Box {
                Box(
                    modifier = Modifier
                        // 시안: 32x32, 카드 오른쪽 위 안쪽 여백 16.
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = .92f))
                        .clickable { menuOpen = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = stringResource(R.string.diagnose_more_options_content_description),
                        tint = Color(0xFF0D0D0D),
                        // 시안: ... 모양 16x4. Material MoreHoriz 는 24 칸 안에서 가로 16 을 쓴다.
                        modifier = Modifier.size(24.dp),
                    )
                }
                IosDropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    anchorWidth = 32.dp,
                ) {
                    IosMenuItem(
                        text = stringResource(R.string.diagnose_menu_edit),
                        icon = Icons.Outlined.Edit,
                        onClick = { menuOpen = false; onEditClick() },
                    )
                    IosMenuItem(
                        text = stringResource(R.string.diagnose_menu_delete),
                        icon = Icons.Outlined.Delete,
                        destructive = true,
                        showDivider = true,
                        onClick = { menuOpen = false; confirmDelete = true },
                    )
                }
            }
        }

        // 시안: 이름 아래 4, 항목 줄 높이 25(Body 2: Pretendard Regular 14, 줄 높이 180%).
        Spacer(Modifier.height(4.dp))
        ProfileDetailRow(stringResource(R.string.diagnose_type_label), profile.diagnosisType)
        ProfileDetailRow(stringResource(R.string.diagnose_items_label), profile.diagnosisItems)
    }
}

@Composable
private fun ProfileDetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = DiagnoseText, fontSize = 14.sp, lineHeight = 25.2.sp)
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            color = DiagnoseMutedText,
            fontSize = 14.sp,
            lineHeight = 25.2.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
        )
    }
}


/**
 * Figma "02_진단하기_진단정보 선택_Empty"(412x917).
 * 헤더는 목록 화면과 같고(Top 48, 높이 64), 안내 묶음은 화면 위에서 312, 좌우 16, 항목 사이 20.
 * 묶음: 흰 원 84x84(안에 클립보드+ 아이콘) → 제목 → 부제 → 버튼(380x56, 검정, 완전 둥근 모서리). 제목·부제·버튼 사이 12.
 */
@Composable
private fun DiagnoseEmptyState(onClose: () -> Unit, onAddClick: () -> Unit, statusInset: androidx.compose.ui.unit.Dp) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = (48.dp - statusInset).coerceAtLeast(0.dp)),
    ) {
        DiagnoseHeader(onClose = onClose)
        // 헤더 아래(48 + 64 = 112)에서 묶음 위(312)까지 200.
        Spacer(Modifier.height(200.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.size(84.dp).clip(CircleShape).background(Color.White),
                contentAlignment = Alignment.Center,
            ) { ClipboardPlusIcon() }
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.diagnose_empty_title),
                modifier = Modifier.fillMaxWidth(),
                color = DiagnoseText,
                // 시안 Title 1: Pretendard Bold 24, 줄 높이 125%.
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.diagnose_empty_subtitle),
                modifier = Modifier.fillMaxWidth(),
                color = Color(0xFF57616A),
                // 시안 Body 1: Pretendard Regular 16, 줄 높이 180%.
                fontSize = 16.sp,
                lineHeight = 28.8.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(CircleShape)
                    .background(Color.Black)
                    .clickable(onClick = onAddClick),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.diagnose_empty_add_button),
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/** 시안의 클립보드+ 아이콘: 가로 32, 세로 약 38, 선 #657C8F. */
@Composable
private fun ClipboardPlusIcon() {
    androidx.compose.foundation.Canvas(Modifier.size(width = 32.dp, height = 38.dp)) {
        val ink = Color(0xFF657C8F)
        val w = 2.7.dp.toPx()
        val half = w / 2f
        val stroke = Stroke(width = w, cap = StrokeCap.Round)
        // 몸통
        drawRoundRect(
            color = ink,
            topLeft = Offset(half, 5.dp.toPx()),
            size = Size(size.width - w, size.height - 5.dp.toPx() - half),
            cornerRadius = CornerRadius(6.dp.toPx()),
            style = stroke,
        )
        // 위쪽 클립(몸통 윗선을 가리도록 흰색으로 채운 뒤 테두리)
        val tabLeft = 9.dp.toPx()
        val tabSize = Size(14.dp.toPx(), 7.5.dp.toPx())
        drawRoundRect(Color.White, Offset(tabLeft, half), tabSize, CornerRadius(3.75.dp.toPx()))
        drawRoundRect(ink, Offset(tabLeft, half), tabSize, CornerRadius(3.75.dp.toPx()), style = stroke)
        // + 모양
        val cx = size.width / 2f
        val cy = 23.dp.toPx()
        val arm = 6.dp.toPx()
        drawLine(ink, Offset(cx - arm, cy), Offset(cx + arm, cy), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(ink, Offset(cx, cy - arm), Offset(cx, cy + arm), strokeWidth = w, cap = StrokeCap.Round)
    }
}
