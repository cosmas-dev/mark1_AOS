@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    com.naver.maps.map.compose.ExperimentalNaverMapApi::class,
)

package com.cosmasbio.mark1.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.LocalParking
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.ui.LightStatusBarEffect
import com.cosmasbio.mark1.data.auth.IdentityVerificationState
import com.cosmasbio.mark1.data.remote.MockConsultationInfoProvider
import com.cosmasbio.mark1.data.remote.DayHours
import com.cosmasbio.mark1.data.remote.HospitalDetail
import com.cosmasbio.mark1.data.remote.HospitalExtraInfo
import com.cosmasbio.mark1.data.remote.HospitalReview
import com.cosmasbio.mark1.data.remote.NearbyPlace
import com.naver.maps.geometry.LatLng
import com.naver.maps.map.CameraPosition
import com.naver.maps.map.compose.MapUiSettings
import com.naver.maps.map.compose.Marker
import com.naver.maps.map.compose.MarkerState
import com.naver.maps.map.compose.NaverMap
import com.naver.maps.map.compose.rememberCameraPositionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

private val Blue = Color(0xFF4A7DFF)
private val BlueTint = Color(0xFFEAF1FF)
private val Red = Color(0xFFFF2D55)
private val StarRed = Color(0xFFFF4E59)
private val TextDark = Color(0xFF1F2427)
private val TextGray = Color(0xFF6F787E)
private val LineGray = Color(0xFFD5DADD)
private val GapGray = Color(0xFFF1F3F4)

private val TabTitles = listOf(
    R.string.hospital_detail_tab_hours,
    R.string.hospital_detail_tab_location,
    R.string.hospital_detail_tab_phone,
    R.string.hospital_detail_tab_departments,
    R.string.hospital_detail_tab_reviews,
)

/**
 * 병원 상세 화면. 위쪽의 사진과 기본 정보는 스크롤되고, 탭 줄은 위에 붙으며,
 * 탭을 누르면 그 탭의 정보로 바뀐다. 맨 아래의 안내와 예약 버튼은 어떤 탭에서도 고정된다.
 */
