package com.cosmasbio.mark1.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.ui.LightStatusBarEffect

/**
 * 결제 완료 화면. 가운데에 완료 이미지와 "결제가 완료 되었습니다." 문구를 보여주고,
 * 맨 아래 "확인" 버튼을 누르면 [onConfirm]으로 대기 현황 화면으로 넘어간다.
 * 뒤로가기(화살표 · 시스템 뒤로)는 결제 과정을 모두 마친 것이므로 [onBack]으로 흐름 전체를 닫는다.
 */
@Composable
fun PaymentCompleteScreen(onBack: () -> Unit, onConfirm: () -> Unit) {
    BackHandler(onBack = onBack)
    LightStatusBarEffect()

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.White)
            // 아래 화면으로 터치가 새지 않게 막는다.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    ) {
        Icon(
            Icons.Rounded.ArrowBack,
            contentDescription = stringResource(R.string.hospital_detail_back),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 16.dp, top = 14.dp)
                .size(24.dp)
                .clickable(onClick = onBack),
        )
        Column(
            Modifier.align(Alignment.Center).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.payment),
                contentDescription = null,
                modifier = Modifier.height(247.dp),
                contentScale = ContentScale.Fit,
            )
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(R.string.payment_complete),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF3A3F43),
            )
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xFFFF2D55))
                .clickable(onClick = onConfirm),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.payment_confirm), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}
