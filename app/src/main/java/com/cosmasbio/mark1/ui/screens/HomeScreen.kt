package com.cosmasbio.mark1.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.model.DeviceStatus
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput

private val HomeTop = Color(0xFFE8EEF2)
private val HomeBottom = Color(0xFFBBC5CC)
private val MutedText = Color(0xFF858A8E)
// 하단 내비게이션에서 선택된 탭 뒤에 깔리는 배경색.
// 맥 디지털 컬러 측정기로 디자인 목업을 직접 찍은 값: R180 G191 B198.
private val SelectedNavBg = Color(0xFFB4BFC6)

@Composable
fun HomeScreen(
    deviceStatus: DeviceStatus,
    onReconnect: () -> Unit,
    onCapture: () -> Unit,
    onToggleLight: () -> Unit,
    onReadTemperature: () -> Unit,
    onApplySetting: (String, String, String) -> Unit = { _, _, _ -> },
    onStartDiagnosis: () -> Unit,
    onNotificationClick: () -> Unit,
    onMenuClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onDocumentClick: () -> Unit,
    onChecklistClick: () -> Unit,
) {
    var showSettingsDialog by remember { mutableStateOf(false) }
    var selectedSetting by remember { mutableStateOf("FOCUS") }
    var settingValue by remember { mutableStateOf("") }

    // 디자인(Figma) 기준 화면 크기는 360x800dp. 실제 화면 너비를 그 기준과
    // 비교한 비율만큼 주요 크기를 함께 조절해서, 기기 화면 크기가 달라져도
    // 디자인과 같은 비율로 보이게 한다.
    // (BoxWithConstraints는 내부적으로 SubcomposeLayout을 쓰는데, 이게 상단
    // 메뉴/알림 버튼의 클릭 가능 영역을 화면에 보이는 위치와 어긋나게 만드는
    // 문제가 있어서, 대신 LocalConfiguration으로 화면 너비를 구한다.)
    // Figma 시안(리더기 시연_영문, 412px 폭)의 값을 그대로 쓴다. 화면 폭이 달라도 DesignScale 이 같은 비율로 맞춘다.
    // 시안의 y 좌표는 화면 맨 위(상태 표시줄 포함)가 기준이라, 상태 표시줄 높이만큼 빼서 배치한다.
    val statusInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = Color.Transparent,
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(HomeTop, HomeBottom)
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // TopActions(메뉴/알림 버튼)는 스크롤 가능한 Column보다 나중에(Box의 더 위 레이어에)
            // 선언해야 한다. 먼저 선언하면 그 위에 겹쳐 그려지는 스크롤 영역이 같은 자리의
            // 터치를 먼저 가로채서 버튼이 눌리지 않는 문제가 있었다.
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 화면이 작아서 아래 내용(마지막 업데이트 + 하단 내비게이션)이
                // 들어갈 공간이 부족해지면, 이 가운데 영역만 스크롤되고
                // 하단 내비게이션은 항상 화면에 보이도록 고정한다.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 시안: 인사말 텍스트 Top 152(Pretendard Bold 36, 줄 높이 자동 → 2줄 86).
                    Spacer(Modifier.height((152.dp - statusInset).coerceAtLeast(0.dp)))

                    Text(
                        text = stringResource(R.string.home_greeting, "Mr.Cosmas"),
                        color = Color(0xFF0D0D0D),
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )

                    // 시안: 인사말 하단(152+86=238)에서 halo 상단(268.5)까지 30.5.
                    Spacer(Modifier.height(30.5.dp))

                    Box(
                        // 시안: halo 380x380, START 버튼 200x200(halo 와 같은 중심).
                        modifier = Modifier.size(380.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        HalftoneHalo(modifier = Modifier.fillMaxSize())

                        StartButton(
                            onClick = onStartDiagnosis,
                            size = 200.dp,
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.home_last_updated),
                    color = Color(0xFF757B80),
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Normal,
                )

                // 시안: "Last updated" 텍스트(731+40=771)에서 하단 내비게이션 Top(811)까지 40.
                // 내비게이션(72)은 아래에서 따로 위에 띄우므로, 같은 높이만큼 자리를 비워 둔다.
                Spacer(Modifier.height(40.dp + 72.dp + (32.dp - navInset).coerceAtLeast(0.dp)))
            }

            // 하단 내비게이션은 내용 위에 떠 있는 버튼처럼 맨 위 레이어에 둔다.
            // 시안: 내비게이션 하단(883)에서 화면 아래(915)까지 32. 시스템 내비게이션 바가 있으면 그만큼 뺀다.
            FloatingBottomNavigation(
                selected = BottomNavKey.Home,
                onHomeClick = {},
                onChecklistClick = onChecklistClick,
                // 기존 촬영 동작은 길게 눌렀을 때만 실행되도록 남겨둔다.
                onChecklistLongClick = onCapture,
                onDocumentClick = onDocumentClick,
                // 기존 온도 읽기 동작은 길게 눌렀을 때만 실행되도록 남겨둔다.
                onDocumentLongClick = onReadTemperature,
                onSettingsClick = onSettingsClick,
                // 하드웨어 세팅값 다이얼로그는 길게 눌렀을 때만 열리도록 남겨둔다.
                onSettingsLongClick = { showSettingsDialog = true },
            )

            TopActions(
                // 시안: 메뉴·알림 버튼 40x40, 좌우 16, 위에서 60.
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = (60.dp - statusInset).coerceAtLeast(0.dp),
                    ),
                onMenuClick = onMenuClick,
                onNotificationClick = onNotificationClick,
            )
        }
    }

    if (showSettingsDialog) {
        SettingValueDialog(
            selectedSetting = selectedSetting,
            value = settingValue,
            onDismiss = { showSettingsDialog = false },
            onSettingChange = { selectedSetting = it },
            onValueChange = { settingValue = it },
            onConfirm = {
                onApplySetting("A001", selectedSetting, settingValue)
                showSettingsDialog = false
            },
        )
    }
}

