package com.cosmasbio.mark1.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.ui.LightStatusBarEffect
import kotlinx.coroutines.delay

private val Red = Color(0xFFFF2D55)
private val Blue = Color(0xFF4A7DFF)
private val TextDark = Color(0xFF1F2427)
private val TextGray = Color(0xFF55595D)
private val BandGray = Color(0xFFF1F3F5)
private val NoticeBg = Color(0xFFEFF5FC)
private val CardBorder = Color(0xFFD9E2F2)
private val DisabledText = Color(0xFF8A8F94)
private val DisabledBorder = Color(0xFFB9BDC1)

// 시연용: 처음 대기 순서에서 1번이 될 때까지 걸리는 시간(5초)과 값. 실제 대기열 API가 생기면 이 부분을 교체한다.
private const val DemoStartPosition = 8
private const val DemoTotalMillis = 5000L
private const val DemoTicketNumber = 14

/** 순서가 [position]번일 때 예상 대기 시간(분). 8번이면 25분. */
private fun estimatedMinutes(position: Int) = position * 3 + 1

/**
 * 결제 완료 후 보여주는 대기 현황 화면(시연용).
 * 대기 순서가 [DemoStartPosition]번에서 1번까지 [DemoTotalMillis] 동안 줄어들고,
 * 1번이 되면 문구가 바뀌고 "진료 시작하기" 버튼이 활성화된다.
 */
@Composable
fun WaitingStatusScreen(hospitalName: String, onBack: () -> Unit, onStart: () -> Unit) {
    BackHandler(onBack = onBack)
    LightStatusBarEffect()

    var position by rememberSaveable { mutableIntStateOf(DemoStartPosition) }
    LaunchedEffect(Unit) {
        // 이미 줄어든 상태에서 화면이 복원되면 남은 만큼만 이어서 줄인다.
        val steps = DemoStartPosition - 1
        val interval = DemoTotalMillis / steps
        while (position > 1) {
            delay(interval)
            position -= 1
        }
    }
    val ready = position <= 1

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.White)
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    ) {
        // 상단 바
        Box(Modifier.fillMaxWidth().statusBarsPadding().height(52.dp)) {
            Icon(
                Icons.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.hospital_detail_back),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 16.dp)
                    .size(24.dp)
                    .clickable(onClick = onBack),
            )
            Text(
                stringResource(R.string.waiting_title),
                modifier = Modifier.align(Alignment.Center),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark,
            )
        }

        Column(Modifier.weight(1f)) {
            // 안내 문구
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 20.dp)) {
                if (ready) {
                    Text(stringResource(R.string.waiting_headline_ready), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextDark)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.waiting_headline_ready_sub), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Blue)
                } else {
                    Text(stringResource(R.string.waiting_headline_wait), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextDark)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AlertBadge(14)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.waiting_headline_wait_sub), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Red)
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(8.dp).background(BandGray))

            // 대기 현황
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 20.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.waiting_status_title), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextDark, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.waiting_refresh), fontSize = 12.sp, color = TextGray)
                }
                Spacer(Modifier.height(18.dp))
                Text(hospitalName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextDark)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.waiting_in_treatment), fontSize = 12.sp, color = TextGray)
                    Box(Modifier.padding(horizontal = 8.dp).width(1.dp).height(10.dp).background(DisabledBorder))
                    Text(stringResource(R.string.waiting_ticket_number, DemoTicketNumber), fontSize = 12.sp, color = TextGray)
                }
                Spacer(Modifier.height(16.dp))

                // 대기 순서 카드
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                        .padding(vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.waiting_order_title), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextDark)
                    Spacer(Modifier.height(10.dp))
                    // 숫자가 줄어들 때마다 위로 밀려 올라가며 바뀐다.
                    AnimatedContent(
                        targetState = position,
                        transitionSpec = {
                            (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut())
                        },
                        label = "queuePosition",
                    ) { value ->
                        Text(value.toString(), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Red)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (ready) stringResource(R.string.waiting_your_turn)
                        else stringResource(R.string.waiting_eta, estimatedMinutes(position)),
                        fontSize = 12.sp,
                        color = TextGray,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                Spacer(Modifier.height(16.dp))

                // 유의사항
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(NoticeBg)
                        .padding(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AlertBadge(18)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.waiting_notice_title), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextDark)
                    }
                    Spacer(Modifier.height(10.dp))
                    NoticeLine(stringResource(R.string.waiting_notice_1))
                    Spacer(Modifier.height(4.dp))
                    NoticeLine(stringResource(R.string.waiting_notice_2))
                }
            }
        }

        // 하단 버튼: 순서가 1번이 되기 전에는 비활성(회색), 되면 빨간 테두리로 활성화.
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp)) {
            val shape = RoundedCornerShape(26.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(shape)
                    .border(1.dp, if (ready) Red else DisabledBorder, shape)
                    .then(if (ready) Modifier.clickable(onClick = onStart) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(if (ready) R.string.waiting_button_start else R.string.waiting_button_wait),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (ready) Red else DisabledText,
                )
            }
        }
    }
}

@Composable
private fun AlertBadge(size: Int) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Red),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.PriorityHigh, contentDescription = null, tint = Color.White, modifier = Modifier.size((size - 4).dp))
    }
}

@Composable
private fun NoticeLine(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("•", fontSize = 12.sp, color = TextGray)
        Text(text, fontSize = 12.sp, color = TextGray)
    }
}
