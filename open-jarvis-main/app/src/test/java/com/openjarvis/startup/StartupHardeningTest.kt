package com.openjarvis.startup

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards the launcher startup path against eager, crash-prone initialization.
 *
 * AgentCore opens encrypted provider preferences, creates additional Room
 * repositories and initializes ML Kit at construction time. It is not needed
 * to render MainActivity, so constructing it in onCreate() only adds ways for
 * Android 13 devices to die right after the splash screen (for example a
 * keystore/EncryptedSharedPreferences failure or a Room open error).
 */
class StartupHardeningTest {

    @Test
    fun mainActivityDoesNotEagerlyConstructAgentCore() {
        val source = File(findProjectDir(), "app/src/main/java/com/openjarvis/ui/MainActivity.kt")
        assertTrue("MainActivity source missing at ${source.absolutePath}", source.isFile)
        val text = source.readText()
        assertFalse(
            "MainActivity must not construct AgentCore during startup; " +
                "encrypted prefs/Room/ML Kit belong to the feature that uses them",
            text.contains("AgentCore(")
        )
        assertFalse(
            "MainActivity must not hold an agentCore field",
            text.contains("agentCore")
        )
    }

    @Test
    fun mainActivityGuardsGraphifyRepositoryInitialization() {
        val source = File(findProjectDir(), "app/src/main/java/com/openjarvis/ui/MainActivity.kt")
        assertTrue("MainActivity source missing at ${source.absolutePath}", source.isFile)
        val text = source.readText()

        assertFalse(
            "MainActivity must not open Room with an unguarded constructor; " +
                "a legacy/corrupt graphify.db would otherwise crash the launcher",
            text.contains("graphifyRepo = GraphifyRepository(this)")
        )
        assertTrue(
            "GraphifyRepository construction must be wrapped in try/catch",
            text.contains("val graphifyRepo = try {") &&
                text.contains("GraphifyRepository(applicationContext)") &&
                text.contains("} catch (e: Exception) {")
        )
        assertFalse(
            "launcher must not perform an unguarded database read during composition",
            text.contains("recentTasks = graphifyRepo.getRecentTasks")
        )
        assertTrue(
            "a failed database initialization must render a diagnostic screen instead of passing null",
            text.contains("repository == null") &&
                text.contains("could not initialize local storage")
        )
    }

    @Test
    fun dashboardGuardsDatabaseReads() {
        val source = File(
            findProjectDir(),
            "app/src/main/java/com/openjarvis/ui/dashboard/DashboardScreen.kt"
        )
        assertTrue("DashboardScreen source missing at ${source.absolutePath}", source.isFile)
        val text = source.readText()

        assertFalse(
            "the dashboard must not keep the unguarded Room read that crashed the " +
                "launcher on a legacy graphify.db",
            text.contains(
                "LaunchedEffect(Unit) {\n" +
                    "        recentTasks = graphifyRepo.getRecentTasks(10)"
            )
        )
        assertTrue(
            "DashboardScreen must guard every Room read with try/catch",
            text.contains("LaunchedEffect(graphifyRepo)") &&
                text.contains("try {") &&
                text.contains("getRecentTasks(10)") &&
                text.contains("getMostUsedApps(4)") &&
                text.contains("catch (e: Exception)") &&
                text.contains("databaseError")
        )
    }

    @Test
    fun manifestLauncherActivityIsNotTheWrongPackageRoot() {
        val source = File(findProjectDir(), "app/src/main/AndroidManifest.xml")
        assertTrue("AndroidManifest missing at ${source.absolutePath}", source.isFile)
        assertFalse(
            "the launcher must not resolve to com.openjarvis.MainActivity; the class lives in com.openjarvis.ui",
            source.readText().contains("android:name=\".MainActivity\"")
        )
    }

    private fun findProjectDir(): File {
        var current: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (current != null) {
            if (File(current, "app/src/main/AndroidManifest.xml").isFile) return current
            current = current.parentFile
        }
        error("could not locate app/src/main/AndroidManifest.xml from ${System.getProperty("user.dir")}")
    }
}