@Composable
fun HospitalDetailScreen(
    place: NearbyPlace,
    extra: HospitalExtraInfo,
    detail: HospitalDetail,
    distanceKm: Double?,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    LightStatusBarEffect()
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    // "바로 진료"를 누르면 아래에서 올라오는 본인 인증 안내.
    var showVerifySheet by rememberSaveable { mutableStateOf(false) }
    // 본인 인증을 마친 뒤 "바로 진료"를 다시 누르면 열리는 진료 신청 화면.
    var showConsultation by rememberSaveable { mutableStateOf(false) }
    // 진료 신청 화면에서 안내를 확인하면 열리는 날짜·시간 선택 화면.
    var showAppointment by rememberSaveable { mutableStateOf(false) }
    // 날짜·시간을 고르고 "진료비 결제"를 누르면 열리는 결제 등록 화면.
    var showPayment by rememberSaveable { mutableStateOf(false) }
    // "결제하기"를 누르면 열리는 결제 완료 화면.
    var showPaymentComplete by rememberSaveable { mutableStateOf(false) }
    // 결제 완료 화면에서 "확인"을 누르면 열리는 대기 현황 화면.
    var showWaiting by rememberSaveable { mutableStateOf(false) }
    // 대기 현황에서 "진료 시작하기"를 누르면 열리는 화상 진료 화면.
    var showTelemedicine by rememberSaveable { mutableStateOf(false) }
    // 시연용: 본인 인증을 누르면 실제 인증 없이 "인증이 완료 되었습니다." 안내를 잠깐 보여준다.
    var showVerifyDone by remember { mutableStateOf(false) }
    LaunchedEffect(showVerifyDone) {
        if (showVerifyDone) {
            delay(1800)
            showVerifyDone = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                // 아래 지도 화면으로 터치가 새지 않게 막는다.
                .background(Color.White)
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
        ) {
            LazyColumn(Modifier.weight(1f)) {
                item {
                    DetailHero(
                        isFavorite = isFavorite,
                        onBack = onBack,
                        onShare = { sharePlace(context, place) },
                        onToggleFavorite = onToggleFavorite,
                    )
                }
                item { DetailSummary(place, extra, detail, distanceKm) }
                item { Box(Modifier.fillMaxWidth().height(8.dp).background(GapGray)) }
                stickyHeader { DetailTabs(selectedTab) { selectedTab = it } }
                item {
                    when (selectedTab) {
                        0 -> HoursTab(extra, detail)
                        1 -> LocationTab(place, detail, onDirections = { openDirections(context, place) })
                        2 -> PhoneTab(place)
                        3 -> DepartmentsTab(detail)
                        else -> ReviewsTab(detail)
                    }
                }
                // 출처 안내는 고정하지 않고 탭 내용 맨 끝에 둔다.
                item { DetailNotice() }
            }
            DetailBottomBar(
                onVisitNow = {
                    // 인증 전이면 본인 인증 안내, 인증 후에는 바로 진료 신청 화면으로 간다.
                    if (IdentityVerificationState.verified) showConsultation = true else showVerifySheet = true
                },
            )
        }

        if (showConsultation) {
            ConsultationRequestScreen(
                info = MockConsultationInfoProvider.currentInfo(),
                onBack = { showConsultation = false },
                onProceed = { showAppointment = true },
            )
        }
        if (showAppointment) {
            AppointmentScreen(
                detail = detail,
                onBack = { showAppointment = false },
                onProceedToPayment = { showPayment = true },
            )
        }
        if (showPayment) {
            PaymentRegistrationScreen(
                onBack = { showPayment = false },
                onPaid = { showPaymentComplete = true },
            )
        }
        // 결제까지 끝났으므로 진료 신청 · 날짜 선택 · 결제 · 대기 · 화상 진료 화면을 모두 닫고 병원 상세로 돌아온다.
        val closePaymentFlow = {
            showTelemedicine = false
            showWaiting = false
            showPaymentComplete = false
            showPayment = false
            showAppointment = false
            showConsultation = false
        }
        if (showPaymentComplete) {
            PaymentCompleteScreen(onBack = closePaymentFlow, onConfirm = { showWaiting = true })
        }
        if (showWaiting) {
            WaitingStatusScreen(hospitalName = place.name, onBack = closePaymentFlow, onStart = { showTelemedicine = true })
        }
        if (showTelemedicine) {
            TelemedicineScreen(onClose = closePaymentFlow)
        }

        // 인증 완료 안내: 뒤 화면을 어둡게 하고 가운데에 잠깐 알림을 띄운 뒤 사라진다.
        if (showVerifyDone) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.hospital_verify_done),
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xE6333333))
                        .padding(horizontal = 28.dp, vertical = 18.dp),
                    color = Color.White,
                    fontSize = 15.sp,
                )
            }
        }
    }

    if (showVerifySheet) {
        VerifyIdentitySheet(
            onVerified = {
                IdentityVerificationState.verified = true
                showVerifySheet = false
                showVerifyDone = true
            },
            onDismiss = { showVerifySheet = false },
        )
    }
}

// ───────────────────────── 상단: 사진 + 기본 정보 ─────────────────────────

@Composable
private fun DetailHero(isFavorite: Boolean, onBack: () -> Unit, onShare: () -> Unit, onToggleFavorite: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(180.dp)) {
        PhotoPlaceholder(Modifier.fillMaxSize(), iconSize = 56)
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeroIcon(Icons.Rounded.ArrowBack, stringResource(R.string.hospital_detail_back), TextDark, onBack)
            Spacer(Modifier.weight(1f))
            HeroIcon(Icons.Rounded.Share, stringResource(R.string.hospital_detail_share), TextDark, onShare)
            HeroIcon(
                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                description = stringResource(R.string.nearby_doctors_favorite),
                tint = if (isFavorite) StarRed else TextDark,
                onClick = onToggleFavorite,
            )
        }
    }
}

@Composable
private fun HeroIcon(imageVector: ImageVector, description: String, tint: Color, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(imageVector, contentDescription = description, tint = tint, modifier = Modifier.size(24.dp))
    }
}

