package com.cosmasbio.mark1.analyzer

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.cosmasbio.mark1.BuildConfig
import kotlinx.coroutines.launch

/**
 * 디버그 전용 화면. 열면 바로 dot_dataset 이미지를 앱 DB 로 넣고 진행 상황을 보여 준다.
 * 데모 앱(OFFLINE_DEMO)에서만 동작한다.
 *
 *   adb shell am start -n com.cosmasbio.mark1.demo/com.cosmasbio.mark1.analyzer.DotSeedActivity
 */
class DotSeedActivity : ComponentActivity() {
    private var progress by mutableStateOf<DotDatasetSeeder.Progress?>(null)
    private var blocked by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        blocked = !BuildConfig.OFFLINE_DEMO
        setContent {
            MaterialTheme {
                Column(Modifier.fillMaxSize().padding(24.dp)) {
                    Text("dot_dataset → 앱 DB", style = MaterialTheme.typography.titleLarge)
                    val p = progress
                    when {
                        blocked -> Text("데모 앱에서만 실행할 수 있습니다.")
                        p == null -> Text("시작하는 중…")
                        else -> {
                            Text("${p.done} / ${p.total}")
                            Text("저장 ${p.saved} · 건너뜀 ${p.skipped} · 실패 ${p.failed}")
                            Text(p.message)
                        }
                    }
                }
            }
        }
        if (!blocked) {
            lifecycleScope.launch {
                progress = DotDatasetSeeder.run(this@DotSeedActivity) { progress = it }
            }
        }
    }
}
