package com.openjarvis.startup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards the launcher component declared in the shipped source archive.
 *
 * Android resolves `.MainActivity` against the Gradle namespace, so a manifest
 * entry that points at a class which does not exist installs successfully but
 * dies immediately after the starting window (the purple splash screen).
 * This was the case while the workflow had to rewrite `.MainActivity` to
 * `.ui.MainActivity` at build time; a direct build of the archive produced an
 * unlaunchable APK.
 */
class LauncherResolutionTest {

    @Test
    fun launcherActivityResolvesToShippedSourceFile() {
        val projectDir = findProjectDir()
        val manifest = File(projectDir, "app/src/main/AndroidManifest.xml")
        assertTrue("manifest not found at ${manifest.absolutePath}", manifest.isFile)

        val launcher = activityBlocks(manifest.readText())
            .firstOrNull { it.contains("android.intent.category.LAUNCHER") }
        assertNotNull("no MAIN/LAUNCHER activity is declared", launcher)

        val declaredName = Regex("""android:name\s*=\s*"([^"]+)"""")
            .find(launcher!!)
            ?.groupValues
            ?.get(1)
        assertNotNull("launcher activity has no android:name", declaredName)

        val namespace = namespace(projectDir)
        val fqcn = when {
            declaredName!!.startsWith(".") -> namespace + declaredName
            !declaredName.contains('.') -> "$namespace.$declaredName"
            else -> declaredName
        }

        assertEquals(
            "the launcher must be the Compose MainActivity that ships in app/src/main",
            "com.openjarvis.ui.MainActivity",
            fqcn
        )
        val source = File(projectDir, "app/src/main/java/${fqcn.replace('.', '/')}.kt")
        assertTrue(
            "launcher $fqcn has no source file at ${source.absolutePath}",
            source.isFile
        )
    }

    private fun findProjectDir(): File {
        val start = File(System.getProperty("user.dir") ?: ".").absoluteFile
        var current: File? = start
        while (current != null) {
            if (File(current, "app/src/main/AndroidManifest.xml").isFile) return current
            current = current.parentFile
        }
        error("could not locate app/src/main/AndroidManifest.xml from $start")
    }

    private fun namespace(projectDir: File): String {
        val buildFile = listOf(
            File(projectDir, "app/build.gradle"),
            File(projectDir, "app/build.gradle.kts")
        ).firstOrNull { it.isFile } ?: error("no app Gradle build file in $projectDir")
        return Regex("""namespace\s*=?\s*['"]([^'"]+)['"]""")
            .find(buildFile.readText())
            ?.groupValues
            ?.get(1)
            ?: error("no namespace declared in ${buildFile.absolutePath}")
    }

    private fun activityBlocks(manifest: String): List<String> =
        Regex("""<activity\b[^>]*>[\s\S]*?</activity>""").findAll(manifest).map { it.value }.toList()
}
