package com.cosmasbio.mark1.ui.screens

import android.widget.Toast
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
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PriorityHigh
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.ui.LightStatusBarEffect
import com.cosmasbio.mark1.data.remote.ConsultationInfo
import java.util.Locale

private val Blue = Color(0xFF4A7DFF)
private val Red = Color(0xFFFF2D55)
private val TextDark = Color(0xFF1F2427)
private val TextGray = Color(0xFF6F787E)
private val FieldBorder = Color(0xFFC9D8F5)
private val FieldBackground = Color(0xFFF7FAFF)
private val NoticeBackground = Color(0xFFEEF4FD)

private const val SymptomMaxLength = 200
private const val PhotoMaxCount = 5

/**
 * 진료 신청 화면. 진단 목록·상세 진단 정보(펼치고 접기), 증상 입력, 참고 사진, 법률 안내와
 * 맨 아래 고정된 "다음" 버튼으로 이루어진다.
 */
@Composable
fun ConsultationRequestScreen(info: ConsultationInfo, onBack: () -> Unit, onProceed: () -> Unit) {
    BackHandler(onBack = onBack)
    LightStatusBarEffect()
    val context = LocalContext.current
    var diagnosesExpanded by rememberSaveable { mutableStateOf(false) }
    var detailsExpanded by rememberSaveable { mutableStateOf(false) }
    var symptoms by rememberSaveable { mutableStateOf("") }
    // "다음"을 누르면 처방 불가 · 진료 제한 안내 팝업을 먼저 보여준다.
    var showNoticeDialog by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.White)
            .imePadding()
            // 아래 화면으로 터치가 새지 않게 막는다.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    ) {
        // 상단 바
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.hospital_detail_back),
                modifier = Modifier.size(24.dp).clickable(onClick = onBack),
            )
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(R.string.consultation_choose_other),
                fontSize = 13.sp,
                color = TextGray,
                modifier = Modifier.clickable(onClick = onBack),
            )
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // 진단 목록 N건
            ExpandableHeader(
                title = stringResource(R.string.consultation_diagnoses_title, info.diagnoses.size),
                expanded = diagnosesExpanded,
                onToggle = { diagnosesExpanded = !diagnosesExpanded },
            )
            if (diagnosesExpanded) {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    info.diagnoses.forEach { item ->
                        val color = if (item.detected) Red else Blue
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(item.name, fontSize = 14.sp, color = TextGray, modifier = Modifier.weight(1f))
                            Text(
                                formatValue(item.valueNgMl) + " ng/mL",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = color,
                            )
                            Spacer(Modifier.width(16.dp))
                            Text(
                                stringResource(if (item.detected) R.string.consultation_detected else R.string.consultation_not_detected),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = color,
                                modifier = Modifier.width(46.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            // 상세 진단 정보
            ExpandableHeader(
                title = stringResource(R.string.consultation_details_title),
                expanded = detailsExpanded,
                onToggle = { detailsExpanded = !detailsExpanded },
            )
            if (detailsExpanded) DetailInfo(info)

            // 상세 증상
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 24.dp)) {
                Text(stringResource(R.string.consultation_symptoms_title), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextDark)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.consultation_symptoms_subtitle), fontSize = 13.sp, color = TextGray)
                Spacer(Modifier.height(14.dp))
                SymptomField(symptoms) { symptoms = it.take(SymptomMaxLength) }
            }

            // 참고 사진
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 32.dp)) {
                Text(stringResource(R.string.consultation_photos_title), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextDark)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.consultation_photos_subtitle), fontSize = 13.sp, color = TextGray)
                Spacer(Modifier.height(14.dp))
                Column(
                    Modifier
                        .size(100.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(FieldBackground)
                        .border(1.dp, FieldBorder, RoundedCornerShape(14.dp))
                        // 사진 첨부는 아직 연결하지 않았다.
                        .clickable { Toast.makeText(context, R.string.hospital_detail_coming_soon, Toast.LENGTH_SHORT).show() },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Rounded.PhotoCamera, null, tint = TextGray, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.height(4.dp))
                    Text("0 / $PhotoMaxCount", fontSize = 12.sp, color = TextGray)
                }
            }

            // 법률 안내
            Spacer(Modifier.height(36.dp))
            LegalNotice()
        }

        // 맨 아래 고정: 다음
        Box(Modifier.fillMaxWidth().background(Color.White)) {
            OutlineButton(
                stringResource(R.string.consultation_next), null, Blue, Blue,
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
            ) { showNoticeDialog = true }
        }
    }

    if (showNoticeDialog) {
        PrescriptionNoticeDialog(
            onDismiss = { showNoticeDialog = false },
            onConfirm = {
                showNoticeDialog = false
                // 안내를 확인하면 진료 날짜·시간을 고르는 화면으로 넘어간다.
                onProceed()
            },
        )
    }
}

/**
 * 진료 신청 전에 처방이 불가한 약과 진료가 제한될 수 있는 경우를 알려주는 팝업.
 * "확인"을 누르면 닫히고 다음 화면으로 넘어간다. 바깥을 누르거나 뒤로가기를 해도 닫히지만 넘어가지는 않는다.
 */