@Composable
private fun StartButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 190.dp,
) {
    val interactionSource = remember {
        MutableInteractionSource()
    }

    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = 0.55f,
            stiffness = 500f,
        ),
        label = "start_button_scale",
    )

    val elevation by animateDpAsState(
        targetValue = if (isPressed) 2.dp else 8.dp,
        animationSpec = spring(
            dampingRatio = 0.7f,
            stiffness = 600f,
        ),
        label = "start_button_elevation",
    )

    Box(
        modifier = modifier
            .size(size)
            .scale(scale)
            .shadow(
                elevation = elevation,
                shape = CircleShape,
                clip = false,
                ambientColor = Color.Black.copy(
                    alpha = if (isPressed) 0.12f else 0.22f
                ),
                spotColor = Color.Black.copy(
                    alpha = if (isPressed) 0.12f else 0.22f
                ),
            )
            .clip(CircleShape)
            .background(
                color = if (isPressed) {
                    Color(0xFF151515)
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
            text = stringResource(R.string.home_start_button),
            color = Color.White,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
internal fun TopActions(
    modifier: Modifier = Modifier,
    onMenuClick: () -> Unit,
    onNotificationClick: () -> Unit,
) {
    // Row + SpaceBetween로 두 버튼을 배치하면(예전 방식) 클릭 가능 영역이 화면에
    // 보이는 버튼 위치와 어긋나는 문제가 있어서, 다른 화면들과 동일하게
    // Box + align으로 배치한다.
    Box(modifier = modifier) {
        GlassCircleIconButton(
            modifier = Modifier.align(Alignment.CenterStart),
            onClick = onMenuClick,
            iconRes = R.drawable.ic_menu,
            contentDescription = stringResource(R.string.home_menu_content_description),
            size = 40.dp,
            iconSize = 18.dp,
        )
        GlassCircleIconButton(
            modifier = Modifier.align(Alignment.CenterEnd),
            onClick = onNotificationClick,
            iconRes = R.drawable.ic_notification,
            contentDescription = stringResource(R.string.home_notification_content_description),
            size = 40.dp,
            iconSize = 18.dp,
        )
    }
}

@Composable
internal fun GlassCircleIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    iconRes: Int? = null,
    icon: ImageVector? = null,
    iconTint: Color = Color.Black,
    size: androidx.compose.ui.unit.Dp = 40.dp,
    iconSize: androidx.compose.ui.unit.Dp = 22.dp,
) {
    // Figma 원형 버튼(Ellipse 242): 흰색 80%→40% 그라데이션 + 그림자 X0 Y4 블러 8 검정 8%.
    // 예전 그림자(elevation 8)는 넓고 진하게 퍼져서(Figma 댓글 "너무 퍼지고 짙어서요") 쓰지 않는다.
    Box(
        modifier = modifier
            .size(size)
            .figmaCircleBackground()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (iconRes != null) {
            // Figma 아이콘 크기(iOS 와 같음): 메뉴 16x12, 알림 종 18x20.
            // ic_notification.png 는 96 칸 안에 72x80 으로 그려져 있어 24 칸으로 그리면 종이 18x20 이 된다.
            val iconModifier = when (iconRes) {
                R.drawable.ic_menu -> Modifier.size(width = 16.dp, height = 12.dp)
                R.drawable.ic_notification -> Modifier.size(24.dp)
                else -> Modifier.size(iconSize)
            }
            Image(
                painter = painterResource(id = iconRes),
                contentDescription = contentDescription,
                modifier = iconModifier,
            )
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

// 좌에서 우로 퍼져나가는 애니메이션
//@Composable
//private fun DotHalo(
//    modifier: Modifier = Modifier,
//) {
//    val infiniteTransition = rememberInfiniteTransition(label = "dot_halo_animation")
//
//    val waveProgress by infiniteTransition.animateFloat(
//        initialValue = -1f,
//        targetValue = 1f,
//        animationSpec = infiniteRepeatable(
//            animation = tween(
//                durationMillis = 2200,
//                easing = LinearEasing,
//            )
//        ),
//        label = "dot_wave_progress",
//    )
//
//    Canvas(modifier = modifier) {
//        val center = Offset(
//            x = size.width / 2f,
//            y = size.height / 2f,
//        )
//
//        // dot이 촘촘할 수록 숫자 낮아짐
//        val spacing = 18.dp.toPx()
//
//        // 점이 퍼지는 전체 범위
//        val maxDistance = size.minDimension * 0.50f
//
//        // 중앙 START 버튼에 가려지는 영역
//        val innerHiddenRadius = 88.dp.toPx()
//
//        val columns = (size.width / spacing).toInt() + 2
//        val rows = (size.height / spacing).toInt() + 2
//
//        for (row in -rows..rows) {
//            for (column in -columns..columns) {
//                val x = center.x + column * spacing
//                val y = center.y + row * spacing
//
//                val dx = x - center.x
//                val dy = y - center.y
//
//                val distance = sqrt(dx * dx + dy * dy)
//
//                if (distance in innerHiddenRadius..maxDistance) {
//                    val normalizedDistance =
//                        ((distance - innerHiddenRadius) /
//                                (maxDistance - innerHiddenRadius))
//                            .coerceIn(0f, 1f)
//
//                    // 중앙에서 바깥으로 갈수록 점이 작아짐
//                    val baseRadius =
//                        7.2.dp.toPx() * (1f - normalizedDistance * 0.82f)
//
//                    // 가로 방향으로 지나가는 빛의 띠
//                    val normalizedX =
//                        ((x - center.x) / maxDistance)
//                            .coerceIn(-1f, 1f)
//
//                    val waveDistance = abs(normalizedX - waveProgress)
//
//                    val waveStrength =
//                        (1f - waveDistance / 0.42f)
//                            .coerceIn(0f, 1f)
//
//                    // 옆으로 퍼지는 듯한 미세한 파동
//                    val ripple =
//                        0.5f +
//                                0.5f * sin(
//                            normalizedDistance * 18f -
//                                    waveProgress * 6f
//                        )
//
//                    val radius =
//                        (
//                                baseRadius *
//                                        (0.92f + waveStrength * 0.30f) *
//                                        (0.95f + ripple * 0.08f)
//                                ).coerceAtLeast(1.dp.toPx())
//
//                    val edgeFade =
//                        (1f - normalizedDistance)
//                            .coerceIn(0f, 1f)
//
//                    val alpha =
//                        (
//                                0.12f +
//                                        edgeFade * 0.46f +
//                                        waveStrength * 0.32f
//                                ).coerceIn(0.06f, 0.82f)
//
//                    drawCircle(
//                        color = DotColor.copy(alpha = alpha),
//                        radius = radius,
//                        center = Offset(x, y),
//                    )
//                }
//            }
//        }
//    }
//}

/**
 * 홈 START 뒤 점 장식(iOS `HalftoneHalo` 와 같은 값). Figma "4.1_메인_로그인" 의 Vector(380x380).
 * - 17.08 간격 정사각 격자 점이 가운데에서 멀어질수록 작아지다가 약 200 에서 사라진다.
 * - 색은 Radial Gradient #9FABB2(가운데) → #C0CDD4(반지름 190).
 * - 물결이 START 가장자리(96)에서 바깥(222)으로 점점 느려지며 퍼지고, 지나가는 점을 잠깐 키운다. 주기 2.4초.
 */
@Composable
internal fun HalftoneHalo(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "halftone_halo")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(2_400, easing = LinearEasing)),
        label = "halftone_wave",
    )

    Canvas(modifier = modifier) {
        // 380 기준 디자인 값을 실제 크기에 맞춘다(1 디자인 단위 = unit px).
        val unit = size.minDimension / 380f
        val center = Offset(size.width / 2f, size.height / 2f)

        val eased = 1f - Math.pow((1f - progress).toDouble(), 3.0).toFloat()
        val waveFront = 96f + (222f - 96f) * eased
        val waveSwell = 3.4f * kotlin.math.sqrt(1f - progress)

        val brush = Brush.radialGradient(
            colors = listOf(Color(0xFF9FABB2), Color(0xFFC0CDD4)),
            center = center,
            radius = 190f * unit,
        )

        for (row in -11..11) {
            for (column in -11..11) {
                val x = column * 17.08f
                val y = row * 17.08f
                val distance = kotlin.math.sqrt(x * x + y * y)
                var radius = maxOf(0f, 0.0912f * (202.6f - distance))
                val offset = (distance - waveFront) / 13f
                radius += waveSwell * kotlin.math.exp(-offset * offset)
                radius = minOf(radius, 7.9f) * unit
                if (radius <= 0.15f * unit) continue
                drawCircle(
                    brush = brush,
                    radius = radius,
                    center = Offset(center.x + x * unit, center.y + y * unit),
                )
            }
        }
    }
}

// white_rings_preview.html의 동심원 점 애니메이션을 Compose Canvas로 구현
@Composable
internal fun WhiteRingsHalo(
    modifier: Modifier = Modifier,
    // 이 반지름(dp) 안쪽 점은 그리지 않는다. 분석 화면처럼 가운데에 링이 있을 때 안쪽을 비운다.
    hideInsideRadius: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val infiniteTransition = rememberInfiniteTransition(
        label = "white_rings_animation"
    )

    val pulseProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 3_000,
                easing = LinearEasing,
            )
        ),
        label = "white_rings_pulse",
    )

    // HTML과 동일하게 각 링은 7, 10, 13 ... 34초의 서로 다른 속도로 회전한다.
    val ringRotations = List(10) { ringIndex ->
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = (ringIndex * 3 + 7) * 1_000,
                    easing = LinearEasing,
                )
            ),
            label = "white_ring_rotation_$ringIndex",
        )
    }

    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val densityScale = size.minDimension / 400f

        repeat(10) { ringIndex ->
            val pointCount = 18 + ringIndex * 6
            val ringRadius = (40f + ringIndex * 12f) * densityScale
            if (ringRadius < hideInsideRadius.toPx()) return@repeat
            val delayedPhase = (
                pulseProgress - ringIndex * .10f + 1f
            ) % 1f

            // CSS pulse: 0 → 1 → 0 scale/opacity.
            val pulse = if (delayedPhase < .5f) {
                delayedPhase * 2f
            } else {
                (1f - delayedPhase) * 2f
            }
            val dotRadius = 4f * densityScale * pulse
            val alpha = pulse.coerceIn(0f, 1f)
            val rotation = ringRotations[ringIndex].value

            repeat(pointCount) { pointIndex ->
                val degrees = rotation + pointIndex * (360f / pointCount)
                val radians = Math.toRadians(degrees.toDouble())
                val point = Offset(
                    x = center.x + kotlin.math.sin(radians).toFloat() * ringRadius,
                    y = center.y - kotlin.math.cos(radians).toFloat() * ringRadius,
                )
                drawCircle(
                    color = Color.White.copy(alpha = alpha),
                    radius = dotRadius,
                    center = point,
                )
            }
        }
    }
}

