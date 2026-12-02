package com.openjarvis.tasks

import android.content.Context
import com.openjarvis.commands.AndroidAppLaunchPlatform
import com.openjarvis.commands.AppLaunchDispatcher
import com.openjarvis.commands.AppLaunchMessages
import com.openjarvis.commands.AppLaunchRegistry
import com.openjarvis.commands.AppLaunchResult
import com.openjarvis.commands.RoutedCommand
import com.openjarvis.commands.TurkishCommandRouter

const val APP_LAUNCH_TASK_MODE = "local.app-launch"

/** Turns an explicit, allowlisted Turkish app-open command into a reviewable local task. */
class AppLaunchTaskCapability(
    private val resolveAppName: (String) -> String? = { goal ->
        (TurkishCommandRouter.route(goal) as? RoutedCommand.OpenApp)?.appName
    }
) : JarvisTaskCapability {
    override val id: String = APP_LAUNCH_TASK_MODE

    override fun supports(goal: String): Boolean =
        resolveAppName(goal)?.let { AppLaunchRegistry.find(it) != null } == true

    override suspend fun buildPlan(goal: String): JarvisTaskPlan {
        val appName = resolveAppName(goal)
            ?.takeIf { AppLaunchRegistry.find(it) != null }
            ?: throw IllegalArgumentException("Yalnızca izin verilen uygulamalar açılabilir.")
        val target = requireNotNull(AppLaunchRegistry.find(appName))
        return JarvisTaskPlan(
            summary = "${target.displayName} uygulaması için Android açılış isteği hazırlanacak. Uygulamanın gerçekten öne geldiği ayrıca doğrulanamazsa JARVIS bunu açıkça belirtecek.",
            steps = listOf(
                "Komutun izinli uygulama listesiyle eşleştiğini doğrula.",
                "Android PackageManager üzerinden uygulamanın kurulu ve açılabilir olduğunu kontrol et.",
                "JARVIS ön plandayken Android'e uygulama açılış isteğini ilet ve sonucu kaydet."
            ),
            requiresNetwork = false,
            requiresApproval = false
        )
    }
}

fun interface AppLaunchTaskPort {
    fun launch(appName: String): AppLaunchResult
}

class AndroidAppLaunchTaskPort(context: Context) : AppLaunchTaskPort {
    private val dispatcher = AppLaunchDispatcher(AndroidAppLaunchPlatform(context.applicationContext))
    override fun launch(appName: String): AppLaunchResult = dispatcher.dispatch(appName)
}

/** A successful result means Android accepted startActivity, not that foreground display was observed. */
class AppLaunchTaskExecutor(
    private val port: AppLaunchTaskPort
) : JarvisTaskExecutor {
    override val capabilityId: String = APP_LAUNCH_TASK_MODE
    override val executionMode: String = APP_LAUNCH_TASK_MODE
    override val executionLabel: String = "Uygulama açma"

    override suspend fun execute(
        task: JarvisTaskEntity,
        idempotencyKey: String
    ): JarvisTaskExecutionResult {
        require(idempotencyKey.isNotBlank()) { "Görev kimliği geçersiz." }
        val appName = (TurkishCommandRouter.route(task.goal) as? RoutedCommand.OpenApp)?.appName
            ?.takeIf { AppLaunchRegistry.find(it) != null }
            ?: throw IllegalArgumentException("Komut izinli bir uygulama açma isteği değil.")
        return when (val result = port.launch(appName)) {
            is AppLaunchResult.LaunchRequested -> JarvisTaskExecutionResult(
                outputSummary = AppLaunchMessages.forResult(result) +
                    " Bu sonuç Android'in açılış isteğini kabul ettiğini gösterir; ekranda görünür olma garantisi değildir.",
                evidenceReference = "android-app-launch:" + result.packageName,
                verified = true
            )
            else -> throw IllegalStateException(AppLaunchMessages.forResult(result))
        }
    }
}
