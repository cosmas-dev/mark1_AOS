package com.cosmasbio.mark1.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Divider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.data.remote.AppointmentAvailabilityProvider
import com.cosmasbio.mark1.data.remote.DayHours
import com.cosmasbio.mark1.data.remote.HospitalDetail
import com.cosmasbio.mark1.data.remote.MockAppointmentAvailabilityProvider
import com.cosmasbio.mark1.ui.LightStatusBarEffect
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

private val Red = Color(0xFFFF2D55)
private val TextDark = Color(0xFF1F2427)
private val SlotBorder = Color(0xFF9A9FA4)
private val SlotText = Color(0xFF55595D)
private val DisabledFill = Color(0xFFE4E4E4)
private val DisabledText = Color(0xFFB0B0B0)

private const val SlotMinutes = 30L
private const val ReservationDays = 7

private enum class VisitMode { TODAY, RESERVE }

/**
 * 진료 신청(날짜·시간 선택) 화면. "오늘"은 오늘 남은 시간, "예약"은 내일부터 7일 중 하루를 골라
 * 그날의 시간을 고른다. 시간 목록은 병원의 요일별 진료시간과 점심시간으로 만들고,
 * 이미 예약이 찬 날짜·시간은 [availability]가 알려준다.
 */
@Composable
fun AppointmentScreen(
    detail: HospitalDetail,
    onBack: () -> Unit,
    onProceedToPayment: () -> Unit,
    availability: AppointmentAvailabilityProvider = MockAppointmentAvailabilityProvider,
) {
    BackHandler(onBack = onBack)
    LightStatusBarEffect()
    val today = remember { LocalDate.now() }
    val reservationDates = remember(today) { (1..ReservationDays).map { today.plusDays(it.toLong()) } }

    var mode by rememberSaveable { mutableStateOf(VisitMode.TODAY) }
    var selectedDate by rememberSaveable {
        mutableStateOf(reservationDates.firstOrNull { availability.isDayAvailable(it) }?.toString() ?: reservationDates.first().toString())
    }
    var selectedTime by rememberSaveable { mutableStateOf<String?>(null) }
    var asap by rememberSaveable { mutableStateOf(false) }

    val date = if (mode == VisitMode.TODAY) today else LocalDate.parse(selectedDate)
    val slots = remember(date, detail) { buildSlots(detail, date) }
    val booked = remember(date) { availability.bookedTimes(date) }
    val now = LocalTime.now()

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.White)
            // 아래 화면으로 터치가 새지 않게 막는다.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    ) {
        // 상단 바: 뒤로가기 + 가운데 제목
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Icon(
                Icons.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.hospital_detail_back),
                modifier = Modifier.align(Alignment.CenterStart).size(24.dp).clickable(onClick = onBack),
            )
            Text(
                stringResource(R.string.appointment_title),
                modifier = Modifier.align(Alignment.Center),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark,
            )
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.appointment_date_title), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextDark)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ModeButton(stringResource(R.string.appointment_today), mode == VisitMode.TODAY, Modifier.weight(1f)) {
                    mode = VisitMode.TODAY; selectedTime = null; asap = false
                }
                ModeButton(stringResource(R.string.appointment_reserve), mode == VisitMode.RESERVE, Modifier.weight(1f)) {
                    mode = VisitMode.RESERVE; selectedTime = null; asap = false
                }
            }

            if (mode == VisitMode.RESERVE) {
                Spacer(Modifier.height(24.dp))
                Text(stringResource(R.string.appointment_reserve), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextDark)
                Spacer(Modifier.height(14.dp))
                Text(
                    stringResource(R.string.appointment_month, reservationDates.first().monthValue),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextDark,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    reservationDates.forEachIndexed { index, d ->
                        DateCell(
                            label = if (index == 0) stringResource(R.string.appointment_tomorrow)
                            else d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN),
                            day = d.dayOfMonth,
                            enabled = availability.isDayAvailable(d),
                            selected = d.toString() == selectedDate,
                            modifier = Modifier.weight(1f),
                        ) { selectedDate = d.toString(); selectedTime = null; asap = false }
                    }
                }
            }

            Spacer(Modifier.height(28.dp))
            Text(stringResource(R.string.appointment_available_times), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextDark)
            Spacer(Modifier.height(14.dp))

            val morning = slots.filter { it.isBefore(LocalTime.NOON) }
            val afternoon = slots.filter { !it.isBefore(LocalTime.NOON) }
            if (slots.isEmpty()) {
                Text(stringResource(R.string.appointment_no_slots), fontSize = 14.sp, color = SlotText)
            }
            fun available(t: LocalTime) = t !in booked && !(date == today && !t.isAfter(now))
            if (morning.isNotEmpty()) {
                TimeGroup(stringResource(R.string.appointment_morning), morning, ::available, selectedTime) { selectedTime = it.toString(); asap = false }
            }
            if (afternoon.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                TimeGroup(stringResource(R.string.appointment_afternoon), afternoon, ::available, selectedTime) { selectedTime = it.toString(); asap = false }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.clickable { asap = !asap; if (asap) selectedTime = null },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = asap,
                    onCheckedChange = { asap = it; if (it) selectedTime = null },
                    modifier = Modifier.size(32.dp),
                    colors = CheckboxDefaults.colors(checkedColor = Red, uncheckedColor = SlotBorder),
                )
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.appointment_asap), fontSize = 13.sp, color = SlotText)
            }
            Spacer(Modifier.height(20.dp))
        }

        // 맨 아래 고정: 진료비 결제
        Column(Modifier.fillMaxWidth().background(Color.White)) {
            Divider(color = Color(0xFFF1F3F4))
            OutlineButton(
                stringResource(R.string.appointment_pay), null, Red, Red,
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
                // 진료 시간을 고르거나 "가능한 빨리"를 체크하기 전에는 비활성(회색)이고 눌러도 넘어가지 않는다.
                enabled = selectedTime != null || asap,
                onClick = onProceedToPayment,
            )
        }
    }
}

