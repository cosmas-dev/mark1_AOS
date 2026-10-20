@file:OptIn(com.naver.maps.map.compose.ExperimentalNaverMapApi::class)

package com.cosmasbio.mark1.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.net.Uri
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.data.local.FavoritePlacePreferences
import com.cosmasbio.mark1.data.remote.HospitalExtraInfo
import com.cosmasbio.mark1.data.remote.HospitalExtraInfoProvider
import com.cosmasbio.mark1.data.remote.MockHospitalDetailProvider
import com.cosmasbio.mark1.data.remote.MockHospitalExtraInfoProvider
import com.cosmasbio.mark1.data.remote.NaverLocalSearchClient
import com.cosmasbio.mark1.data.remote.NearbyPlace
import com.cosmasbio.mark1.ui.LocationPermissionBridge
import com.google.android.gms.location.LocationServices
import com.naver.maps.geometry.LatLng
import com.naver.maps.map.CameraPosition
import com.naver.maps.map.compose.Marker
import com.naver.maps.map.compose.MarkerState
import com.naver.maps.map.compose.NaverMap
import com.naver.maps.map.compose.rememberCameraPositionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun NearbyDoctorsScreen(query: String, onBack: () -> Unit) {
    val context = LocalContext.current

    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    // 검색창에 입력 중인 글자와, 실제로 검색에 쓰는 검색어를 나눠 둔다(검색 실행 때 확정).
    var searchText by remember { mutableStateOf(query) }
    var activeQuery by remember { mutableStateOf(query) }
    var currentLocation by remember { mutableStateOf<LatLng?>(null) }
    var places by remember { mutableStateOf<List<NearbyPlace>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var selectedPlace by remember { mutableStateOf<NearbyPlace?>(null) }
    // 병원 카드를 눌러 열린 상세 화면의 대상. null 이면 지도 화면.
    var detailPlace by remember { mutableStateOf<NearbyPlace?>(null) }
    var favoriteKeys by remember { mutableStateOf(FavoritePlacePreferences.getFavoriteKeys(context)) }
    val onToggleFavorite: (NearbyPlace) -> Unit = { place ->
        FavoritePlacePreferences.toggleFavorite(context, placeKey(place))
        favoriteKeys = FavoritePlacePreferences.getFavoriteKeys(context)
    }

    LaunchedEffect(Unit) {
        val activity = context as? FragmentActivity
        if (!hasLocationPermission && activity != null) {
            LocationPermissionBridge.request(activity) { granted -> hasLocationPermission = granted }
        }
    }

    val locationUnavailableMessage = stringResource(R.string.nearby_doctors_location_unavailable)
    val searchFailedMessage = stringResource(R.string.nearby_doctors_search_failed)

    LaunchedEffect(hasLocationPermission, activeQuery) {
        if (!hasLocationPermission) return@LaunchedEffect
        isLoading = true
        errorMessage = null
        try {
            // 현재 위치는 한 번만 얻고, 검색어를 바꿔 다시 검색할 때는 재사용한다.
            val location = currentLocation?.let { android.location.Location("cached").apply { latitude = it.latitude; longitude = it.longitude } }
                ?: LocationServices.getFusedLocationProviderClient(context).lastLocation.await()
            if (location == null) {
                errorMessage = locationUnavailableMessage
                return@LaunchedEffect
            }
            currentLocation = LatLng(location.latitude, location.longitude)
            // 네이버 지역 검색 API는 좌표 기반 반경 검색을 지원하지 않는 키워드 검색이라,
            // 안드로이드 내장 Geocoder로 얻은 지역명("수원시 권선구", "구운동", "수원시")을 검색어 앞에
            // 붙여서 결과가 현재 위치 근처로 쏠리게 유도한다. 지오코딩이 실패해도 검색 자체는 계속한다.
            val regions = runCatching { reverseGeocodeRegions(context, location.latitude, location.longitude) }
                .getOrDefault(emptyList())
            places = NaverLocalSearchClient.searchNearby(regions, activeQuery)
        } catch (e: Exception) {
            errorMessage = searchFailedMessage
        } finally {
            isLoading = false
        }
    }

    // 거리순으로 정렬해서 지도 아래 목록에 그대로 쓴다. 현재 위치를 아직 모르면 정렬하지 않는다.
    val sortedPlaces = remember(places, currentLocation) {
        val here = currentLocation
        if (here == null) {
            places.map { it to null }
        } else {
            places.map { it to haversineKm(here.latitude, here.longitude, it.latitude, it.longitude) }
                .sortedBy { it.second }
        }
    }

    // 입력창 밖을 터치하면 포커스를 풀고 키보드를 내린다. 터치를 소비하지 않으므로(Initial 패스에서 관찰만)
    // 목록·지도·버튼은 원래대로 동작한다. 입력창 자체를 누를 때는 풀지 않는다.
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var searchBarBounds by remember { mutableStateOf(Rect.Zero) }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    val clearSearchFocus = {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootOrigin = it.positionInRoot() }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val down = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                        if (down != null && !searchBarBounds.contains(down.position + rootOrigin)) {
                            clearSearchFocus()
                        }
                    }
                }
            },
    ) {
        // 목록 시트의 세 가지 높이: 접힘(지도만 크게) / 중간(지도와 목록 반반) / 펼침(목록이 거의 전체).
        val density = LocalDensity.current
        val screenPx = with(density) { maxHeight.toPx() }
        val topInsetPx = WindowInsets.statusBars.getTop(density).toFloat()
        val navBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
        val collapsedPx = with(density) { SheetCollapsedHeight.toPx() } + navBottomPx
        val halfPx = screenPx * SheetHalfFraction
        // 펼친 시트의 윗면은 떠 있는 검색창 바로 아래까지만 올라온다.
        val expandedPx = screenPx - topInsetPx - with(density) { SearchBarAreaHeight.toPx() }
        val sheetScope = rememberCoroutineScope()
        val sheet = remember(collapsedPx, halfPx, expandedPx) {
            SheetState(collapsedPx, halfPx, expandedPx, sheetScope)
        }
        val sheetHeightDp = with(density) { sheet.heightPx.toDp() }

        val cameraPositionState = rememberCameraPositionState()
        LaunchedEffect(currentLocation) {
            currentLocation?.let { cameraPositionState.position = CameraPosition(it, 15.0) }
        }
        LaunchedEffect(selectedPlace) {
            selectedPlace?.let { cameraPositionState.position = CameraPosition(LatLng(it.latitude, it.longitude), 16.0) }
        }

        // 지도는 화면 전체에 깔고, 시트에 가려지지 않는 윗부분이 지도의 보이는 영역이 되도록 아래쪽 여백을 준다.
        // (시트를 끄는 동안에는 바꾸지 않고, 안착한 뒤에 맞춘다.)
        val mapBottomPadding = with(density) {
            (if (sheet.anchor == SheetAnchor.COLLAPSED) collapsedPx else halfPx).toDp()
        }
        NaverMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = cameraPositionState,
            contentPadding = PaddingValues(bottom = mapBottomPadding),
            // 지도(AndroidView)가 터치를 먼저 처리하는 경우를 대비한 보조 처리.
            onMapClick = { _, _ -> clearSearchFocus() },
        ) {
            currentLocation?.let {
                Marker(
                    state = MarkerState(position = it),
                    captionText = stringResource(R.string.nearby_doctors_current_location),
                )
            }
            places.forEach { place ->
                Marker(
                    state = MarkerState(position = LatLng(place.latitude, place.longitude)),
                    captionText = place.name,
                    subCaptionText = place.address,
                    onClick = { selectedPlace = place; true },
                )
            }
        }

        // 시트를 끝까지 펼치면 검색창 뒤가 흰 배경으로 바뀐다(시안의 목록 화면처럼).
        val expandProgress = ((sheet.heightPx - halfPx) / (expandedPx - halfPx)).coerceIn(0f, 1f)
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(with(density) { (topInsetPx + SearchBarAreaHeight.toPx()).toDp() })
                .background(Color.White.copy(alpha = expandProgress)),
        )

        NearbyDoctorsSearchBar(
            modifier = Modifier.align(Alignment.TopCenter),
            text = searchText,
            onTextChange = { searchText = it },
            onBack = onBack,
            onBoundsChanged = { searchBarBounds = it },
            onSearch = {
                val trimmed = searchText.trim()
                if (trimmed.isNotEmpty()) {
                    selectedPlace = null
                    activeQuery = trimmed
                }
            },
        )

        if (isLoading) {
            Box(Modifier.align(Alignment.Center)) { CircularProgressIndicator() }
        }

        // 선택한 병원 카드는 시트 바로 위에 붙는다. 시트를 끝까지 펼친 동안에는 숨긴다.
        selectedPlace?.takeIf { sheet.heightPx < expandedPx - 1f }?.let { place ->
            NearbyDoctorsPlaceCard(
                place = place,
                isFavorite = placeKey(place) in favoriteKeys,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = sheetHeightDp),
                onClick = { detailPlace = place },
                onDismiss = { selectedPlace = null },
                onToggleFavorite = { onToggleFavorite(place) },
            )
        }

        NearbyDoctorsList(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .height(sheetHeightDp)
                .nestedScroll(remember(sheet) { sheetNestedScroll(sheet) }),
            sheet = sheet,
            sortedPlaces = sortedPlaces,
            selectedPlace = selectedPlace,
            favoriteKeys = favoriteKeys,
            onSelect = {
                selectedPlace = it
                // 펼친 목록에서 고르면 지도가 보이도록 중간 높이로 내린다.
                if (sheet.heightPx > halfPx + 1f) sheet.animateTo(SheetAnchor.HALF)
            },
            onToggleFavorite = onToggleFavorite,
            statusMessage = when {
                !hasLocationPermission -> stringResource(R.string.nearby_doctors_location_permission_needed)
                errorMessage != null -> errorMessage
                !isLoading && currentLocation != null && places.isEmpty() -> stringResource(R.string.nearby_doctors_empty)
                else -> null
            },
        )

        // 병원 상세 화면은 지도 화면 위에 통째로 덮는다. 뒤로가기하면 지도 상태(검색어·시트 높이)가 그대로 돌아온다.
        detailPlace?.let { place ->
            val rank = sortedPlaces.indexOfFirst { it.first == place }.coerceAtLeast(0)
            val extra = MockHospitalExtraInfoProvider.infoFor(place, rank)
            HospitalDetailScreen(
                place = place,
                extra = extra,
                detail = MockHospitalDetailProvider.detailFor(place, extra),
                distanceKm = extra.distanceKm ?: sortedPlaces.getOrNull(rank)?.second,
                isFavorite = placeKey(place) in favoriteKeys,
                onToggleFavorite = { onToggleFavorite(place) },
                onBack = { detailPlace = null },
            )
        }
    }
}