@Composable
private fun PrescriptionNoticeDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White)
                .padding(horizontal = 20.dp, vertical = 24.dp),
        ) {
            NoticeSection(
                title = stringResource(R.string.consultation_notice_title_1),
                lines = listOf(stringResource(R.string.consultation_notice_body_1)),
            )
            Spacer(Modifier.height(18.dp))
            NoticeSection(
                title = stringResource(R.string.consultation_notice_title_2),
                lines = listOf(
                    stringResource(R.string.consultation_notice_body_2a),
                    stringResource(R.string.consultation_notice_body_2b),
                ),
            )
            Spacer(Modifier.height(24.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Blue)
                    .clickable(onClick = onConfirm)
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.consultation_notice_confirm), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun NoticeSection(title: String, lines: List<String>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(Red), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PriorityHigh, null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextDark)
    }
    Spacer(Modifier.height(8.dp))
    Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        lines.forEach { line ->
            Row {
                Text("•", fontSize = 13.sp, color = TextGray, modifier = Modifier.padding(end = 6.dp))
                Text(line, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextGray, lineHeight = 19.sp)
            }
        }
    }
}

@Composable
private fun ExpandableHeader(title: String, expanded: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 20.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextDark, modifier = Modifier.weight(1f))
        Icon(
            if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = TextDark,
            modifier = Modifier.size(26.dp),
        )
    }
}

@Composable
private fun DetailInfo(info: ConsultationInfo) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        InfoGroup(stringResource(R.string.consultation_group_product)) {
            InfoRow(stringResource(R.string.consultation_reader), info.readerModel) {
                Icon(Icons.Rounded.ChevronRight, null, tint = TextDark, modifier = Modifier.size(20.dp))
            }
            InfoRow(stringResource(R.string.consultation_kit), info.kitModel) {
                Icon(Icons.Rounded.ChevronRight, null, tint = TextDark, modifier = Modifier.size(20.dp))
            }
            InfoRow(stringResource(R.string.consultation_location), info.diagnosisLocation) {
                Icon(Icons.Rounded.LocationOn, null, tint = TextDark, modifier = Modifier.size(18.dp))
            }
        }
        InfoGroup(stringResource(R.string.consultation_group_person)) {
            InfoRow(stringResource(R.string.consultation_name), info.patientName)
            InfoRow(stringResource(R.string.consultation_age), info.patientAge.toString())
            InfoRow(stringResource(R.string.consultation_email), info.patientEmail)
            InfoRow(stringResource(R.string.consultation_phone), info.patientPhone)
            InfoRow(stringResource(R.string.consultation_address), info.patientAddress)
        }
        InfoGroup(stringResource(R.string.consultation_group_company)) {
            InfoRow(stringResource(R.string.consultation_company_name), info.companyName)
            InfoRow(stringResource(R.string.consultation_vehicle_type), info.vehicleType)
            InfoRow(stringResource(R.string.consultation_vehicle_number), info.vehicleNumber)
        }
    }
}

@Composable
private fun InfoGroup(title: String, content: @Composable () -> Unit) {
    Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextDark, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
}

@Composable
private fun InfoRow(label: String, value: String, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, color = TextGray, modifier = Modifier.width(96.dp))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextDark, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        if (trailing != null) {
            Spacer(Modifier.width(4.dp))
            trailing()
        }
    }
}

@Composable
private fun SymptomField(value: String, onValueChange: (String) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(FieldBackground)
            .border(1.dp, FieldBorder, RoundedCornerShape(14.dp))
            .padding(16.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth().height(96.dp),
            textStyle = TextStyle(fontSize = 14.sp, color = TextDark, lineHeight = 20.sp),
            cursorBrush = SolidColor(TextDark),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            stringResource(R.string.consultation_symptoms_hint),
                            fontSize = 12.sp,
                            color = Color(0xFF9AA3A9),
                            lineHeight = 18.sp,
                        )
                    }
                    inner()
                }
            },
        )
        Text(
            "${value.length} / $SymptomMaxLength",
            fontSize = 12.sp,
            color = TextGray,
            modifier = Modifier.align(Alignment.End),
        )
    }
}

@Composable
private fun LegalNotice() {
    Column(Modifier.fillMaxWidth().background(NoticeBackground).padding(horizontal = 20.dp, vertical = 20.dp)) {
        Text(stringResource(R.string.consultation_legal_title_1), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextDark)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.consultation_legal_body_1), fontSize = 12.sp, color = TextGray, lineHeight = 18.sp)
        Spacer(Modifier.height(8.dp))
        Row {
            Text("•", fontSize = 12.sp, color = TextGray, modifier = Modifier.padding(end = 6.dp))
            Text(stringResource(R.string.consultation_legal_body_2), fontSize = 12.sp, color = TextGray, lineHeight = 18.sp)
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.consultation_legal_title_2), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextDark)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.consultation_legal_body_3, stringResource(R.string.app_name)),
            fontSize = 12.sp,
            color = TextGray,
            lineHeight = 18.sp,
        )
    }
}

/** 0 은 "0", 그 외는 소수점 둘째 자리까지("0.11"). */
private fun formatValue(value: Double): String =
    if (value == 0.0) "0" else String.format(Locale.US, "%.2f", value)
