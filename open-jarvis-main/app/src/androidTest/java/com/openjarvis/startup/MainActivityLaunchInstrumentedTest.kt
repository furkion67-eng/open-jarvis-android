package com.openjarvis.startup

import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.openjarvis.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Launch-level guard for issue #3: the packaged launcher must reach RESUMED
 * without the process dying after the starting window (purple splash).
 *
 * This runs on the emulator together with the Room recovery tests and is a
 * stronger check than a successful assembleDebug.
 */
@RunWith(AndroidJUnit4::class)
class MainActivityLaunchInstrumentedTest {

    @Test
    fun launcherActivityReachesResumedOnCleanInstall() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertActivitySurvivedLaunch(scenario)
        }
    }

    /**
     * Launches through the same MAIN/LAUNCHER intent Android uses when the user
     * taps the icon. The original issue-#3 build declared `.MainActivity`, which
     * did not exist under the com.openjarvis namespace, so the process died
     * right after the splash. Resolving the packaged intent (instead of naming
     * the class directly) makes that regression fail on-device.
     */
    @Test
    fun packagedLauncherIntentResolvesAndReachesResumed() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val launcherIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(context.packageName)
        val resolved = context.packageManager.resolveActivity(launcherIntent, 0)
        assertNotNull("the APK has no resolvable MAIN/LAUNCHER activity", resolved)
        assertEquals(
            "the launcher must be the shipped Compose MainActivity",
            "com.openjarvis.ui.MainActivity",
            resolved!!.activityInfo.name
        )

        val componentIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(context.packageName, resolved.activityInfo.name)
        ActivityScenario.launch<MainActivity>(componentIntent).use { scenario ->
            assertActivitySurvivedLaunch(scenario)
        }
    }

    private fun assertActivitySurvivedLaunch(scenario: ActivityScenario<MainActivity>) {
        scenario.moveToState(Lifecycle.State.RESUMED)
        scenario.onActivity { activity ->
            assertFalse(
                "MainActivity must not be finishing right after launch",
                activity.isFinishing
            )
            assertFalse(
                "MainActivity must not be destroyed right after launch",
                activity.isDestroyed
            )
        }
    }
}
