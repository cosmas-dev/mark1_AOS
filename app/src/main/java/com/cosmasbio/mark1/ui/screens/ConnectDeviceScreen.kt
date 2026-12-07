package com.cosmasbio.mark1.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.material.icons.rounded.Check
import com.cosmasbio.mark1.R

private val ConnectTop = Color(0xFFE8EEF2)
private val ConnectBottom = Color(0xFFBBC5CC)
private val HelpTextColor = Color(0xFF757B80)

@Composable
fun ConnectDeviceScreen(
    onClose: () -> Unit,
    onConnect: () -> Unit,
    isConnected: Boolean,
    onContinue: () -> Unit,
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
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            ConnectTop,
                            ConnectBottom,
                        )
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    // 시안: 헤더 Top 48, 좌우 16.
                    .padding(start = 16.dp, end = 16.dp, top = (48.dp - statusInset).coerceAtLeast(0.dp)),
                horizontalAlignment = Alignment.CenterHorizontally,

                ) {
                ConnectTopBar(
                    onClose = onClose,
                )

                // 시안: 제목 Top 136(헤더 하단 112 + 24). Title 1: Pretendard Bold 24, 줄 높이 125%.
                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = if (isConnected) {
                        stringResource(R.string.connect_device_connected_title)
                    } else {
                        stringResource(R.string.connect_device_disconnected_title)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF1E2022),
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )


            }

            // 시안: 리더기 사진은 폭 240, 중심이 화면 위에서 약 462.
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = (332.dp - statusInset).coerceAtLeast(0.dp))
                    .size(width = 240.dp, height = 260.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.device),
                    contentDescription = stringResource(R.string.connect_device_reader_image_desc),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            }

            // 시안: 체크 배지 지름 50, 중심이 화면 위에서 약 629.
            AnimatedVisibility(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = (594.dp - statusInset).coerceAtLeast(0.dp)),
                visible = isConnected,
                enter = scaleIn(
                    initialScale = .25f,
                    animationSpec = spring(
                        dampingRatio = .48f,
                        stiffness = 420f,
                    ),
                ) + fadeIn(animationSpec = tween(240)),
                exit = fadeOut(),
            ) {
                ConnectionSuccessBadge()
            }

            // 시안: "Need help?" 가운데가 화면 위에서 약 765.
            Text(
                text = stringResource(R.string.connect_device_need_help),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = (755.dp - statusInset).coerceAtLeast(0.dp)),
                color = HelpTextColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
            )

            ConnectButton(
                text = if (isConnected) {
                    stringResource(R.string.connect_device_continue_button)
                } else {
                    stringResource(R.string.connect_device_connect_button)
                },
                onClick = if (isConnected) onContinue else onConnect,
                // 시안: 버튼 380x56, 좌우 16, 아래쪽은 화면 아래에서 39(시스템 내비게이션 바가 있으면 그만큼 뺀다).
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(
                        bottom = (39.dp - navInset).coerceAtLeast(16.dp),
                        start = 16.dp,
                        end = 16.dp,
                    ),
            )
        }
    }
}

@Composable
private fun ConnectionSuccessBadge(
    modifier: Modifier = Modifier,
) {
    val pulseTransition = rememberInfiniteTransition(label = "connected_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.34f,
        animationSpec = infiniteRepeatable(
            animation = tween(1_250),
            repeatMode = RepeatMode.Restart,
        ),
        label = "connected_pulse_scale",
    )
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = .34f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1_250),
            repeatMode = RepeatMode.Restart,
        ),
        label = "connected_pulse_alpha",
    )

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val touchScale by animateFloatAsState(
        targetValue = if (isPressed) .86f else 1f,
        animationSpec = spring(dampingRatio = .55f, stiffness = 650f),
        label = "connected_touch_scale",
    )

    Box(
        modifier = modifier.size(70.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .scale(pulseScale)
                .clip(CircleShape)
                .background(Color(0xFF6F8090).copy(alpha = pulseAlpha)),
        )

        Box(
            modifier = Modifier
                .size(50.dp)
                .scale(touchScale)
                .shadow(
                    elevation = 10.dp,
                    shape = CircleShape,
                    ambientColor = Color(0xFF6F8090).copy(alpha = .30f),
                    spotColor = Color(0xFF6F8090).copy(alpha = .38f),
                )
                .clip(CircleShape)
                .background(Color(0xFF6F8090))
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {},
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = stringResource(R.string.connect_device_reader_connected_desc),
                tint = Color.White,
                modifier = Modifier.size(30.dp),
            )
        }
    }
}

@Composable
private fun ConnectTopBar(
    onClose: () -> Unit,
) {
    // 시안: 헤더 높이 64, 제목 Pretendard Bold 18(#0D0D0D), 닫기 버튼 40x40.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(modifier = Modifier.size(40.dp))

        Text(
            text = stringResource(R.string.connect_device_title),
            modifier = Modifier.weight(1f),
            color = Color(0xFF0D0D0D),
            fontSize = 18.sp,
            lineHeight = 22.5.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )

        CloseCircleButton(
            onClick = onClose,
        )
    }
}

@Composable
private fun CloseCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FigmaCircleButton(onClick = onClick, modifier = modifier) {
        FigmaCloseIcon()
    }
}

@Composable
private fun ConnectButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember {
        MutableInteractionSource()
    }

    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = 0.65f,
            stiffness = 550f,
        ),
        label = "connect_button_scale",
    )

    Box(
        modifier = modifier
            .height(56.dp)
            .scale(scale)
            // 다른 검정 버튼과 같은 그림자.
            .blackButtonShadow(RoundedCornerShape(28.dp))
            .clip(RoundedCornerShape(28.dp))
            .background(
                if (isPressed) {
                    Color(0xFF171717)
                } else {
                    Color.Black
                }
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = Color.White,
            // 시안 Button 1: Pretendard Bold 16.
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