private val SheetCollapsedHeight = 64.dp
private const val SheetHalfFraction = 0.58f
/** 떠 있는 검색창이 차지하는 높이(검색창 52dp + 위아래 여백 12dp씩). */
private val SearchBarAreaHeight = 76.dp

private enum class SheetAnchor { COLLAPSED, HALF, EXPANDED }

/**
 * 병원 목록 시트의 높이 상태. 손잡이를 끌거나 목록을 스크롤하면 [heightPx] 가 바뀌고,
 * 손을 떼면 가장 가까운 앵커(접힘/중간/펼침)로 부드럽게 붙는다.
 */
@Stable
private class SheetState(
    val collapsedPx: Float,
    val halfPx: Float,
    val expandedPx: Float,
    private val scope: CoroutineScope,
) {
    var heightPx by mutableFloatStateOf(halfPx)
        private set

    /** 마지막으로 안착한 앵커. 끄는 도중에는 바뀌지 않는다. */
    var anchor by mutableStateOf(SheetAnchor.HALF)
        private set

    private var job: Job? = null

    private fun px(anchor: SheetAnchor) = when (anchor) {
        SheetAnchor.COLLAPSED -> collapsedPx
        SheetAnchor.HALF -> halfPx
        SheetAnchor.EXPANDED -> expandedPx
    }

    fun isBetweenAnchors(): Boolean = SheetAnchor.values().none { kotlin.math.abs(px(it) - heightPx) < 1f }

    /** 손가락이 [deltaY]만큼 움직였다(아래로 +). 시트는 반대로 움직인다. */
    fun dragBy(deltaY: Float) {
        job?.cancel()
        heightPx = (heightPx - deltaY).coerceIn(collapsedPx, expandedPx)
    }

    fun growBy(deltaPx: Float) {
        job?.cancel()
        heightPx = (heightPx + deltaPx).coerceIn(collapsedPx, expandedPx)
    }

    /** 손을 뗀 속도([velocityY], 아래로 +)를 반영해 가장 가까운 앵커로 붙인다. */
    fun settle(velocityY: Float) {
        val projected = heightPx - velocityY * 0.2f
        animateTo(SheetAnchor.values().minByOrNull { kotlin.math.abs(px(it) - projected) } ?: SheetAnchor.HALF)
    }

    fun animateTo(target: SheetAnchor) {
        job?.cancel()
        job = scope.launch {
            animate(
                initialValue = heightPx,
                targetValue = px(target),
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            ) { value, _ -> heightPx = value }
            anchor = target
        }
    }
}

