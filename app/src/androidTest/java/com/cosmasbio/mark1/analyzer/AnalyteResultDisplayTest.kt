package com.cosmasbio.mark1.analyzer

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.BuildConfig
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.model.AnalysisReport
import com.cosmasbio.mark1.model.CaptureResult
import com.cosmasbio.mark1.ui.screens.PostTestActionScreen
import com.cosmasbio.mark1.ui.screens.ReportResultScreen
import com.cosmasbio.mark1.ui.screens.SaveCompleteScreen
import com.cosmasbio.mark1.ui.theme.DesignScale
import com.cosmasbio.mark1.ui.theme.IotAppTheme
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test

class AnalyteResultDisplayTest {
    @get:Rule val compose = createComposeRule()

    private fun assertNoAnalyteReading() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(context.getString(R.string.report_analyte_result_unavailable)).assertExists()
        for (sample in listOf("0.3", "21.5", "ng/mL", "N", "P")) {
            compose.onNodeWithText(sample).assertDoesNotExist()
        }
    }

    @Test fun reopeningReportsDoesNotInterpretLegacyOrMissingAnalysis() {
        assumeFalse(BuildConfig.OFFLINE_DEMO)
        val first = CaptureResult(captureId = "first", analysis = AnalysisReport(tDetected = true))
        val second = CaptureResult(captureId = "second")
        val current = mutableStateOf(first)
        compose.setContent {
            IotAppTheme { DesignScale { ReportResultScreen("", current.value, {}, {}, {}, {}, {}) } }
        }
        assertNoAnalyteReading()
        compose.runOnIdle { current.value = second }
        assertNoAnalyteReading()
        compose.runOnIdle { current.value = first }
        assertNoAnalyteReading()
    }

    @Test fun actionAndSaveScreensDoNotSubstituteSampleResults() {
        assumeFalse(BuildConfig.OFFLINE_DEMO)
        val saved = mutableStateOf(false)
        compose.setContent {
            IotAppTheme {
                DesignScale {
                    if (saved.value) SaveCompleteScreen("second", {}, {}, {})
                    else PostTestActionScreen({}, { _, _ -> }, {}, {})
                }
            }
        }
        assertNoAnalyteReading()
        compose.runOnIdle { saved.value = true }
        assertNoAnalyteReading()
    }
}