/** 병원 사진 자리. 실제 사진 URL 이 생기면 이 자리를 이미지 로더로 바꾼다. */
@Composable
private fun PhotoPlaceholder(modifier: Modifier, iconSize: Int, tint: Color = Color(0xFFB4C6DB)) {
    Box(
        modifier.background(Brush.verticalGradient(listOf(Color(0xFFDCE8F5), Color(0xFFF1F6FB)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.LocalHospital, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize.dp))
    }
}

@Composable
private fun DetailSummary(place: NearbyPlace, extra: HospitalExtraInfo, detail: HospitalDetail, distanceKm: Double?) {
    val context = LocalContext.current
    val category = place.category.substringAfterLast('>').trim().ifBlank { null }
    val today = todayHours(detail)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 18.dp)) {
        Text(place.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextDark)

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (extra.waitingCount != null) {
                StatusTag(stringResource(R.string.hospital_detail_waiting_now), Blue)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.nearby_doctors_waiting_count, extra.waitingCount),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
                VDivider(Modifier.padding(horizontal = 8.dp))
            }
            Text(
                text = if (today?.open != null && today.close != null) {
                    stringResource(R.string.hospital_detail_today_hours, today.open!!, today.close!!)
                } else {
                    stringResource(R.string.hospital_detail_today_closed)
                },
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark,
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.FavoriteBorder, null, tint = TextGray, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(3.dp))
            Text("${detail.favoriteCount}", fontSize = 13.sp, color = TextGray)
            VDivider(Modifier.padding(horizontal = 8.dp))
            Icon(
                if (extra.rating != null) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                null,
                tint = if (extra.rating != null) StarRed else LineGray,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(3.dp))
            Text(extra.rating?.let { String.format(Locale.US, "%.1f", it) } ?: "-", fontSize = 13.sp, color = TextGray)
            VDivider(Modifier.padding(horizontal = 8.dp))
            Text(
                if (extra.reviewCount != null) stringResource(R.string.nearby_doctors_review_count, extra.reviewCount)
                else stringResource(R.string.nearby_doctors_review_none),
                fontSize = 13.sp,
                color = TextGray,
            )
            if (category != null) {
                VDivider(Modifier.padding(horizontal = 8.dp))
                Text(category, fontSize = 13.sp, color = TextGray, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.LocationOn, null, tint = TextDark, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(3.dp))
            if (distanceKm != null) {
                Text(
                    stringResource(R.string.nearby_doctors_distance_km, distanceKm),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextDark,
                )
                VDivider(Modifier.padding(horizontal = 8.dp))
            }
            Text(shortAddress(place.address), fontSize = 13.sp, color = TextGray, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        if (detail.tags.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                detail.tags.forEach { tag ->
                    Text(
                        tag,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF7A8187)).padding(horizontal = 8.dp, vertical = 4.dp),
                        color = Color.White,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Divider(color = GapGray)
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { comingSoon(context) }
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Campaign, null, tint = TextDark, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.hospital_detail_report_wrong), fontSize = 14.sp, color = TextDark, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.ArrowForward, null, tint = TextDark, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun VDivider(modifier: Modifier = Modifier) {
    Box(modifier.width(1.dp).height(11.dp).background(LineGray))
}

// ───────────────────────── 탭 ─────────────────────────

@Composable
private fun DetailTabs(selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.background(Color.White)) {
        ScrollableTabRow(
            selectedTabIndex = selected,
            containerColor = Color.White,
            edgePadding = 8.dp,
            indicator = { positions ->
                TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(positions[selected]), color = Blue)
            },
            divider = {},
        ) {
            TabTitles.forEachIndexed { index, title ->
                Tab(
                    selected = selected == index,
                    onClick = { onSelect(index) },
                    text = {
                        Text(
                            stringResource(title),
                            fontSize = 16.sp,
                            fontWeight = if (selected == index) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected == index) TextDark else TextGray,
                            maxLines = 1,
                        )
                    },
                )
            }
        }
        Divider(color = GapGray)
    }
}

@Composable
private fun TabSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 20.dp)) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextDark)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