internal enum class BottomNavKey { Home, Checklist, Document, Settings }

/**
 * 모든 화면(홈 · 진단 관리 · 리포트 · 제품)이 같이 쓰는 하단 내비게이션 자리.
 * 시안: 380x72(좌우 16), 내비게이션 하단에서 화면 아래까지 32. 시스템 내비게이션 바가 있으면 그만큼 뺀다.
 * 화면마다 크기나 여백을 따로 주지 않는다.
 */
@Composable
internal fun BoxScope.FloatingBottomNavigation(
    selected: BottomNavKey,
    onHomeClick: () -> Unit,
    onChecklistClick: () -> Unit,
    onDocumentClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onChecklistLongClick: (() -> Unit)? = null,
    onDocumentLongClick: (() -> Unit)? = null,
    onSettingsLongClick: (() -> Unit)? = null,
) {
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = (32.dp - navInset).coerceAtLeast(0.dp)),
    ) {
        BottomNavigation(
            onHomeClick = onHomeClick,
            onChecklistClick = onChecklistClick,
            onDocumentClick = onDocumentClick,
            onSettingsClick = onSettingsClick,
            onChecklistLongClick = onChecklistLongClick,
            onDocumentLongClick = onDocumentLongClick,
            onSettingsLongClick = onSettingsLongClick,
            selected = selected,
            modifier = Modifier.width(380.dp),
        )
    }
}