/**
 * 목록을 스크롤할 때 시트와 목록이 자연스럽게 이어지게 한다.
 * 위로 밀면 시트를 먼저 펼친 뒤 목록이 스크롤되고, 목록이 맨 위일 때 아래로 당기면 시트가 내려간다.
 */
private fun sheetNestedScroll(sheet: SheetState) = object : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        val dy = available.y
        if (dy < 0f && sheet.heightPx < sheet.expandedPx) {
            val used = minOf(-dy, sheet.expandedPx - sheet.heightPx)
            sheet.growBy(used)
            return Offset(0f, -used)
        }
        return Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        val dy = available.y
        if (dy > 0f && sheet.heightPx > sheet.collapsedPx) {
            val used = minOf(dy, sheet.heightPx - sheet.collapsedPx)
            sheet.growBy(-used)
            return Offset(0f, used)
        }
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        // 시트가 앵커 사이에 걸쳐 있으면 목록 fling 대신 시트를 붙인다.
        if (sheet.isBetweenAnchors()) {
            sheet.settle(available.y)
            return available
        }
        return Velocity.Zero
    }
}

/** 즐겨찾기 저장용 키. 네이버 지역 검색 결과엔 안정적인 장소 ID가 없어서 이름+주소로 대신한다. */
private fun placeKey(place: NearbyPlace): String = "${place.name}|${place.address}"

private fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val earthRadiusKm = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
    return earthRadiusKm * 2 * atan2(sqrt(a), sqrt(1 - a))
}

/**
 * [latitude]/[longitude]를 검색어 앞에 붙일 지역명 후보로 바꾼다. 좁은 범위부터:
 * "수원시 권선구", "구운동", "수원시". Geocoder 가 주지 못하는 항목은 건너뛴다. 실패하면 빈 목록.
 */
@Suppress("DEPRECATION")
private suspend fun reverseGeocodeRegions(context: Context, latitude: Double, longitude: Double): List<String> =
    withContext(Dispatchers.IO) {
        val address = Geocoder(context, Locale.KOREA).getFromLocation(latitude, longitude, 1)?.firstOrNull()
            ?: return@withContext emptyList()
        // "대한민국 경기도 수원시 권선구 구운동 123" 같은 주소 줄에서 동/읍/면 이름을 찾는다.
        val dong = address.getAddressLine(0)?.split(' ')
            ?.firstOrNull { it.length >= 2 && (it.endsWith("동") || it.endsWith("읍") || it.endsWith("면")) }
        listOfNotNull(
            listOfNotNull(address.locality, address.subLocality).joinToString(" ").ifBlank { null },
            dong,
            address.locality,
        ).distinct()
    }

