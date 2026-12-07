package com.cosmasbio.mark1.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.data.location.RegistrationLocationException
import com.cosmasbio.mark1.data.location.RegistrationLocationFailure
import com.cosmasbio.mark1.data.location.RegistrationLocationProvider
import com.cosmasbio.mark1.model.RegistrationLocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun RegistrationLocationSection(
    value: RegistrationLocation?,
    onValueChange: (RegistrationLocation) -> Unit,
    onBusyChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val provider = remember(context) { RegistrationLocationProvider(context) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<RegistrationLocationFailure?>(null) }

    fun fetch() {
        if (busy) return
        busy = true
        error = null
        onBusyChange(true)
        scope.launch {
            try { onValueChange(provider.current()) }
            catch (e: CancellationException) { throw e }
            catch (e: RegistrationLocationException) { error = e.reason }
            catch (_: Exception) { error = RegistrationLocationFailure.UNAVAILABLE }
            finally { busy = false; onBusyChange(false) }
        }
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.values.any { it }) fetch()
        else error = RegistrationLocationFailure.PERMISSION
    }
    fun locateOrRequestPermission() {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED) fetch()
        else permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        locateOrRequestPermission()
    }
    LaunchedEffect(Unit) {
        if (value == null) locateOrRequestPermission()
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LocationValue(stringResource(R.string.registration_location_region), when {
            busy -> stringResource(R.string.registration_location_loading)
            value?.regionName?.isNotBlank() == true -> value.regionName
            value != null -> stringResource(R.string.registration_location_region_unavailable)
            else -> "—"
        })
        error?.let { problem ->
            Text(stringResource(when (problem) {
                RegistrationLocationFailure.PERMISSION -> R.string.registration_location_permission
                RegistrationLocationFailure.DISABLED -> R.string.registration_location_disabled
                RegistrationLocationFailure.UNAVAILABLE -> R.string.registration_location_unavailable
            }), color = Color(0xFF9A3D32), fontSize = 13.sp)
            if (problem == RegistrationLocationFailure.UNAVAILABLE) {
                TextButton(onClick = { locateOrRequestPermission() }) {
                    Text(stringResource(R.string.registration_location_retry))
                }
            } else {
                TextButton(onClick = {
                    val intent = if (problem == RegistrationLocationFailure.DISABLED)
                        Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                    else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    settings.launch(intent)
                }) { Text(stringResource(R.string.registration_location_settings)) }
            }
        }
        if (!busy && error == null && value != null && value.regionName.isBlank()) {
            TextButton(onClick = { locateOrRequestPermission() }) {
                Text(stringResource(R.string.registration_location_retry))
            }
        }
    }
}

@Composable
private fun LocationValue(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = Color(0xFF202326), fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        FieldBox(Modifier.fillMaxWidth(), multiline = true) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    painter = painterResource(R.drawable.registration_location_on),
                    contentDescription = null,
                    tint = Color(0xFF202326),
                    modifier = Modifier.size(24.dp),
                )
                Text(value.ifBlank { "—" }, color = Color(0xFF202326), fontSize = 16.sp,
                    lineHeight = 22.sp, modifier = Modifier.weight(1f),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