@Composable
internal fun BottomNavigation(
    onHomeClick: () -> Unit,
    onChecklistClick: () -> Unit,
    onDocumentClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onChecklistLongClick: (() -> Unit)? = null,
    onDocumentLongClick: (() -> Unit)? = null,
    onSettingsLongClick: (() -> Unit)? = null,
    selected: BottomNavKey = BottomNavKey.Home,
    scale: Float = 1f,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    // 시안: 하단 내비게이션 높이 72, 안쪽 여백 8, 항목 사이 8, 모서리 완전 둥글게. 항목은 85x56.
    Row(
        modifier = modifier
            .height(72.dp)
            .clip(RoundedCornerShape(36.dp))
            .background(Color.White.copy(alpha = 0.8f))
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BottomNavItem(
            icon = Icons.Outlined.Home,
            contentDescription = stringResource(R.string.home_nav_home_content_description),
            selected = selected == BottomNavKey.Home,
            onClick = onHomeClick,
            scale = scale,
        )
        BottomNavItem(
            iconRes = R.drawable.checklist,
            contentDescription = stringResource(R.string.home_nav_checklist_content_description),
            selected = selected == BottomNavKey.Checklist,
            onClick = onChecklistClick,
            onLongClick = onChecklistLongClick,
            scale = scale,
        )
        BottomNavItem(
            iconRes = R.drawable.report,
            contentDescription = stringResource(R.string.home_nav_document_content_description),
            selected = selected == BottomNavKey.Document,
            onClick = onDocumentClick,
            onLongClick = onDocumentLongClick,
            scale = scale,
        )
        BottomNavItem(
            iconRes = R.drawable.settings,
            contentDescription = stringResource(R.string.home_nav_settings_content_description),
            selected = selected == BottomNavKey.Settings,
            onClick = onSettingsClick,
            onLongClick = onSettingsLongClick,
            scale = scale,
        )
    }
}