/** 지도 위에 떠 있는 검색창: 뒤로가기 · 검색어 입력 · 지우기(X) · 검색(돋보기). */
@Composable
private fun NearbyDoctorsSearchBar(
    modifier: Modifier,
    text: String,
    onTextChange: (String) -> Unit,
    onBack: () -> Unit,
    onBoundsChanged: (Rect) -> Unit,
    onSearch: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val search = {
        keyboard?.hide()
        onSearch()
    }
    Row(
        modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .onGloballyPositioned { onBoundsChanged(it.boundsInRoot()) }
            .shadow(6.dp, RoundedCornerShape(28.dp))
            .clip(RoundedCornerShape(28.dp))
            .background(Color.White)
            .height(52.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.nearby_doctors_back),
                modifier = Modifier.size(22.dp),
            )
        }
        BasicTextField(
            value = text,
            onValueChange = onTextChange,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp).focusRequester(focusRequester),
            singleLine = true,
            textStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1F2427)),
            cursorBrush = SolidColor(Color(0xFF1F2427)),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) {
                        Text(
                            stringResource(R.string.nearby_doctors_search_hint),
                            color = Color(0xFF9AA3A9),
                            fontSize = 16.sp,
                        )
                    }
                    inner()
                }
            },
        )
        if (text.isNotEmpty()) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).clickable {
                    // 지우고 바로 새 검색어를 입력할 수 있게 입력창에 포커스를 준다.
                    onTextChange("")
                    focusRequester.requestFocus()
                },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(20.dp).clip(CircleShape).background(Color(0xFF6F787E)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.nearby_doctors_search_clear),
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Box(
            Modifier.size(40.dp).clip(CircleShape).clickable(onClick = search),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = stringResource(R.string.nearby_doctors_search),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun NearbyDoctorsPlaceCard(
    place: NearbyPlace,
    isFavorite: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier
            .fillMaxWidth()
            .padding(16.dp)
            .shadow(10.dp, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            // 카드를 누르면 병원 상세 화면으로 간다. 하트·닫기·전화 버튼은 각자 클릭을 먼저 처리한다.
            .clickable(onClick = onClick)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(place.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (place.category.isNotBlank()) {
                    Text(place.category, color = Color(0xFF8A9298), fontSize = 12.sp)
                }
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleFavorite),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = stringResource(R.string.nearby_doctors_favorite),
                    tint = if (isFavorite) Color(0xFFFF4E59) else Color(0xFF8A9298),
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.nearby_doctors_close), modifier = Modifier.size(20.dp))
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = Color(0xFF8A9298), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(place.address, color = Color(0xFF4B5155), fontSize = 14.sp)
        }

        if (place.phone.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable {
                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${place.phone}")))
                },
            ) {
                Icon(Icons.Rounded.Call, contentDescription = null, tint = Color(0xFF8A9298), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(place.phone, color = Color(0xFF4B5155), fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun NearbyDoctorsList(
    modifier: Modifier,
    sheet: SheetState,
    sortedPlaces: List<Pair<NearbyPlace, Double?>>,
    selectedPlace: NearbyPlace?,
    favoriteKeys: Set<String>,
    onSelect: (NearbyPlace) -> Unit,
    onToggleFavorite: (NearbyPlace) -> Unit,
    statusMessage: String?,
    extraInfoProvider: HospitalExtraInfoProvider = MockHospitalExtraInfoProvider,
) {
    // 손잡이와 "총 N개" 줄을 끌면 시트가 움직인다. 손잡이를 탭하면 접힘 ↔ 중간으로 오간다.
    val dragState = rememberDraggableState { delta -> sheet.dragBy(delta) }
    val headerModifier = Modifier
        .draggable(
            state = dragState,
            orientation = Orientation.Vertical,
            onDragStopped = { velocity -> sheet.settle(velocity) },
        )
        .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
        ) {
            sheet.animateTo(if (sheet.heightPx <= sheet.collapsedPx + 1f) SheetAnchor.HALF else SheetAnchor.COLLAPSED)
        }

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(Color.White),
    ) {
        Column(headerModifier) {
          // 시트 손잡이
          Box(
              Modifier
                  .fillMaxWidth()
                  .background(Color.White)
                  .padding(top = 10.dp),
              contentAlignment = Alignment.Center,
          ) {
              Box(Modifier.width(36.dp).height(4.dp).clip(CircleShape).background(Color(0xFFD5DADD)))
          }
          if (sortedPlaces.isNotEmpty()) {
              Row(
                  Modifier
                      .fillMaxWidth()
                      .background(Color.White)
                      .padding(horizontal = 20.dp, vertical = 14.dp),
                  verticalAlignment = Alignment.CenterVertically,
              ) {
                  Text(
                      text = stringResource(R.string.nearby_doctors_count, sortedPlaces.size),
                      modifier = Modifier.weight(1f),
                      color = Color(0xFF4B5155),
                      fontSize = 14.sp,
                  )
                  Text(
                      text = stringResource(R.string.nearby_doctors_sort_nearest),
                      color = Color(0xFF4B5155),
                      fontSize = 14.sp,
                  )
                  Icon(
                      Icons.Rounded.KeyboardArrowDown,
                      contentDescription = null,
                      tint = Color(0xFF4B5155),
                      modifier = Modifier.size(20.dp),
                  )
              }
          } else {
              Spacer(Modifier.fillMaxWidth().height(10.dp).background(Color.White))
          }
        }

        if (statusMessage != null) {
            Box(Modifier.fillMaxWidth().background(Color.White).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(statusMessage, color = Color(0xFF8A9298), fontSize = 14.sp)
            }
        }

        // 접힌 시트에는 손잡이 줄만 보이고, 목록은 펼치기 시작할 때부터 그린다.
        if (sheet.heightPx > sheet.collapsedPx + 1f) LazyColumn(
            Modifier.fillMaxSize().background(ListBackground),
            // 마지막 항목이 시스템 내비게이션 바에 가리지 않게 하단 인셋만큼 띄운다.
            contentPadding = WindowInsets.navigationBars.asPaddingValues(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(sortedPlaces, key = { _, it -> it.first.name + it.first.latitude + it.first.longitude }) { rank, (place, distanceKm) ->
                val extra = extraInfoProvider.infoFor(place, rank)
                NearbyDoctorsListItem(
                    place = place,
                    extra = extra,
                    // 부가 정보가 거리를 주면 그 값을, 아니면 현재 위치로 계산한 실제 거리를 쓴다.
                    distanceKm = extra.distanceKm ?: distanceKm,
                    selected = place == selectedPlace,
                    isFavorite = placeKey(place) in favoriteKeys,
                    onClick = { onSelect(place) },
                    onToggleFavorite = { onToggleFavorite(place) },
                )
            }
        }
    }
}

private val ListBackground = Color(0xFFF1F3F4)
private val ReservationColor = Color(0xFFFF2D55)
private val WaitingColor = Color(0xFF4A7DFF)

@Composable
private fun NearbyDoctorsListItem(
    place: NearbyPlace,
    extra: HospitalExtraInfo,
    distanceKm: Double?,
    selected: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val shortCategory = place.category.substringAfterLast('>').trim().ifBlank { null }
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (selected) Color(0xFFF2F6F8) else Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        // 1행: 예약 접수 · 현재 대기 · 즐겨찾기
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (extra.reservationAvailable) {
                StatusTag(stringResource(R.string.nearby_doctors_reservation), ReservationColor)
                Spacer(Modifier.width(6.dp))
            }
            if (extra.waitingCount != null) {
                StatusTag(stringResource(R.string.nearby_doctors_waiting), WaitingColor)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.nearby_doctors_waiting_count, extra.waitingCount),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleFavorite),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = stringResource(R.string.nearby_doctors_favorite),
                    tint = if (isFavorite) Color(0xFFFF4E59) else Color(0xFF9AA3A9),
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(place.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)

        // 진료시간 | 진료과
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (extra.openTime != null && extra.closeTime != null) {
                Text(
                    stringResource(R.string.nearby_doctors_hours, todayDayLabel(), extra.openTime, extra.closeTime),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF2B3033),
                )
            }
            if (extra.openTime != null && extra.closeTime != null && shortCategory != null) {
                Divider(Modifier.padding(horizontal = 8.dp).height(12.dp).width(1.dp), color = Color(0xFFD5DADD))
            }
            if (shortCategory != null) {
                Text(shortCategory, color = Color(0xFF6F787E), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        // 거리 | 주소                                 별점 | 리뷰
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = Color(0xFF6F787E), modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(3.dp))
                if (distanceKm != null) {
                    Text(
                        stringResource(R.string.nearby_doctors_distance_km, distanceKm),
                        color = Color(0xFF2B3033),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Divider(Modifier.padding(horizontal = 6.dp).height(11.dp).width(1.dp), color = Color(0xFFD5DADD))
                }
                Text(
                    shortAddress(place.address),
                    color = Color(0xFF6F787E),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            val hasRating = extra.rating != null
            Icon(
                imageVector = if (hasRating) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                contentDescription = null,
                tint = if (hasRating) Color(0xFFFF4E59) else Color(0xFFB4BEC4),
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(3.dp))
            if (hasRating) {
                Text(String.format(Locale.US, "%.1f", extra.rating), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2B3033))
                Divider(Modifier.padding(horizontal = 6.dp).height(11.dp).width(1.dp), color = Color(0xFFD5DADD))
            }
            Text(
                text = if (extra.reviewCount != null) {
                    stringResource(R.string.nearby_doctors_review_count, extra.reviewCount)
                } else {
                    stringResource(R.string.nearby_doctors_review_none)
                },
                color = Color(0xFF6F787E),
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
internal fun StatusTag(text: String, color: Color) {
    Text(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(color)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        color = Color.White,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
    )
}

/** 오늘 요일을 "월요일" 형태로. 진료시간 앞에 붙인다. */
private fun todayDayLabel(): String =
    LocalDate.now().dayOfWeek.getDisplayName(DateTextStyle.FULL, Locale.KOREAN)

/** "서울특별시 관악구 신림동 123-4" → "서울 관악구 신림동" 처럼 앞의 세 단어만 줄여서 보여준다. */
internal fun shortAddress(address: String): String =
    address.split(' ')
        .filter { it.isNotBlank() }
        .take(3)
        .joinToString(" ") { token ->
            when (token) {
                "서울특별시" -> "서울"
                "경기도" -> "경기"
                else -> token.removeSuffix("광역시").removeSuffix("특별자치시").removeSuffix("특별자치도")
            }
        }