@Composable
private fun ModeButton(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (selected) Red else SlotText
    Box(
        modifier
            .clip(RoundedCornerShape(28.dp))
            .border(1.dp, if (selected) Red else SlotBorder, RoundedCornerShape(28.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun DateCell(label: String, day: Int, enabled: Boolean, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val textColor = when {
        !enabled -> DisabledText
        selected -> Red
        else -> SlotText
    }
    Column(
        modifier
            .clip(shape)
            .then(if (enabled) Modifier.border(1.dp, if (selected) Red else SlotBorder, shape) else Modifier.background(DisabledFill))
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, fontSize = 12.sp, color = textColor, maxLines = 1)
        Spacer(Modifier.height(6.dp))
        Text(day.toString(), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = textColor)
    }
}

@Composable
private fun TimeGroup(
    title: String,
    times: List<LocalTime>,
    isAvailable: (LocalTime) -> Boolean,
    selected: String?,
    onSelect: (LocalTime) -> Unit,
) {
    Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextDark)
    Spacer(Modifier.height(10.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        times.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { time ->
                    TimeSlot(time, isAvailable(time), time.toString() == selected, Modifier.weight(1f)) { onSelect(time) }
                }
                // 마지막 줄이 3칸보다 적으면 빈 칸으로 채워 너비를 맞춘다.
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun TimeSlot(time: LocalTime, enabled: Boolean, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val label = String.format(Locale.US, "%02d : %02d", time.hour, time.minute)
    Box(
        modifier
            .height(42.dp)
            .clip(shape)
            .then(
                if (enabled) Modifier.border(1.dp, if (selected) Red else SlotBorder, shape).clickable(onClick = onClick)
                else Modifier.background(DisabledFill),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = when {
                !enabled -> DisabledText
                selected -> Red
                else -> SlotText
            },
        )
    }
}

/**
 * [date]의 진료시간에서 30분 간격 시작 시각을 만든다. 점심시간과 겹치는 칸과 마감 시각을 넘기는 칸은 뺀다.
 * 예) 09:00~18:00, 점심 12:40~14:00 → 09:00 … 12:00, 14:00 … 17:30
 */
private fun buildSlots(detail: HospitalDetail, date: LocalDate): List<LocalTime> {
    val day: DayHours = detail.weeklyHours.getOrNull(date.dayOfWeek.value - 1) ?: return emptyList()
    val open = day.open?.let(LocalTime::parse) ?: return emptyList()
    val close = day.close?.let(LocalTime::parse) ?: return emptyList()
    val lunchStart = detail.lunchStart?.let(LocalTime::parse)
    val lunchEnd = detail.lunchEnd?.let(LocalTime::parse)
    val result = mutableListOf<LocalTime>()
    var start = open
    while (!start.plusMinutes(SlotMinutes).isAfter(close)) {
        val end = start.plusMinutes(SlotMinutes)
        val overlapsLunch = lunchStart != null && lunchEnd != null && start.isBefore(lunchEnd) && end.isAfter(lunchStart)
        if (!overlapsLunch) result += start
        start = end
    }
    return result
}