@Composable
internal fun BottomNavItem(
    icon: ImageVector? = null,
    iconRes: Int? = null,
    contentDescription: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    scale: Float = 1f,
) {
    Box(
        modifier = Modifier
            .width(85.dp)
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(if (selected) SelectedNavBg else Color.Transparent)
            .then(
                if (onLongClick != null) {
                    Modifier.pointerInput(onClick, onLongClick) {
                        detectTapGestures(
                            onTap = { onClick() },
                            onLongPress = { onLongClick() },
                        )
                    }
                } else {
                    Modifier.clickable(onClick = onClick)
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (iconRes != null) {
            Image(
                painter = painterResource(id = iconRes),
                contentDescription = contentDescription,
                modifier = Modifier.size(28.dp),
            )
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.Black,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@Composable
private fun SettingValueDialog(
    selectedSetting: String,
    value: String,
    onDismiss: () -> Unit,
    onSettingChange: (String) -> Unit,
    onValueChange: (String) -> Unit,
    onConfirm: () -> Unit,
) {
    val options = listOf("FOCUS", "EXPOSURE", "D_GAIN", "A_GAIN", "BL_DUTY", "ISO", "SHUTTER")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.home_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { option ->
                    TextButton(
                        onClick = { onSettingChange(option) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (selectedSetting == option) "✓ $option" else option)
                    }
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    label = { Text(stringResource(R.string.home_setting_value_label, selectedSetting)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.home_dialog_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.home_dialog_cancel)) } },
    )
}
