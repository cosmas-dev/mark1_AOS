package com.cosmasbio.mark1.data

import android.Manifest
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.data.repository.ExamRepository
import com.cosmasbio.mark1.model.PersonInfo
import com.cosmasbio.mark1.ui.screens.AddDiagnosisDetailsScreen
import com.cosmasbio.mark1.ui.screens.DiagnosisDetailsInput
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Uses the emulator's injected GPS fix, the actual platform location API and Geocoder. */
class RegistrationLocationScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun fetchLocationAndRegister() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val automation = instrumentation.uiAutomation
        automation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_FINE_LOCATION)
        automation.grantRuntimePermission(context.packageName, Manifest.permission.ACCESS_COARSE_LOCATION)
        var submitted: DiagnosisDetailsInput? = null
        compose.setContent {
            AddDiagnosisDetailsScreen(onClose = {}, onRegister = { submitted = it })
        }
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Location Check")
        // Dismiss the IME before checking the expanded two-line location field.
        compose.onNodeWithText("New Registration").performTouchInput { click() }
        compose.onNodeWithText(context.getString(R.string.registration_location_region)).performScrollTo()
        try {
            compose.waitUntil(30_000) {
                compose.onAllNodesWithText("Suwon", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            compose.onRoot().printToLog("RegistrationLocationUiTest")
            automation.takeScreenshot()?.let { image ->
                File(context.cacheDir, "registration-location-check.png").outputStream().use {
                    image.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                image.recycle()
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Suwon", substring = true).performScrollTo()
        compose.waitUntil(5_000) {
            runCatching { compose.onNodeWithText("Suwon", substring = true).assertIsDisplayed() }.isSuccess
        }
        compose.onNodeWithText("Get current location").assertDoesNotExist()
        compose.onNodeWithText("Latitude").assertDoesNotExist()
        compose.onNodeWithText("Longitude").assertDoesNotExist()
        compose.onAllNodesWithText("37.263", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("127.028", substring = true).assertCountEquals(0)
        // Allow address lookup / the coordinates-only fallback to finish before saving.
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(context.getString(R.string.registration_location_loading))
                .fetchSemanticsNodes().isEmpty()
        }
        automation.takeScreenshot()?.let { image ->
            File(context.cacheDir, "registration-location.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            image.recycle()
        }
        compose.onNodeWithText(context.getString(R.string.add_diag_details_button_register)).performClick()
        compose.runOnIdle {
            val location = requireNotNull(submitted?.registrationLocation)
            assertEquals(37.2636, location.latitude, 0.00001)
            assertEquals(127.0286, location.longitude, 0.00001)
            assertTrue(location.capturedAt > 0)
        }
        val db = Room.inMemoryDatabaseBuilder(context, Mark1Database::class.java).build()
        try { runBlocking {
            val repo = ExamRepository(db)
            val input = requireNotNull(submitted)
            val id = repo.registerPerson(PersonInfo(name = input.name, registrationLocation = input.registrationLocation))
            assertEquals(input.registrationLocation, repo.personInfo(id)!!.registrationLocation)
        } } finally { db.close() }
    }
}
