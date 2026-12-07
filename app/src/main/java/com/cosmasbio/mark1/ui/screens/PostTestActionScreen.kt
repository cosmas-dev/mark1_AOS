package com.cosmasbio.mark1.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R

/** 검사 후 조치 유형. */
enum class PostTestAction {
    FieldCheck,
    Retest,
    Handover,
}

@Composable
private fun PostTestAction.displayTitle(): String = when (this) {
    PostTestAction.FieldCheck -> stringResource(R.string.post_test_action_type_field_check_title)
    PostTestAction.Retest -> stringResource(R.string.post_test_action_type_retest_title)
    PostTestAction.Handover -> stringResource(R.string.post_test_action_type_handover_title)
}

@Composable
private fun PostTestAction.displayDescription(): String = when (this) {
    PostTestAction.FieldCheck -> stringResource(R.string.post_test_action_type_field_check_description)
    PostTestAction.Retest -> stringResource(R.string.post_test_action_type_retest_description)
    PostTestAction.Handover -> stringResource(R.string.post_test_action_type_handover_description)
}

private const val MEMO_MAX_LENGTH = 200

private val ActionTop = Color(0xFFE8EEF2) // 홈 배경 bg-3
private val ActionBottom = Color(0xFFBBC5CC) // 홈 배경 bg-4
private val SaveBlueStart = Color(0xFF0054A6)
private val SaveBlueEnd = Color(0xFF406EC9)

@Composable
fun PostTestActionScreen(
    onBack: () -> Unit,
    onSave: (action: PostTestAction, memo: String) -> Unit,
    onCancel: () -> Unit,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedAction by rememberSaveable { mutableStateOf(PostTestAction.FieldCheck) }
    var memo by rememberSaveable { mutableStateOf("") }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ActionTop, ActionBottom)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                })
            },
    ) {
        ActionHeader(title = stringResource(R.string.post_test_action_header_title), onBack = onBack)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // Figma 댓글 여백: 헤더와 Result Summary 사이 16, 카드와 다음 제목 사이 24, 제목과 카드 사이 10.
            Spacer(Modifier.height(16.dp))
            ActionSectionTitle(stringResource(R.string.post_test_action_result_summary_title))
            Spacer(Modifier.height(10.dp))
            ResultSummaryCard()

            Spacer(Modifier.height(24.dp))
            ActionSectionTitle(stringResource(R.string.post_test_action_type_section_title))
            Spacer(Modifier.height(10.dp))
            ActionTypeCard(
                selected = selectedAction,
                onSelect = { selectedAction = it },
            )

            Spacer(Modifier.height(24.dp))
            ActionSectionTitle(stringResource(R.string.post_test_action_memo_section_title))
            Spacer(Modifier.height(10.dp))
            MemoCard(
                memo = memo,
                onMemoChange = { if (it.length <= MEMO_MAX_LENGTH) memo = it },
            )
            Spacer(Modifier.height(16.dp))
        }

        // Figma "06_진단하기_검사 후 조치": "검사 기록 저장" 버튼은 스크롤 내용이 아니라 하단 고정 영역에 있다
        // (결과 화면 Control Center 와 같은 자리, 아래 버튼과 간격 32 = 20 + 하단 바 위 여백 12).
        SaveRecordButton(
            onClick = { onSave(selectedAction, memo) },
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(20.dp))
        ActionBottomBar(onCancel = onCancel, onRestart = onRestart)
    }
}

@Composable
internal fun ActionHeader(
    title: String,
    onBack: () -> Unit,
    showShare: Boolean = true,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 12.dp),
    ) {
        HeaderCircleButton(
            modifier = Modifier.align(Alignment.CenterStart),
            onClick = onBack,
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = stringResource(R.string.post_test_action_back),
                tint = ActionInk,
                modifier = Modifier.size(26.dp),
            )
        }

        Text(
            text = title,
            modifier = Modifier.align(Alignment.Center),
            color = ActionInk,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
        )

        if (showShare) {
            HeaderCircleButton(
                modifier = Modifier.align(Alignment.CenterEnd),
                onClick = { /* TODO: 결과 공유 */ },
            ) {
                Icon(
                    imageVector = Icons.Rounded.IosShare,
                    contentDescription = stringResource(R.string.post_test_action_export),
                    tint = ActionInk,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun HeaderCircleButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    // Figma 원형 버튼(Ellipse 242) 40x40 반투명 원.
    FigmaCircleButton(onClick = onClick, modifier = modifier, content = content)
}

@Composable
private fun ActionTypeCard(
    selected: PostTestAction,
    onSelect: (PostTestAction) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Figma 카드: 모서리 20, 흰색 80%→40% 그라데이션, 그림자 X0 Y4 블러 8 검정 8%.
            .figmaCardBackground(),
    ) {
        PostTestAction.entries.forEachIndexed { index, action ->
            if (index > 0) {
                // 구분선: 카드 좌우 끝에서 8 들어간 1px #C8C7CC.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .height(1.dp)
                        .background(FigmaSeparatorColor),
                )
            }
            ActionTypeRow(
                action = action,
                selected = action == selected,
                onClick = { onSelect(action) },
            )
        }
    }
}

@Composable
private fun ActionTypeRow(
    action: PostTestAction,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = action.displayTitle(),
                color = if (selected) ActionInk else Color(0xFF5C6369),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = action.displayDescription(),
                color = ActionSubText,
                fontSize = 12.sp,
            )
        }
        RadioDot(selected = selected)
    }
}

@Composable
private fun RadioDot(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .border(
                width = 2.dp,
                color = if (selected) ActionInk else Color(0xFFD3D8DC),
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                Modifier
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(ActionInk),
            )
        }
    }
}

@Composable
private fun MemoCard(memo: String, onMemoChange: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .figmaCardBackground()
            .padding(16.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (memo.isEmpty()) {
                Text(
                    text = stringResource(R.string.post_test_action_memo_placeholder),
                    color = Color(0xFFB0B6BB),
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                )
            }
            BasicTextField(
                value = memo,
                onValueChange = onMemoChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 66.dp),
                textStyle = TextStyle(
                    color = ActionInk,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                ),
                cursorBrush = SolidColor(ActionInk),
            )
        }

        Text(
            text = "${memo.length}/$MEMO_MAX_LENGTH",
            modifier = Modifier.align(Alignment.End),
            color = ActionSubText,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun SaveRecordButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    // Figma: 높이 48, 완전 둥글게, #0054A6 → #406EC9, 테두리 1(흰색 80%→40%), 아이콘과 글자 간격 6.85.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .background(Brush.horizontalGradient(listOf(SaveBlueStart, SaveBlueEnd)))
            .border(1.dp, FigmaGlassBrush, CircleShape)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.SaveAlt,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(6.85.dp))
        Text(
            text = stringResource(R.string.post_test_action_save_record_button),
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
internal fun ActionBottomBar(onCancel: () -> Unit, onRestart: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(.3f)
                .height(56.dp)
                .figmaShadow(CircleShape)
                .clip(CircleShape)
                .background(Color.White)
                .clickable(onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.post_test_action_cancel), color = ActionInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Box(
            modifier = Modifier
                .weight(.7f)
                .height(56.dp)
                .blackButtonShadow(CircleShape)
                .clip(CircleShape)
                .background(Color.Black)
                .clickable(onClick = onRestart),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.post_test_action_retry), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}
