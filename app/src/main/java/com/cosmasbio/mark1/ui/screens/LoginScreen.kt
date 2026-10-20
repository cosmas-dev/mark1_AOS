package com.cosmasbio.mark1.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fingerprint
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.model.LoginUiState

private val LoginInk = Color(0xFF16181A)
private val LoginLabel = Color(0xFF7C8287)
private val LoginFieldBorder = Color(0xFFE3E7EA)
private val LoginDisabledBg = Color(0xFFE9EEF2)
private val LoginDisabledText = Color(0xFF9AA3AA)
private val LoginCheckBlue = Color(0xFF4360C5)
private val LoginError = Color(0xFFE0403F)

@Composable
fun LoginScreen(
    uiState: LoginUiState,
    onBack: () -> Unit,
    onSubmit: (email: String, password: String, saveBiometric: Boolean) -> Unit,
    onClearError: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    recentEmails: List<String> = emptyList(),
    onRemoveRecentEmail: (String) -> Unit = {},
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var saveBiometric by rememberSaveable { mutableStateOf(false) }
    var emailFocused by remember { mutableStateOf(false) }

    val biometric = rememberBiometricLoginController()
    val emailValid = remember(email) { isValidEmail(email) }
    val canSubmit = email.isNotBlank() && password.isNotBlank() && !uiState.submitting

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val biometricClearedMessage = stringResource(R.string.login_biometric_cleared_message)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                })
            },
    ) {
        LoginHeader(onBack = onBack)

        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(20.dp))

            LoginField(
                label = stringResource(R.string.login_email_label),
                value = email,
                onValueChange = {
                    email = it.trim()
                    if (uiState.error != null) onClearError()
                },
                keyboardType = KeyboardType.Email,
                onFocusChange = { emailFocused = it },
                onClear = {
                    email = ""
                    if (uiState.error != null) onClearError()
                },
                trailing = {
                    if (emailValid) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = stringResource(R.string.login_email_available_desc),
                            tint = LoginCheckBlue,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                },
            )

            // 이메일 칸을 누르면 이 기기에서 로그인했던 이메일을 보여준다(입력하면 일치하는 것만).
            val suggestions = remember(recentEmails, email) {
                recentEmails.filter { it.contains(email, ignoreCase = true) && !it.equals(email, ignoreCase = true) }
            }
            if (emailFocused && suggestions.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                RecentEmailList(
                    emails = suggestions,
                    onPick = {
                        email = it
                        if (uiState.error != null) onClearError()
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    },
                    onRemove = onRemoveRecentEmail,
                )
            }

            Spacer(Modifier.height(18.dp))

            LoginField(
                label = stringResource(R.string.login_password_label),
                value = password,
                onValueChange = {
                    password = it
                    if (uiState.error != null) onClearError()
                },
                keyboardType = KeyboardType.Password,
                masked = true,
                onClear = {
                    password = ""
                    if (uiState.error != null) onClearError()
                },
            )

            if (uiState.error != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = uiState.error,
                    color = LoginError,
                    fontSize = 13.sp,
                )
            }

            if (biometric.available && !biometric.hasSaved) {
                Spacer(Modifier.height(14.dp))
                SaveBiometricToggle(
                    checked = saveBiometric,
                    onCheckedChange = { saveBiometric = it },
                )
            }

            Spacer(Modifier.height(34.dp))
            AccountHelpLinks()

            Spacer(Modifier.height(28.dp))
            SubmitButton(
                enabled = canSubmit,
                submitting = uiState.submitting,
                onClick = { onSubmit(email, password, saveBiometric) },
            )

            if (biometric.hasSaved) {
                Spacer(Modifier.height(12.dp))
                BiometricLoginButton(
                    email = biometric.savedEmail.orEmpty(),
                    enabled = !uiState.submitting,
                    onClick = {
                        biometric.login(
                            onSuccess = { savedEmail, savedPassword ->
                                email = savedEmail
                                password = savedPassword
                                onSubmit(savedEmail, savedPassword, false)
                            },
                            onError = onShowMessage,
                        )
                    },
                    onClear = {
                        biometric.clear()
                        onShowMessage(biometricClearedMessage)
                    },
                )
            }
        }
    }
}

