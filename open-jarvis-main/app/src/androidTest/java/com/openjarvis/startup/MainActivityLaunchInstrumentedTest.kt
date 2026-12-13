package com.openjarvis.startup

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.openjarvis.ui.MainActivity
import org.junit.Assert.assertFalse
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
}
