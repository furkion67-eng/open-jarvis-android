package com.openjarvis.tasks

import com.openjarvis.commands.AppLaunchMessages
import com.openjarvis.commands.AppLaunchRegistry
import com.openjarvis.commands.AppLaunchResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLaunchTaskIntegrationTest {
    @Test
    fun capabilityOnlyClaimsExplicitAllowlistedOpenCommands() {
        val capability = AppLaunchTaskCapability { goal ->
            when (goal) {
                "WhatsApp'ı aç" -> "WhatsApp"
                "YouTube'u aç" -> "YouTube"
                else -> null
            }
        }

        assertTrue(capability.supports("WhatsApp'ı aç"))
        assertTrue(capability.supports("YouTube'u aç"))
        assertFalse(capability.supports("bir video oluştur"))
        assertFalse(AppLaunchTaskCapability { "com.example.unknown" }.supports("rastgele paket"))
    }

    @Test
    fun planIsLocalAndDoesNotRequestNetworkOrExternalApproval() = runBlocking {
        val capability = AppLaunchTaskCapability { "WhatsApp" }
        val plan = capability.buildPlan("WhatsApp'ı aç")

        assertFalse(plan.requiresNetwork)
        assertFalse(plan.requiresApproval)
        assertTrue(plan.steps.any { it.contains("PackageManager") })
    }

    @Test
    fun executorRecordsOnlyAndroidAcceptedLaunchRequest() = runBlocking {
        val target = requireNotNull(AppLaunchRegistry.find("WhatsApp"))
        var launchedName: String? = null
        val executor = AppLaunchTaskExecutor {
            launchedName = target.displayName
            AppLaunchResult.LaunchRequested(target, target.packageNames.first())
        }
        val task = JarvisTaskEntity(
            id = "task-1",
            goal = "WhatsApp'ı aç",
            status = JarvisTaskStatus.RUNNING.storageValue,
            idempotencyKey = "stable-task-key"
        )

        val result = executor.execute(task, task.idempotencyKey)
        assertEquals("WhatsApp", launchedName)
        assertTrue(result.verified)
        assertTrue(result.evidenceReference.startsWith("android-app-launch:"))
        assertTrue(result.outputSummary.contains("garantisi değildir"))
    }

    @Test
    fun executorDoesNotReportSuccessWhenAndroidRejectsLaunch() = runBlocking {
        val target = requireNotNull(AppLaunchRegistry.find("WhatsApp"))
        val executor = AppLaunchTaskExecutor {
            AppLaunchResult.NotInstalled(target)
        }
        val task = JarvisTaskEntity(
            id = "task-2",
            goal = "WhatsApp'ı aç",
            status = JarvisTaskStatus.RUNNING.storageValue,
            idempotencyKey = "stable-task-key-2"
        )

        val error = runCatching { executor.execute(task, task.idempotencyKey) }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertTrue(error?.message.orEmpty().contains(AppLaunchMessages.forResult(AppLaunchResult.NotInstalled(target))))
    }
}
