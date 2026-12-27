package com.example

import com.example.builder.AutoBuilderStateMachine
import com.example.builder.AutoBuilderValidationResult
import com.example.builder.AutoBuilderValidator
import com.example.builder.BuilderSnapshot
import com.example.builder.BuilderStage
import com.example.builder.BuilderTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBuilderEngineTest {

    @Test
    fun validator_detectsUpdateAndUpdateVersionCommandsAndRoutesTargets() {
        assertTrue(AutoBuilderValidator.isUpdateOrVersionCommand("Update"))
        assertTrue(AutoBuilderValidator.isUpdateOrVersionCommand("Update Version"))
        assertTrue(AutoBuilderValidator.isUpdateOrVersionCommand("Please update website banner"))
        assertFalse(AutoBuilderValidator.isUpdateOrVersionCommand("Show my orders"))

        assertEquals("Update Version", AutoBuilderValidator.resolveTriggerLabel("Update Version"))
        assertEquals("Update", AutoBuilderValidator.resolveTriggerLabel("Update website hero"))

        assertEquals(true to true, AutoBuilderValidator.resolveTargetsForCommand("Update Version"))
        assertEquals(true to false, AutoBuilderValidator.resolveTargetsForCommand("Update website banner"))
        assertEquals(false to true, AutoBuilderValidator.resolveTargetsForCommand("Update app theme"))
    }

    @Test
    fun websiteBuildValidation_blocksUnsafeUrlsAndMissingPermission() {
        val valid = AutoBuilderValidator.validateWebsiteBuild(
            heroTitle = "Festive Sale",
            bannerUrl = "https://example.com/banner.jpg",
            apiBaseUrl = "https://api.example.com",
            githubOwner = "biswasmahadeb701-glitch",
            githubRepo = "ROCKY-shopping-app",
            hasPermission = true,
            versionCode = 38,
            versionName = "1.0.37"
        )
        assertEquals(AutoBuilderValidationResult.Valid, valid)

        val invalid = AutoBuilderValidator.validateWebsiteBuild(
            heroTitle = "Festive Sale",
            bannerUrl = "http://insecure.example.com/banner.jpg",
            apiBaseUrl = "http://insecure.api.example.com",
            githubOwner = "bad owner!",
            githubRepo = "ROCKY-shopping-app",
            hasPermission = false,
            versionCode = 38,
            versionName = "1.0.37"
        )
        assertTrue(invalid is AutoBuilderValidationResult.Invalid)
        assertTrue((invalid as AutoBuilderValidationResult.Invalid).reasons.size >= 3)
    }

    @Test
    fun applicationBuildValidation_blocksFailedHealthCheckAndMissingPermission() {
        val blocked = AutoBuilderValidator.validateApplicationBuild(
            versionCode = 38,
            versionName = "1.0.37",
            githubOwner = "biswasmahadeb701-glitch",
            githubRepo = "ROCKY-shopping-app",
            hasPermission = true,
            healthCheckPassed = false
        )
        assertTrue(blocked is AutoBuilderValidationResult.Invalid)
        assertTrue(
            (blocked as AutoBuilderValidationResult.Invalid).reasons.any {
                it.contains("health verification failed", ignoreCase = true)
            }
        )
    }

    @Test
    fun stateMachine_blocksDuplicateRunsAndTracksCompletion() {
        val idle = BuilderSnapshot(target = BuilderTarget.APPLICATION)
        val validating = AutoBuilderStateMachine.startValidation(idle, "Update Version", 38, "1.0.37", nowMillis = 100L)
        assertNotNull(validating)
        assertEquals(BuilderStage.VALIDATING, validating!!.stage)
        assertTrue(validating.isRunning)

        // Duplicate concurrent run must be blocked
        assertNull(AutoBuilderStateMachine.startValidation(validating, "Manual", 38, "1.0.37", nowMillis = 120L))

        val building = AutoBuilderStateMachine.markBuilding(validating, "Building...", nowMillis = 200L)
        assertEquals(BuilderStage.BUILDING, building.stage)

        val completed = AutoBuilderStateMachine.markCompleted(
            current = building,
            summary = "Done",
            versionCode = 38,
            versionName = "1.0.37",
            remoteDispatched = true,
            nowMillis = 300L
        )
        assertEquals(BuilderStage.COMPLETED, completed.stage)
        assertEquals(1, completed.completedRunCount)
        assertFalse(completed.isRunning)
        assertTrue(completed.canStart)
        assertTrue(completed.remoteDispatched)
    }
}
