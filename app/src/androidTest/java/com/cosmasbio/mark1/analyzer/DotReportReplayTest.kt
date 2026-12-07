package com.cosmasbio.mark1.analyzer

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cosmasbio.mark1.model.CaptureResult
import com.cosmasbio.mark1.ui.screens.ReportResultScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DotReportReplayTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun storedReplayIsHiddenFromFreshReportAndHistory() {
        val fresh = mutableStateOf(true)
        compose.setContent {
            ReportResultScreen(
                profileName = "",
                captureResult = CaptureResult(captureId = "report-replay"),
                onBack = {},
                onRestart = {},
                onSaveAndAct = {},
                onOpenResultImage = {},
                onFindDoctor = {},
                showStoredSpotReplay = fresh.value,
            )
        }
        compose.onNodeWithText("4-Spot Detection Results").assertDoesNotExist()
        compose.runOnIdle { fresh.value = false }
        compose.onNodeWithText("4-Spot Detection Results").assertDoesNotExist()
    }
}
