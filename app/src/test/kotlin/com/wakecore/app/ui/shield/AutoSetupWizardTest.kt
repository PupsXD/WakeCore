package com.wakecore.app.ui.shield

import com.wakecore.app.service.ShieldStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoSetupWizardTest {
    private fun status(
        exact: Boolean = false, notifications: Boolean = false, fullscreen: Boolean = false,
        battery: Boolean = false, accessibility: Boolean = false, admin: Boolean = false, camera: Boolean = false,
    ) = ShieldStatus(exact, notifications, fullscreen, battery, accessibility, admin, camera)

    @Test fun samsungOrderIncludesOneUiAfterFirstFour() {
        assertEquals(listOf(SetupStep.NOTIFICATIONS, SetupStep.EXACT_ALARMS, SetupStep.FULL_SCREEN_INTENT,
            SetupStep.BATTERY_UNRESTRICTED, SetupStep.SAMSUNG_ONE_UI_BATTERY),
            SetupStepPlanner.missingSteps(status(), true, false, false, false))
    }

    @Test fun androidDoesNotIncludeSamsungStep() {
        assertEquals(4, SetupStepPlanner.missingSteps(status(), false, false, false, false).size)
    }

    @Test fun samsungManufacturerIsCaseInsensitive() {
        assertTrue(isSamsungManufacturer("Samsung"))
        assertTrue(isSamsungManufacturer("SAMSUNG"))
        assertFalse(isSamsungManufacturer("Google"))
    }

    @Test fun cameraOnlyWhenRequired() {
        assertFalse(SetupStep.CAMERA in SetupStepPlanner.missingSteps(status(), false, false, false, false))
        assertTrue(SetupStep.CAMERA in SetupStepPlanner.missingSteps(status(), false, false, false, true))
    }

    @Test fun skippedStepsAreRemovedWithoutDuplicates() {
        val result = SetupStepPlanner.missingSteps(status(), true, false, true, true, setOf(SetupStep.NOTIFICATIONS, SetupStep.CAMERA))
        assertFalse(SetupStep.NOTIFICATIONS in result)
        assertFalse(SetupStep.CAMERA in result)
        assertEquals(result.size, result.toSet().size)
        assertEquals(6, result.size)
    }

    @Test fun allGrantedHasNoMissingStepsAndCriticalStateIsReady() {
        val all = status(true, true, true, true, true, true, true)
        assertTrue(SetupStepPlanner.missingSteps(all, true, true, true, true).isEmpty())
        assertFalse(SetupStepPlanner.hasCriticalMissing(all, true))
    }
}