@Composable
private fun LoginHeader(onBack: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 12.dp)
                .size(40.dp)
                .shadow(6.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = stringResource(R.string.login_back_desc),
                tint = LoginInk,
                modifier = Modifier.size(28.dp),
            )
        }

        Text(
            text = stringResource(R.string.login_title),
            modifier = Modifier.align(Alignment.Center),
            color = LoginInk,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** 이 기기에서 로그인했던 이메일 목록. 항목을 누르면 입력되고, X 를 누르면 목록에서 지운다. */
@Composable
private fun RecentEmailList(
    emails: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .border(1.dp, LoginFieldBorder, RoundedCornerShape(12.dp)),
    ) {
        emails.forEach { saved ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clickable { onPick(saved) }
                    .padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = saved,
                    modifier = Modifier.weight(1f),
                    color = LoginInk,
                    fontSize = 15.sp,
                    maxLines = 1,
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable { onRemove(saved) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.login_recent_email_remove_desc),
                        tint = LoginLabel,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LoginField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    masked: Boolean = false,
    onFocusChange: ((Boolean) -> Unit)? = null,
    onClear: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column {
        Text(text = label, color = LoginLabel, fontSize = 13.sp)
        Spacer(Modifier.height(7.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White)
                .border(1.dp, LoginFieldBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { onFocusChange?.invoke(it.isFocused) },
                textStyle = TextStyle(color = LoginInk, fontSize = 16.sp),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                visualTransformation = if (masked) {
                    PasswordVisualTransformation()
                } else {
                    androidx.compose.ui.text.input.VisualTransformation.None
                },
                cursorBrush = SolidColor(LoginInk),
            )
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
            // 입력된 내용이 있으면 한 번에 지울 수 있는 X 버튼.
            if (onClear != null && value.isNotEmpty()) {
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClear),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.login_clear_field_desc),
                        tint = LoginLabel,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountHelpLinks() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HelpLink(stringResource(R.string.login_find_id)) { /* TODO: 아이디 찾기 */ }
        Text(
            text = "l",
            modifier = Modifier.padding(horizontal = 14.dp),
            color = LoginLabel,
            fontSize = 14.sp,
        )
        HelpLink(stringResource(R.string.login_find_password)) { /* TODO: 비밀번호 찾기 */ }
    }
}

@Composable
private fun HelpLink(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        modifier = Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        ),
        color = LoginInk,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        textDecoration = TextDecoration.Underline,
    )
}

@Composable
private fun SubmitButton(enabled: Boolean, submitting: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(if (enabled) Color.Black else LoginDisabledBg)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (submitting) stringResource(R.string.login_submitting) else stringResource(R.string.login_title),
            color = if (enabled) Color.White else LoginDisabledText,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            textDecoration = TextDecoration.Underline,
        )
    }
}

@Composable
private fun SaveBiometricToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (checked) LoginCheckBlue else Color.Transparent)
                .border(
                    width = 1.5.dp,
                    color = if (checked) LoginCheckBlue else LoginFieldBorder,
                    shape = RoundedCornerShape(6.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.login_save_biometric_toggle),
            color = LoginLabel,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun BiometricLoginButton(
    email: String,
    enabled: Boolean,
    onClick: () -> Unit,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(30.dp))
            .border(1.5.dp, LoginCheckBlue, RoundedCornerShape(30.dp))
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Fingerprint,
            contentDescription = null,
            tint = LoginCheckBlue,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.login_biometric_login_button),
            color = LoginCheckBlue,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
    }

    Spacer(Modifier.height(10.dp))
    Text(
        text = if (email.isBlank()) stringResource(R.string.login_saved_login_clear) else stringResource(R.string.login_saved_email_unlink, email),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClear,
            ),
        color = LoginLabel,
        fontSize = 13.sp,
        textAlign = TextAlign.Center,
    )
}

private fun isValidEmail(value: String): Boolean =
    android.util.Patterns.EMAIL_ADDRESS.matcher(value).matches()
