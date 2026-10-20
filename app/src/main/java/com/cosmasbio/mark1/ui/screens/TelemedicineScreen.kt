package com.cosmasbio.mark1.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.ui.LightStatusBarEffect
import kotlinx.coroutines.delay

private val EndRed = Color(0xFFFF2D55)

/**
 * 화상 진료 화면(시연용). 의사 사진이 화면을 가득 채우고, 오른쪽 아래에 내 화면이 작게 겹쳐 보인다.
 * 위쪽에는 흘러가는 진료 시간, 아래쪽에는 마이크 · 카메라 · 카메라 전환 · 통화 종료 버튼이 있다.
 * 마이크와 카메라 버튼은 아이콘만 바뀌고 실제 장치는 쓰지 않는다. 통화 종료와 뒤로가기는 [onClose].
 */
@Composable
fun TelemedicineScreen(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    LightStatusBarEffect()

    var seconds by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            seconds += 1
        }
    }
    var micOn by rememberSaveable { mutableStateOf(true) }
    var cameraOn by rememberSaveable { mutableStateOf(true) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            // 아래 화면으로 터치가 새지 않게 막는다.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    ) {
        Image(
            painter = painterResource(R.drawable.telemedicine_doctor),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
        )

        // 위쪽 바: 뒤로가기 + 진료 시간
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.hospital_detail_back),
                tint = Color(0xFF3A3F43),
                modifier = Modifier.size(24.dp).clickable(onClick = onClose),
            )
            Box(Modifier.weight(1f))
            Text(
                stringResource(R.string.telemedicine_time, "%02d : %02d".format(seconds / 60, seconds % 60)),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF6B7075),
            )
        }

        // 아래쪽: 내 화면 + 컨트롤 버튼
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding(),
            horizontalAlignment = Alignment.End,
        ) {
            // 이미지에 그림자 여백이 들어 있어 오른쪽으로 조금 밀어 화면 가장자리에 맞춘다.
            Image(
                painter = painterResource(R.drawable.telemedicine_me),
                contentDescription = null,
                modifier = Modifier.width(150.dp).offset(x = 12.dp),
                contentScale = ContentScale.FillWidth,
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            ) {
                ControlButton(
                    if (micOn) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                    stringResource(R.string.telemedicine_mic),
                    Color.Black,
                ) { micOn = !micOn }
                ControlButton(
                    if (cameraOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                    stringResource(R.string.telemedicine_camera),
                    Color.Black,
                ) { cameraOn = !cameraOn }
                ControlButton(Icons.Rounded.SwapHoriz, stringResource(R.string.telemedicine_switch_camera), Color.Black) {}
                ControlButton(Icons.Rounded.CallEnd, stringResource(R.string.telemedicine_end), EndRed, onClick = onClose)
            }
        }
    }
}

@Composable
private fun ControlButton(icon: ImageVector, description: String, background: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(56.dp).clip(CircleShape).background(background).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}
