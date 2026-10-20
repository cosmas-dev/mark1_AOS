package com.cosmasbio.mark1.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.fragment.app.FragmentActivity

/**
 * 위치 권한 요청 전용 브리지.
 *
 * Compose의 `rememberLauncherForActivityResult(RequestPermission())`는 MainActivity가
 * (BiometricPrompt 때문에) FragmentActivity를 상속하는 상황에서 간헐적으로 크래시한다
 * (androidx 알려진 버그: ActivityResultRegistry가 생성하는 랜덤 requestCode가 16비트를
 * 넘어가면 FragmentActivity.checkForValidRequestCode가 IllegalArgumentException을 던짐).
 * 그래서 고정된 requestCode를 쓰는 옛날 방식(ActivityCompat.requestPermissions +
 * onRequestPermissionsResult)으로 우회한다.
 */
object LocationPermissionBridge {
    private const val REQUEST_CODE = 1001
    private var pendingCallback: ((Boolean) -> Unit)? = null

    fun request(activity: FragmentActivity, onResult: (Boolean) -> Unit) {
        pendingCallback = onResult
        ActivityCompat.requestPermissions(
            activity,
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
            REQUEST_CODE,
        )
    }

    /** MainActivity.onRequestPermissionsResult에서 호출. 이 브리지가 낸 요청이면 true를 반환한다. */
    fun handleResult(requestCode: Int, grantResults: IntArray): Boolean {
        if (requestCode != REQUEST_CODE) return false
        val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
        pendingCallback?.invoke(granted)
        pendingCallback = null
        return true
    }
}