// 진료 시간
@Composable
private fun HoursTab(extra: HospitalExtraInfo, detail: HospitalDetail) {
    var expanded by remember { mutableStateOf(false) }
    val today = todayHours(detail)
    TabSection(stringResource(R.string.hospital_detail_tab_hours)) {
        val status = openStatus(today, detail)
        Row {
            Text(status, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextDark)
            if (extra.waitingCount != null) {
                Text(" · " + stringResource(R.string.hospital_detail_status_waiting, extra.waitingCount), fontSize = 14.sp, color = TextGray)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().border(1.dp, LineGray, RoundedCornerShape(12.dp)).padding(16.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.hospital_detail_today), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (today?.open != null && today.close != null) stringResource(R.string.hospital_detail_time_range, today.open!!, today.close!!)
                    else stringResource(R.string.hospital_detail_closed_day),
                    fontSize = 12.sp,
                    color = TextGray,
                )
            }
            if (detail.lunchStart != null && detail.lunchEnd != null) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.hospital_detail_lunch), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.hospital_detail_time_range, detail.lunchStart, detail.lunchEnd), fontSize = 12.sp, color = TextGray)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(BlueTint)
                .clickable { expanded = !expanded }
                .padding(16.dp),
        ) {
            if (expanded) {
                detail.weeklyHours.forEachIndexed { index, day ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(day.day, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(72.dp))
                        Text(dayRange(day), fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (index == 0) Icon(Icons.Rounded.KeyboardArrowUp, null, tint = TextGray)
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    detail.weeklyHours.take(2).forEach { day ->
                        Column(Modifier.weight(1f)) {
                            Text(day.day, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(dayRange(day), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Icon(Icons.Rounded.KeyboardArrowDown, null, tint = TextGray)
                }
            }
        }
    }
}

// 위치
@Composable
private fun LocationTab(place: NearbyPlace, detail: HospitalDetail, onDirections: () -> Unit) {
    var addressExpanded by remember { mutableStateOf(false) }
    TabSection(stringResource(R.string.hospital_detail_tab_location)) {
        val target = LatLng(place.latitude, place.longitude)
        val camera = rememberCameraPositionState { position = CameraPosition(target, 16.0) }
        Box(Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(12.dp))) {
            NaverMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = camera,
                uiSettings = MapUiSettings(
                    isScrollGesturesEnabled = false,
                    isZoomGesturesEnabled = false,
                    isTiltGesturesEnabled = false,
                    isRotateGesturesEnabled = false,
                    isZoomControlEnabled = false,
                    isScaleBarEnabled = false,
                    isLocationButtonEnabled = false,
                    isCompassEnabled = false,
                ),
            ) {
                Marker(state = MarkerState(position = target))
            }
            // 미리보기 지도라 조작하지 않는다. 지도 위에서 시작한 세로 스크롤이 화면 스크롤로 이어지게 터치를 가로챈다.
            Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clickable { addressExpanded = !addressExpanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.LocationOn, null, tint = TextDark, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (addressExpanded) place.address else shortAddress(place.address),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    if (addressExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    null,
                    tint = TextGray,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (detail.parkingAvailable) {
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.LocalParking, null, tint = TextDark, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.hospital_detail_parking), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (detail.subwayInfo != null) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(Blue), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Train, null, tint = Color.White, modifier = Modifier.size(13.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(detail.subwayInfo, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlineButton(stringResource(R.string.hospital_detail_directions), Icons.Rounded.LocationOn, TextDark, LineGray, Modifier.fillMaxWidth(), onClick = onDirections)
    }
}

// 전화번호
@Composable
private fun PhoneTab(place: NearbyPlace) {
    val context = LocalContext.current
    TabSection(stringResource(R.string.hospital_detail_tab_phone)) {
        if (place.phone.isBlank()) {
            Text(stringResource(R.string.hospital_detail_no_phone), fontSize = 14.sp, color = TextGray)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Call, null, tint = TextDark, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(place.phone, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                OutlineButton(
                    stringResource(R.string.hospital_detail_call), null, TextDark, TextGray, Modifier,
                ) { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${place.phone}"))) }
            }
        }
    }
}

// 진료과목
@Composable
private fun DepartmentsTab(detail: HospitalDetail) {
    TabSection(stringResource(R.string.hospital_detail_tab_departments)) {
        Text(stringResource(R.string.hospital_detail_departments_total, detail.departments.size), fontSize = 14.sp, color = TextGray)
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            detail.departments.forEach { dept ->
                Text(
                    dept,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(BlueTint).padding(horizontal = 10.dp, vertical = 7.dp),
                    color = Blue,
                    fontSize = 14.sp,
                )
            }
        }
    }
}

// 리뷰
@Composable
private fun ReviewsTab(detail: HospitalDetail) {
    val photoTints = listOf(Color(0xFFC9E3D2), Color(0xFFD8E6F3), Color(0xFFE6E9EE))
    Column(Modifier.fillMaxWidth().padding(vertical = 20.dp)) {
        Text(
            stringResource(R.string.hospital_detail_photo_reviews),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(detail.reviewPhotoCount) { i ->
                // 리뷰 사진 자리. 실제 사진이 생기면 이미지 로더로 바꾼다.
                PhotoPlaceholder(
                    Modifier.width(if (i == 1) 220.dp else 110.dp).height(150.dp).clip(RoundedCornerShape(20.dp)).background(photoTints[i % photoTints.size]),
                    iconSize = 32,
                    tint = Color.White,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.hospital_detail_review_list), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Icon(Icons.Rounded.KeyboardArrowUp, null, tint = TextDark, modifier = Modifier.size(22.dp))
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.hospital_detail_sort_recommended), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = TextDark, modifier = Modifier.size(20.dp))
        }
        detail.reviews.forEach { review ->
            Divider(Modifier.padding(top = 16.dp), color = GapGray)
            ReviewItem(review)
        }
    }
}

@Composable
private fun ReviewItem(review: HospitalReview) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(BlueTint), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Person, null, tint = Blue, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(review.nickname, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(review.authorSummary, fontSize = 13.sp, color = TextGray)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            repeat(5) { Icon(Icons.Rounded.Star, null, tint = StarRed, modifier = Modifier.size(15.dp)) }
            Spacer(Modifier.width(8.dp))
            Text(String.format(Locale.US, "%.1f", review.rating), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        if (review.photoCount > 0) {
            Spacer(Modifier.height(10.dp))
            PhotoPlaceholder(
                Modifier.width(120.dp).height(150.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFFC9E3D2)),
                iconSize = 32,
                tint = Color.White,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(review.content, fontSize = 14.sp, color = TextDark)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(review.meta, fontSize = 12.sp, color = TextGray, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.ThumbUp, null, tint = TextGray, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(3.dp))
            Text(stringResource(R.string.hospital_detail_recommend), fontSize = 12.sp, color = TextGray)
            Spacer(Modifier.width(12.dp))
            Icon(Icons.Rounded.ThumbDown, null, tint = TextGray, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(3.dp))
            Text(stringResource(R.string.hospital_detail_not_recommend), fontSize = 12.sp, color = TextGray)
        }
    }
}

// ───────────────────────── 하단 고정: 안내 + 예약 버튼 ─────────────────────────

/** 병원 정보 출처 안내. 탭 내용 맨 끝에 스크롤과 함께 나온다. */
@Composable
private fun DetailNotice() {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFFF1F4FA)).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Rounded.Campaign, null, tint = TextGray, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.hospital_detail_notice, stringResource(R.string.app_name)),
            fontSize = 11.sp,
            color = TextGray,
            lineHeight = 16.sp,
        )
    }
}

