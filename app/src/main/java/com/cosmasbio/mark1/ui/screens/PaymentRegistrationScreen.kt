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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.ui.LightStatusBarEffect

private val Red = Color(0xFFFF2D55)
private val TextDark = Color(0xFF1F2427)
private val BorderGray = Color(0xFF9A9FA4)
private val TextGray = Color(0xFF55595D)
private val DisabledText = Color(0xFFA8ADB2)
private val DisabledBorder = Color(0xFFC9CDD1)
private val BandColor = Color(0xFFEAF1F8)

private val TermTitles = listOf(
    R.string.payment_term_personal,
    R.string.payment_term_sensitive,
    R.string.payment_term_unique_id,
    R.string.payment_term_payment_info,
)

private enum class PayMethod { CARD, KAKAO_PAY }

/**
 * 결제 등록 화면. 처음에는 아무 결제 방법도 선택되어 있지 않고, 누르면 선택(빨간색)된다.
 * 맨 아래 버튼 문구는 상태에 따라 바뀐다.
 *  - 아무것도 선택 안 함: "결제 수단을 선택해주세요" (비활성)
 *  - 결제 방법 선택: "결제하기" (필수 약관에 모두 동의해야 활성)
 *  - "결제수단 등록하기"를 누름: "결제 수단을 등록해주세요" (비활성)
 * "결제하기"를 누르면 [onPaid]로 결제 완료 화면으로 넘어간다(실제 결제는 아직 연결하지 않았다).
 * 결제수단 등록과 약관 상세도 아직 연결하지 않았다.
 */
@Composable
fun PaymentRegistrationScreen(onBack: () -> Unit, onPaid: () -> Unit) {
    BackHandler(onBack = onBack)
    LightStatusBarEffect()
    val context = LocalContext.current
    val comingSoon = { Toast.makeText(context, R.string.hospital_detail_coming_soon, Toast.LENGTH_SHORT).show() }

    // 처음에는 아무 방법도 선택하지 않는다. 누르면 선택된다.
    var method by rememberSaveable { mutableStateOf<PayMethod?>(null) }
    // "결제수단 등록하기"를 눌러 등록 모드가 되었는지.
    var registering by rememberSaveable { mutableStateOf(false) }
    // 약관별 동의 여부를 "0101" 같은 문자열로 저장한다(화면 회전 등에서도 유지).
    var agreed by rememberSaveable { mutableStateOf(TermTitles.joinToString("") { "0" }) }
    val allAgreed = agreed.all { it == '1' }
    // 결제 방법(또는 등록 모드)이 바뀌면 이미 동의한 필수 약관을 모두 해제한다. 같은 방법을 다시 누르면 그대로 둔다.
    fun changeSelection(newMethod: PayMethod?, newRegistering: Boolean) {
        if (newMethod != method || newRegistering != registering) {
            agreed = TermTitles.joinToString("") { "0" }
        }
        method = newMethod
        registering = newRegistering
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.White)
            // 아래 화면으로 터치가 새지 않게 막는다.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    ) {
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Icon(
                Icons.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.hospital_detail_back),
                modifier = Modifier.align(Alignment.CenterStart).size(24.dp).clickable(onClick = onBack),
            )
            Text(
                stringResource(R.string.payment_title),
                modifier = Modifier.align(Alignment.Center),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark,
            )
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 20.dp)) {
                Text(stringResource(R.string.payment_register_headline), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextDark)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(Red), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PriorityHigh, null, tint = Color.White, modifier = Modifier.size(12.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.payment_register_warning), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Red)
                }
            }
            Box(Modifier.fillMaxWidth().height(8.dp).background(BandColor))

            // 결제 방법
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 24.dp)) {
                Text(stringResource(R.string.payment_method_title), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextDark)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MethodButton(stringResource(R.string.payment_method_card), method == PayMethod.CARD, Modifier.weight(1f)) {
                        changeSelection(PayMethod.CARD, false)
                    }
                    MethodButton(stringResource(R.string.payment_method_kakaopay), method == PayMethod.KAKAO_PAY, Modifier.weight(1f)) {
                        changeSelection(PayMethod.KAKAO_PAY, false)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(
                        Modifier
                            .fillMaxWidth(0.62f)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, if (registering) Red else BorderGray, RoundedCornerShape(12.dp))
                            // 등록하기를 누르면 결제 방법 선택은 풀리고 등록 모드가 된다. 실제 등록은 아직 연결하지 않았다.
                            .clickable { changeSelection(null, true) }
                            .padding(vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(24.dp).clip(CircleShape).background(Color(0xFF6F787E)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(stringResource(R.string.payment_add_method), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (registering) Red else TextDark)
                    }
                }
            }

            // 필수 약관
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 32.dp, bottom = 24.dp)) {
                Text(stringResource(R.string.payment_terms_title), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextDark)
                Spacer(Modifier.height(10.dp))
                TermRow(
                    title = stringResource(R.string.payment_term_all),
                    checked = allAgreed,
                    bold = true,
                    showChevron = false,
                    onCheckedChange = { checked -> agreed = TermTitles.joinToString("") { if (checked) "1" else "0" } },
                    onChevronClick = {},
                )
                TermTitles.forEachIndexed { index, titleRes ->
                    TermRow(
                        title = stringResource(titleRes),
                        checked = agreed[index] == '1',
                        bold = false,
                        showChevron = true,
                        onCheckedChange = { checked ->
                            agreed = agreed.toCharArray().also { it[index] = if (checked) '1' else '0' }.concatToString()
                        },
                        onChevronClick = comingSoon,
                    )
                }
            }
        }

        // 맨 아래 고정: 결제 방법을 고르고 필수 약관에 모두 동의해야 "결제하기"가 활성화된다.
        val enabled = method != null && !registering && allAgreed
        val label = when {
            registering -> R.string.payment_register_first
            method == null -> R.string.payment_select_method
            else -> R.string.payment_pay
        }
        Column(Modifier.fillMaxWidth().background(Color.White)) {
            Divider(color = Color(0xFFF1F3F4))
            Box(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .border(1.dp, if (enabled) Red else DisabledBorder, RoundedCornerShape(28.dp))
                    .then(if (enabled) Modifier.clickable(onClick = onPaid) else Modifier)
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(label),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled) Red else DisabledText,
                )
            }
        }
    }
}

@Composable
private fun MethodButton(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .clip(shape)
            .border(1.dp, if (selected) Red else BorderGray, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (selected) Red else TextGray)
    }
}

@Composable
private fun TermRow(
    title: String,
    checked: Boolean,
    bold: Boolean,
    showChevron: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onChevronClick: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clickable { onCheckedChange(!checked) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.size(32.dp),
                colors = CheckboxDefaults.colors(checkedColor = Red, uncheckedColor = BorderGray),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                title,
                fontSize = if (bold) 17.sp else 14.sp,
                fontWeight = FontWeight.Bold,
                color = TextDark,
            )
        }
        if (showChevron) {
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = TextDark,
                modifier = Modifier.size(24.dp).clickable(onClick = onChevronClick),
            )
        }
    }
}
