package com.openjarvis.agent

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import com.openjarvis.accessibility.JarvisAccessibilityService
import com.openjarvis.accessibility.ScreenReader
import com.openjarvis.commands.DeviceActionCoordinator
import com.openjarvis.commands.RoutedCommand
import com.openjarvis.commands.TurkishCommandRouter
import com.openjarvis.graphify.AnalysisEngine
import com.openjarvis.graphify.GraphifyRepository
import com.openjarvis.intelligence.AIAppInteractor
import com.openjarvis.intelligence.AIApps
import com.openjarvis.intelligence.AppAnalyzer
import com.openjarvis.intelligence.TaskRouter
import com.openjarvis.intelligence.TaskWorkingMemory
import com.openjarvis.llm.UniversalAdapter
import com.openjarvis.vision.VisionModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AgentCore(private val context: Context) {

    private val graphifyRepo = GraphifyRepository(context)
    private val analysisEngine = AnalysisEngine(context)
    private val universalAdapter = UniversalAdapter(context)
    private val screenReader = ScreenReader(context)
    private val visionModule = VisionModule.getInstance(context)
    private val taskRouter = TaskRouter(context)
    private val appAnalyzer = AppAnalyzer(context)
    private val aiAppInteractor = AIAppInteractor(context)
    private var workingMemory = TaskWorkingMemory()
    private val scope = CoroutineScope(Dispatchers.IO)
    private val taskMutex = Mutex()
    private val deviceActions = DeviceActionCoordinator(context, graphifyRepo, scope)

    private val _state = MutableStateFlow<AgentState>(AgentState.Idle)
    val state: StateFlow<AgentState> = _state

    private val systemPrompt = """
You are Open Jarvis — an Android device control AI agent.
The user gives you a cleanCommand in natural language.
You must respond with ONLY a valid JSON array of actions. No explanation. No markdown fences. No preamble. Pure JSON array only.

AVAILABLE ACTIONS:
open_app     → {"action":"open_app","package":"com.package","label":"AppName"}
tap          → {"action":"tap","text":"Button text on screen"}
tap_coords   → {"action":"tap_coords","x":540,"y":960}
long_press   → {"action":"long_press","text":"Element text"}
type         → {"action":"type","value":"text to type"}
clear_type   → {"action":"clear_type","value":"clears field then types"}
swipe        → {"action":"swipe","direction":"up|down|left|right","distance":"short|medium|long"}
scroll       → {"action":"scroll","direction":"up|down"}
press_back   → {"action":"press_back"}
press_home   → {"action":"press_home"}
press_recents → {"action":"press_recents"}
wait_for     → {"action":"wait_for","text":"expected text","timeout_ms":3000}
screenshot   → {"action":"screenshot"}
read_screen  → {"action":"read_screen"}
ai_prompt    → {"action":"ai_prompt","package":"com.openai.chatgpt","prompt":"{prompt}","outputKey":"result"}
extract_text → {"action":"extract_text","outputKey":"page_text"}

CURRENT SCREEN CONTENT: {SCREEN_OCR}

APP SELECTION REASONING: {APP_REASONING}

INSTALLED AI APPS: {AI_APPS}

RECENT MEMORY CONTEXT: {GRAPHIFY_CONTEXT}

RULES:
- Always start complex tasks with open_app
- Add wait_for after open_app to confirm app loaded
- If screen content is empty or unclear, add read_screen as first action
- Never assume UI state — always verify with wait_for
- Keep action arrays short: 2-8 steps per task
- Use ai_prompt to delegate complex reasoning to installed AI apps
- If a task is impossible to do safely, return: [{"action":"error","message":"reason"}]
""".trimIndent()

fun executeTask(cleanCommand: String) {
        // A sensitive action (SMS/call/WhatsApp) is awaiting confirm/cancel or a
        // message body: the next free-text utterance resolves it instead of
        // starting a new task (issue #5). An explicitly routed new command
        // replaces the pending action via DeviceActionCoordinator.handle.
        if (deviceActions.hasPending() && TurkishCommandRouter.route(cleanCommand) == null) {
            scope.launch {
                taskMutex.withLock {
                    try {
                        deviceActions.handleWhilePending(cleanCommand) { newState -> _state.value = newState }
                    } catch (e: Exception) {
                        _state.value = AgentState.Error(e.message ?: "İşlem tamamlanamadı")
                    }
                }
            }
            return
        }

        workingMemory = TaskWorkingMemory()

        // Deterministic local actions (SMS, calls, app launch, WhatsApp) are
        // routed here first so the LLM can never answer "I cannot do that"
        // for a command a supported Android action can perform (issue #5).
        val routed = TurkishCommandRouter.route(cleanCommand)
        if (routed != null) {
            scope.launch {
                taskMutex.withLock {
                    try {
                        _state.value = AgentState.Running("yerel eylem hazırlanıyor...")
                        deviceActions.handle(routed, cleanCommand) { newState -> _state.value = newState }
                    } catch (e: Exception) {
                        _state.value = AgentState.Error(e.message ?: "Eylem başlatılamadı")
                        graphifyRepo.logTask(cleanCommand, "failed: ${e.message}", "local-action", 0)
                    }
                }
            }
            return
        }

        scope.launch {
            taskMutex.withLock {
                try {
                    val sanitized = PromptSanitizer.sanitize(cleanCommand)
                    when (sanitized) {
                        is PromptSanitizer.SanitizeResult.Rejected -> {
                            _state.value = AgentState.Error(sanitized.reason)
                            return@withLock
                        }
                        is PromptSanitizer.SanitizeResult.Suspicious -> {
                            _state.value = AgentState.Running("analyzing...")
                        }
                        is PromptSanitizer.SanitizeResult.Clean -> { }
                    }
                    
                    val cleanCommand = when (sanitized) {
                        is PromptSanitizer.SanitizeResult.Suspicious -> sanitized.sanitized
                        is PromptSanitizer.SanitizeResult.Clean -> sanitized.text
                        else -> cleanCommand
                    }
                    
                    _state.value = AgentState.Running("analyzing task...")
                
                val plan = taskRouter.analyze(cleanCommand)
                
                _state.value = AgentState.Running("reading screen...")
                
                val screenText = withContext(Dispatchers.IO) {
                    screenReader.extractAllText()
                }
                
                _state.value = AgentState.Running("getting context...")
                
                val memoryContext = graphifyRepo.buildMemoryContext(cleanCommand)
                
                val fullSystem = systemPrompt
                    .replace("{SCREEN_OCR}", screenText.take(2000))
                    .replace("{APP_REASONING}", plan.reasoning)
                    .replace("{AI_APPS}", getInstalledAIApps())
                    .replace("{GRAPHIFY_CONTEXT}", if (memoryContext.isBlank()) "No recent tasks" else memoryContext)
                
                _state.value = AgentState.Running("thinking...")
                
                val startTime = System.currentTimeMillis()
                
                val result = universalAdapter.complete(fullSystem, cleanCommand)
                result.fold(
                    onSuccess = { rawJson ->
                        val latency = System.currentTimeMillis() - startTime
                        
                        val validation = LLMResponseValidator.validate(rawJson)
                        val rawForParsing = if (!validation.isValid && validation.errors.isNotEmpty()) {
                            _state.value = AgentState.Error("Invalid response: ${validation.errors.first()}")
                            graphifyRepo.logTask(cleanCommand, "failed: validation error", "", 0)
                            return@fold
                        } else {
                            rawJson
                        }
                        
                        val actions = ActionJsonParser.parse(rawForParsing)
                            ?: run {
                                val retry = universalAdapter.complete(
                                    fullSystem,
                                    "$cleanCommand\n\nRespond with JSON array ONLY. No other text."
                                )
                                retry.getOrNull()?.let { ActionJsonParser.parse(it) }
                            }
                        
                        if (actions == null) {
                            _state.value = AgentState.Error("Could not parse AI response")
                            graphifyRepo.logTask(cleanCommand, "failed: parse error", "", 0)
                            return@fold
                        }
                        
                        _state.value = AgentState.Running("executing ${actions.size} actions...")
                        
                        executeActions(actions)
                        
                        graphifyRepo.logTask(
                            command = cleanCommand,
                            result = "success",
                            provider = universalAdapter.getProviderName(),
                            latencyMs = latency
                        )
                        
                        analysisEngine.analyzeLastTask()
                        
                        _state.value = AgentState.Done("done in ${latency}ms")
                    },
                    onFailure = { error ->
                        android.util.Log.e("OpenJarvis", "LLM request failed", error)
                        val raw = error.message.orEmpty()
                        val msg = when {
                            raw.contains("401") || raw.contains("invalid_api_key", true) ||
                                raw.contains("Invalid API Key", true) -> "API anahtarı geçersiz. Ayarlardan kontrol edin."
                            raw.contains("429") || raw.contains("rate limit", true) -> "Çok fazla istek. Biraz bekleyip tekrar deneyin."
                            raw.contains("timeout", true) -> "Yapay zekâ zamanında cevap vermedi. Tekrar deneyin."
                            raw.contains("Unable to resolve") -> "İnternet bağlantısı yok."
                            raw.isNotBlank() -> "Yapay zekâ hatası: ${raw.take(160)}"
                            else -> "Yapay zekâ hatası (${error.javaClass.simpleName})"
                        }
                        _state.value = AgentState.Error(msg)
                        graphifyRepo.logTask(cleanCommand, "failed: $msg", "", 0)
                    }
                )
            } catch (e: Exception) {
                android.util.Log.e("OpenJarvis", "Task failed", e)
                val msg = e.message?.takeIf { it.isNotBlank() }?.let { "Hata: ${it.take(160)}" }
                    ?: "Beklenmeyen hata (${e.javaClass.simpleName})"
                _state.value = AgentState.Error(msg)
                graphifyRepo.logTask(cleanCommand, "failed: $msg", "", 0)
            }
        }
    }

    }

    suspend fun testConnection(): Result<Long> {
        return universalAdapter.testConnection()
    }
    
    fun getCurrentProviderName(): String {
        return universalAdapter.getProviderName()
    }
    
    fun getStateFlow(): StateFlow<AgentState> = state
    
    private fun getInstalledAIApps(): String {
        return AIApps.KNOWN_AI_APPS.keys.joinToString(", ")
    }
    
    suspend fun getAnalyzedAppCount(): Int = appAnalyzer.getAnalyzedCount()
    
    suspend fun getAIAppCount(): Int = appAnalyzer.getAICount()

    private suspend fun executeActions(actions: List<Action>) {
        for ((index, action) in actions.withIndex()) {
            _state.value = AgentState.Running("action ${index + 1}/${actions.size}")
            
            when (action.action) {
                Action.OPEN_APP -> {
                    val label = action.label
                    if (label != null) {
                        val packageName = findPackageByLabel(label)
                        if (packageName != null) {
                            JarvisAccessibilityService.instance?.openAppByPackage(packageName)
                            graphifyRepo.logAppOpened(packageName, label)
                        } else {
                            _state.value = AgentState.Error("App not found: $label")
                            return
                        }
                    }
                }
                Action.TAP -> {
                    action.text?.let { text ->
                        JarvisAccessibilityService.instance?.tapByText(text)
                    }
                }
                Action.TYPE -> {
                    action.value?.let { value ->
                        JarvisAccessibilityService.instance?.typeText(value)
                    }
                }
                Action.PRESS_BACK -> {
                    JarvisAccessibilityService.instance?.pressBack()
                }
                Action.PRESS_HOME -> {
                    JarvisAccessibilityService.instance?.pressHome()
                }
                Action.PRESS_RECENTS -> {
                    JarvisAccessibilityService.instance?.pressRecents()
                }
                Action.AI_PROMPT -> {
                    val packageName = action.packageName
                    val prompt = workingMemory.interpolate(action.prompt ?: "")
                    val outputKey = action.outputKey
                    
                    if (packageName != null) {
                        val meta = AIApps.KNOWN_AI_APPS[packageName]
                        if (meta != null) {
                            aiAppInteractor.openAIApp(meta)
                            kotlinx.coroutines.delay(2000)
                            aiAppInteractor.typePrompt(prompt)
                            kotlinx.coroutines.delay(1000)
                            val response = aiAppInteractor.waitForResponse()
                            if (outputKey != null) {
                                workingMemory.set(outputKey, response)
                            }
                        }
                    }
                }
                Action.EXTRACT_TEXT -> {
                    val outputKey = action.outputKey ?: "page_text"
                    val text = screenReader.extractAllText()
                    workingMemory.set(outputKey, text)
                }
                Action.ERROR -> {
                    _state.value = AgentState.Error(action.message ?: "Task failed")
                    return
                }
            }
            
            kotlinx.coroutines.delay(500)
        }
    }

    private fun findPackageByLabel(label: String): String? {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        
        val apps: List<ResolveInfo> = pm.queryIntentActivities(intent, 0)
        
        val normalizedLabel = label.lowercase().trim()
        
        for (app in apps) {
            val appLabel = app.loadLabel(pm).toString().lowercase()
            if (appLabel == normalizedLabel || appLabel.contains(normalizedLabel) || normalizedLabel.contains(appLabel)) {
                return app.activityInfo.packageName
            }
        }
        
        return null
    }

    /** Confirms the pending device action (SMS send / call / WhatsApp) shown to the user. */
    fun confirmPendingAction() {
        scope.launch {
            taskMutex.withLock {
                try {
                    deviceActions.confirmPending { newState -> _state.value = newState }
                } catch (e: Exception) {
                    _state.value = AgentState.Error(e.message ?: "Onaylanamadı")
                }
            }
        }
    }

    /** Cancels the pending device action without executing anything. */
    fun cancelPendingAction() {
        scope.launch {
            taskMutex.withLock {
                try {
                    deviceActions.cancelPending { newState -> _state.value = newState }
                } catch (e: Exception) {
                    _state.value = AgentState.Error(e.message ?: "İptal edilemedi")
                }
            }
        }
    }

    /** Supplies the missing message body the user was asked for (issue #5). */
    fun submitMissingInput(text: String) {
        scope.launch {
            taskMutex.withLock {
                try {
                    deviceActions.submitInput(text) { newState -> _state.value = newState }
                } catch (e: Exception) {
                    _state.value = AgentState.Error(e.message ?: "Girdi işlenemedi")
                }
            }
        }
    }
}