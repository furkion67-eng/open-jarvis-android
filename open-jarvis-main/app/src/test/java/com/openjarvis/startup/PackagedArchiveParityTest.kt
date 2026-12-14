package com.openjarvis.startup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

class PackagedArchiveParityTest {

    @Test
    fun packagedArchiveShipsRepairedLauncherAndStartupSources() {
        val projectDir = findProjectDir()
        val archive = findArchive(projectDir)

        ZipFile(archive).use { zip ->
            val manifest = zip.readText("$ARCHIVE_ROOT/app/src/main/AndroidManifest.xml")
            assertFalse(
                "the distributed ZIP must not declare the old com.openjarvis.MainActivity launcher",
                manifest.contains("android:name=\".MainActivity\"")
            )
            assertTrue(
                "the distributed ZIP launcher must resolve to the shipped com.openjarvis.ui.MainActivity",
                manifest.contains("android:name=\".ui.MainActivity\"")
            )

            for (relative in STARTUP_CRITICAL_SOURCES) {
                val entry = zip.getEntry("$ARCHIVE_ROOT/$relative")
                assertNotNull("distributed ZIP is missing $relative", entry)
                assertEquals(
                    "distributed ZIP and committed source differ for $relative; " +
                        "run scripts/package_source_archive.sh",
                    File(projectDir, relative).readText(),
                    zip.readText("$ARCHIVE_ROOT/$relative")
                )
            }
        }
    }

    private fun ZipFile.readText(entryName: String): String =
        getInputStream(getEntry(entryName)).bufferedReader().use { it.readText() }

    private fun findProjectDir(): File {
        var current: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (current != null) {
            if (File(current, "app/src/main/AndroidManifest.xml").isFile) return current
            current = current.parentFile
        }
        error("could not locate app/src/main/AndroidManifest.xml from ${System.getProperty("user.dir")}")
    }

    private fun findArchive(projectDir: File): File {
        var current: File? = projectDir.absoluteFile
        while (current != null) {
            val archive = File(current, ARCHIVE_NAME)
            if (archive.isFile) return archive
            current = current.parentFile
        }
        error("could not locate $ARCHIVE_NAME above ${projectDir.absolutePath}")
    }

    private companion object {
        const val ARCHIVE_NAME = "open-jarvis-apk-build-ready(2).zip"
        const val ARCHIVE_ROOT = "open-jarvis-main"
        val STARTUP_CRITICAL_SOURCES = listOf(
            "app/src/main/AndroidManifest.xml",
            "app/src/main/java/com/openjarvis/ui/MainActivity.kt",
            "app/src/main/java/com/openjarvis/ui/VoiceCommandActivity.kt",
            "app/src/main/java/com/openjarvis/ui/dashboard/DashboardScreen.kt",
            "app/src/main/java/com/openjarvis/ui/theme/Theme.kt",
            "app/src/main/java/com/openjarvis/ui/theme/VoidColor.kt",
            "app/src/main/java/com/openjarvis/graphify/GraphifyDB.kt",
            "app/src/main/java/com/openjarvis/graphify/GraphifyDbRecovery.kt"
        )
    }
}