/** 어떤 탭에서도 화면 맨 아래에 고정되는 예약 버튼. */
@Composable
private fun DetailBottomBar(onVisitNow: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().background(Color.White)) {
        Divider(color = GapGray)
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlineButton(
                stringResource(R.string.hospital_detail_reserve), Icons.Rounded.EventAvailable, Blue, Blue,
                Modifier.weight(1f),
            ) { comingSoon(context) }
            OutlineButton(
                stringResource(R.string.hospital_detail_visit_now), Icons.Rounded.Videocam, Red, Red,
                Modifier.weight(1f),
                onClick = onVisitNow,
            )
        }
    }
}

/**
 * 진료를 시작하기 전에 본인 인증이 필요하다는 안내가 아래에서 올라오는 시트.
 * 지금은 시연용이라 "본인 인증하기"를 누르면 실제 인증 없이 바로 [onVerified]가 호출된다.
 * 실제 본인 인증을 붙일 때는 [onVerified] 호출 앞에 인증 절차를 넣으면 된다.
 */
@Composable
private fun VerifyIdentitySheet(onVerified: () -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // 버튼으로 닫을 때도 시트가 아래로 내려가는 애니메이션을 거친 뒤 닫는다.
    fun closeThen(next: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { next() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = null,
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(top = 40.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.hospital_verify_title),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark,
                textAlign = TextAlign.Center,
                lineHeight = 28.sp,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.hospital_verify_description),
                fontSize = 13.sp,
                color = TextGray,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp,
            )
            Spacer(Modifier.height(20.dp))
            Image(
                painter = painterResource(R.drawable.verify),
                contentDescription = null,
                modifier = Modifier.height(210.dp),
                contentScale = ContentScale.Fit,
            )
            Spacer(Modifier.height(20.dp))
            OutlineButton(
                stringResource(R.string.hospital_verify_action), null, Red, Red,
                Modifier.fillMaxWidth(),
                onClick = { closeThen(onVerified) },
            )
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(R.string.hospital_verify_later),
                modifier = Modifier
                    .clickable { closeThen(onDismiss) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                fontSize = 14.sp,
                color = TextGray,
                textDecoration = TextDecoration.Underline,
            )
        }
    }
}

