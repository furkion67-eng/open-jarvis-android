package com.openjarvis.ui

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import java.io.File
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.openjarvis.accessibility.JarvisAccessibilityService
import com.openjarvis.graphify.GraphifyRepository
import com.openjarvis.ui.dashboard.DashboardScreen
import com.openjarvis.ui.settings.SettingsScreen
import com.openjarvis.ui.theme.OpenJarvisTheme

class MainActivity : ComponentActivity() {
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Save fatal exceptions; show the full report on the next app launch.
        val crashReport = File(filesDir, "openjarvis_startup_crash.txt")
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Surface the exact stack in logcat too, so adb logcat on a physical
            // device shows "OpenJarvisCrash" entries for this runtime blocker.
            android.util.Log.e("OpenJarvisCrash", "Fatal exception on thread " + thread.name, error)
            runCatching {
                crashReport.writeText(
                    "Thread: ${thread.name}\n" + android.util.Log.getStackTraceString(error)
                )
            }
            if (previousHandler != null) previousHandler.uncaughtException(thread, error)
            else {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }

        if (crashReport.exists()) {
            val report = runCatching { crashReport.readText() }.getOrDefault("Crash report could not be read")
            android.app.AlertDialog.Builder(this)
                .setTitle("Open Jarvis açılış hatası")
                .setMessage(report)
                .setPositiveButton("Kapat", null)
                .setNeutralButton("Kaydı temizle") { _, _ -> crashReport.delete() }
                .show()
        }
        
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        
        // Issue #3: opening the Room database must never take the launcher down.
        // A legacy/corrupt graphify.db used to fail after the purple splash screen;
        // GraphifyDbRecovery backs it up, and this guard keeps the UI usable if the
        // database still cannot be opened for any reason.
        val graphifyRepo = try {
            GraphifyRepository(applicationContext)
        } catch (e: Exception) {
            android.util.Log.e("OpenJarvis", "Graphify database initialization failed", e)
            null
        }
        
        setContent {
            OpenJarvisTheme {
                val accessibilityEnabled = isAccessibilityServiceEnabled()
                val overlayEnabled = Settings.canDrawOverlays(this)
                
                
                if (!accessibilityEnabled || !overlayEnabled) {
                    PermissionScreen(
                        accessibilityEnabled = accessibilityEnabled,
                        overlayEnabled = overlayEnabled,
                        onEnableAccessibility = { startAccessibilitySettings() },
                        onEnableOverlay = { startOverlaySettings() }
                    )
                } else {
                    val repository = graphifyRepo
                    if (repository == null) {
                        androidx.compose.material3.Surface(modifier = Modifier.fillMaxSize()) {
                            androidx.compose.material3.Text(
                                text = "Open Jarvis could not initialize local storage.\n" +
                                    "Your saved data is preserved. Restart the app, or clear app data if the problem persists.",
                                modifier = Modifier.padding(24.dp)
                            )
                        }
                    } else {
                        DashboardScreen(
                            onStartOverlay = { startActivity(Intent(this, VoiceCommandActivity::class.java)) },
                            onOpenSettings = { openSettings() },
                            modifier = Modifier.fillMaxSize(),
                            graphifyRepo = repository
                        )
                    }
                }
            }
        }
    }
    
    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        
        val componentName = ComponentName(this, JarvisAccessibilityService::class.java)
        return enabledServices.contains(componentName.flattenToString())
    }
    
    private fun startAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }
    
    private fun startOverlaySettings() {
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, 
            android.net.Uri.parse("package:$packageName")))
    }
    
    private fun startOverlayService() {
        startService(Intent(this, OverlayService::class.java))
        Toast.makeText(this, "Jarvis is active", Toast.LENGTH_SHORT).show()
    }
    
    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }
}

@Composable
fun PermissionScreen(
    accessibilityEnabled: Boolean,
    overlayEnabled: Boolean,
    onEnableAccessibility: () -> Unit,
    onEnableOverlay: () -> Unit
) {
    val primaryColor = com.openjarvis.ui.theme.VoidColor.Violet
    val onSurfaceColor = com.openjarvis.ui.theme.VoidColor.TextPrimary
    val onSurfaceVariantColor = com.openjarvis.ui.theme.VoidColor.TextSecondary
    
    androidx.compose.foundation.layout.Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        androidx.compose.material3.Text(
            text = "Permission Required",
            style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
            color = onSurfaceColor
        )
        
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
        
        androidx.compose.material3.Text(
            text = "Open Jarvis needs accessibility and overlay permissions to control your device.",
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = onSurfaceVariantColor,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(32.dp))
        
        if (!accessibilityEnabled) {
            androidx.compose.material3.Button(
                onClick = onEnableAccessibility,
                modifier = Modifier.fillMaxWidth()
            ) {
                androidx.compose.material3.Text("Enable Accessibility Service")
            }
            
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
        }
        
        if (!overlayEnabled) {
            androidx.compose.material3.Button(
                onClick = onEnableOverlay,
                modifier = Modifier.fillMaxWidth()
            ) {
                androidx.compose.material3.Text("Enable Overlay Permission")
            }
        }
        
        if (accessibilityEnabled && overlayEnabled) {
            androidx.compose.material3.Text(
                text = "Jarvis is active",
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                color = primaryColor
            )
        }
    }
}