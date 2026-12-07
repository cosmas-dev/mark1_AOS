package com.cosmasbio.mark1.data

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.data.repository.ExamRepository
import com.cosmasbio.mark1.model.AnalysisReport
import com.cosmasbio.mark1.model.CaptureResult
import com.cosmasbio.mark1.model.ExamHistoryQuery
import com.cosmasbio.mark1.model.LegacyTSignal
import com.cosmasbio.mark1.model.PersonInfo
import com.cosmasbio.mark1.model.legacyTSignal
import com.cosmasbio.mark1.ui.screens.DiagnosisReportScreen
import com.cosmasbio.mark1.ui.theme.DesignScale
import com.cosmasbio.mark1.ui.theme.IotAppTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LegacyHistoryTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, Mark1Database::class.java).build()
    private val repo = ExamRepository(db)
    private val line = AnalysisReport(channelName = "green", cPosition = 12, tPosition = 24)

    @After fun close() = db.close()

    private suspend fun save(id: String, analysis: AnalysisReport?, at: Long = 1000L) {
        repo.saveExam(PersonInfo(), CaptureResult(captureId = id, capturedAtMillis = at), analysis, "test-reader")
    }

    @Test fun historyPreservesStoredFlagsAndMissingAnalyses() = runBlocking {
        val cases = listOf(
            Triple("detected", line.copy(tDetected = true), LegacyTSignal.DETECTED),
            Triple("weak", line.copy(tWeak = true), LegacyTSignal.WEAK),
            Triple("not-detected", line.copy(tPosition = null), LegacyTSignal.NOT_DETECTED),
            Triple("native-no-peaks", AnalysisReport(channelName = "단일라인_그레이"), LegacyTSignal.NOT_DETECTED),
            Triple("missing", null, LegacyTSignal.NO_ANALYSIS),
            Triple("unknown", AnalysisReport(), LegacyTSignal.UNAVAILABLE),
            Triple("demo", line.copy(channelName = "DEMO", tDetected = true), LegacyTSignal.UNAVAILABLE),
            Triple("dot", AnalysisReport(channelName = "DOT_INT8", tDetected = true), LegacyTSignal.UNAVAILABLE),
            Triple("conflicting", line.copy(tDetected = true, tWeak = true), LegacyTSignal.UNAVAILABLE),
        )
        for ((id, analysis) in cases) save(id, analysis)
        val before = cases.associate { (id) -> id to repo.analysisOf(id) }
        repeat(2) {
            val rows = repo.examHistory(ExamHistoryQuery(), MutableStateFlow(1)).first().rows
            assertEquals(cases.size, rows.size)
            val indexed = rows.associateBy { it.captureId }
            for ((id, analysis, expected) in cases) {
                val row = indexed.getValue(id)
                assertEquals(id, expected, row.legacyTSignal())
                assertEquals(id, analysis?.tDetected, row.tDetected)
                assertEquals(id, analysis?.tWeak, row.tWeak)
                assertEquals(id, before[id], repo.analysisOf(id))
            }
        }
    }

    @Test fun reportShowsMissingAnalysisThenUpdatesToWeakSignal() {
        runBlocking { save("report", null) }
        compose.setContent {
            IotAppTheme {
                DesignScale {
                    DiagnosisReportScreen(repo::examHistory, 1000L, {}, {}, {}, {}, {}, {}, {})
                }
            }
        }
        val missing = context.getString(R.string.history_no_analysis)
        val weak = context.getString(R.string.history_signal_weak)
        fun awaitText(text: String) {
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
            }
        }
        awaitText(missing)
        compose.onNodeWithText(context.getString(R.string.history_t_signal)).assertExists()
        compose.onNodeWithText(context.getString(R.string.history_signal_not_detected)).assertDoesNotExist()

        // Use the saved layout of a weak legacy record to exercise Room invalidation on the visible card.
        runBlocking {
            val fixture = "weak-template"
            save(fixture, line.copy(tWeak = true), at = 3 * 86_400_000L)
            val analysis = requireNotNull(repo.analysisOf(fixture))
            db.analysisDao().upsert(analysis.copy(analysisId = "report-analysis", captureId = "report"))
        }
        awaitText(weak)
        compose.onNodeWithText(missing).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.history_signal_not_detected)).assertDoesNotExist()
    }
}