@Composable
internal fun OutlineButton(
    text: String,
    icon: ImageVector?,
    contentColor: Color,
    borderColor: Color,
    modifier: Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    // 비활성일 때는 글자와 테두리를 회색으로 바꾸고 눌러도 반응하지 않는다.
    val content = if (enabled) contentColor else Color(0xFFA8ADB2)
    val border = if (enabled) borderColor else Color(0xFFC9CDD1)
    Row(
        modifier
            .clip(RoundedCornerShape(26.dp))
            .border(1.dp, border, RoundedCornerShape(26.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = content, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = content, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

// ───────────────────────── 동작 · 계산 ─────────────────────────

/** 오늘 요일의 진료시간. */
private fun todayHours(detail: HospitalDetail): DayHours? =
    detail.weeklyHours.getOrNull(LocalDate.now().dayOfWeek.value - 1)

@Composable
private fun dayRange(day: DayHours): String =
    if (day.open != null && day.close != null) "${day.open} ~ ${day.close}" else stringResource(R.string.hospital_detail_closed_day)

/** 지금 시각 기준 진료 상태("진료중" / "점심시간" / "진료 종료"). */
@Composable
private fun openStatus(today: DayHours?, detail: HospitalDetail): String {
    val open = today?.open?.let(LocalTime::parse)
    val close = today?.close?.let(LocalTime::parse)
    val now = LocalTime.now()
    val lunchStart = detail.lunchStart?.let(LocalTime::parse)
    val lunchEnd = detail.lunchEnd?.let(LocalTime::parse)
    return when {
        open == null || close == null || now.isBefore(open) || !now.isBefore(close) ->
            stringResource(R.string.hospital_detail_status_closed)
        lunchStart != null && lunchEnd != null && !now.isBefore(lunchStart) && now.isBefore(lunchEnd) ->
            stringResource(R.string.hospital_detail_status_lunch)
        else -> stringResource(R.string.hospital_detail_status_open)
    }
}

private fun comingSoon(context: Context) {
    Toast.makeText(context, R.string.hospital_detail_coming_soon, Toast.LENGTH_SHORT).show()
}

private fun sharePlace(context: Context, place: NearbyPlace) {
    val text = listOf(place.name, place.address, place.phone).filter { it.isNotBlank() }.joinToString("\n")
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, null))
}

/** 네이버 지도 앱의 길찾기를 열고, 앱이 없으면 설치된 아무 지도 앱으로 위치를 연다. */
private fun openDirections(context: Context, place: NearbyPlace) {
    val name = Uri.encode(place.name)
    val naver = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("nmap://route/public?dlat=${place.latitude}&dlng=${place.longitude}&dname=$name&appname=${context.packageName}"),
    )
    try {
        context.startActivity(naver)
    } catch (e: ActivityNotFoundException) {
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:${place.latitude},${place.longitude}?q=${place.latitude},${place.longitude}($name)"))
        try {
            context.startActivity(geo)
        } catch (e2: ActivityNotFoundException) {
            comingSoon(context)
        }
    }
}
