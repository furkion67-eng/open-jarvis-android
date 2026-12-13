package com.openjarvis.ui
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import com.openjarvis.voice.STTMode
import com.openjarvis.llm.UniversalAdapter
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.lifecycle.lifecycleScope
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.core.content.ContextCompat
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import com.openjarvis.agent.AgentCore
import com.openjarvis.agent.AgentState
import com.openjarvis.ui.theme.OpenJarvisTheme
import com.openjarvis.voice.VoiceManager

class VoiceCommandActivity : ComponentActivity() {
    private lateinit var recognizer: SpeechRecognizer
    private lateinit var agent: AgentCore
    private lateinit var voice: VoiceManager
    private lateinit var adapter: UniversalAdapter
    private lateinit var conversationPrefs: SharedPreferences
    private var recognitionRetryCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        agent = AgentCore(applicationContext)
        voice = VoiceManager(applicationContext)
        adapter = UniversalAdapter(applicationContext)
        val memoryKey = MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        conversationPrefs = EncryptedSharedPreferences.create(
            this, "jarvis_conversation_memory", memoryKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        setContent {
            OpenJarvisTheme {
                var listening by remember { mutableStateOf(false) }
                var transcript by remember { mutableStateOf("") }
                var message by remember { mutableStateOf("Mikrofon hazır") }
                var command by remember { mutableStateOf("") }
                val autoMode = remember { voice.getSTTMode() == STTMode.AUTO_VAD }
                val micPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) startVoiceRecognition()
                    else message = "Mikrofon izni verilmedi. Android uygulama ayarlarından Mikrofon iznini aç."
                }
                val agentState by agent.state.collectAsState()
                var pendingConfirmation by remember { mutableStateOf<AgentState.AwaitingConfirmation?>(null) }
                LaunchedEffect(Unit) {
                    if (autoMode) {
                        delay(700)
                        if (ContextCompat.checkSelfPermission(this@VoiceCommandActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startVoiceRecognition()
                        else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
                LaunchedEffect(agentState) {
                    when (val state = agentState) {
                        is AgentState.Running -> { message = state.step; pendingConfirmation = null }
                        is AgentState.Done -> { message = "Görev tamamlandı"; speakAndResume("Görev tamamlandı.") }
                        is AgentState.NeedsInput -> {
                            message = state.prompt
                            pendingConfirmation = null
                            speakAndResume(state.prompt)
                        }
                        is AgentState.AwaitingConfirmation -> {
                            message = state.title + ": " + state.detail
                            speakAndResume(state.title)
                            pendingConfirmation = state
                        }
                        is AgentState.Error -> {
                            val friendly = if (state.message.contains("decommissioned", ignoreCase = true) ||
                                state.message.contains("no longer supported", ignoreCase = true)) {
                                "Seçili yapay zekâ modeli artık desteklenmiyor. Yeni model ayarlandıktan sonra tekrar dene."
                            } else state.message
                            message = friendly
                            speakAndResume(friendly)
                        }
                        is AgentState.Idle -> Unit
                    }
                }
                DisposableEffect(Unit) {
                    recognizer.setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) { listening = true; message = "Dinliyorum..." }
                        override fun onBeginningOfSpeech() { message = "Konuşmanı algıladım..." }
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() { listening = false; message = "Konuşma çözümleniyor..." }
                        override fun onError(error: Int) {
                            listening = false
                            if (voice.getSTTMode() == STTMode.AUTO_VAD &&
                                error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS &&
                                recognitionRetryCount < 3 && !isFinishing) {
                                recognitionRetryCount++
                                lifecycleScope.launch {
                                    delay(900)
                                    if (!isFinishing) startVoiceRecognition()
                                }
                            }
                            message = when (error) {
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mikrofon izni gerekli"
                                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Konuşma algılanmadı, tekrar dene"
                                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Ses tanıma için ağ bağlantısı gerekli"
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Ses tanıma meşgul, tekrar dene"
                                else -> "Ses tanıma hatası (" + error + ")"
                            }
                        }
                        override fun onResults(results: Bundle?) {
                            listening = false
                            recognitionRetryCount = 0
                            runCatching { recognizer.cancel() }
                            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                            if (text.isNotBlank()) {
                                transcript = text
                                command = text
                                message = "Komut Jarvis'e gönderiliyor..."
                                submitCommand(text) { message = it }
                            } else message = "Konuşma metne çevrilemedi"
                        }
                        override fun onPartialResults(partialResults: Bundle?) {
                            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                            if (!partial.isNullOrBlank()) transcript = partial
                        }
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                    onDispose { runCatching { recognizer.destroy() } }
                }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF09080F),
                    contentColor = Color(0xFFF4F0FA)
                ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF08070D)) {
                pendingConfirmation?.let { pending ->
                    AlertDialog(
                        onDismissRequest = { pendingConfirmation = null; agent.cancelPendingAction() },
                        title = { Text(pending.title) },
                        text = { Text(pending.detail) },
                        confirmButton = {
                            TextButton(onClick = { pendingConfirmation = null; agent.confirmPendingAction() }) {
                                Text(pending.confirmLabel)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { pendingConfirmation = null; agent.cancelPendingAction() }) {
                                Text(pending.cancelLabel)
                            }
                        }
                    )
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    TextButton(onClick = { finish() }) { Text("← Geri", color = Color(0xFFB36AD0)) }
                    Text("JARVIS SESLİ KOMUT", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                    Text(message, style = MaterialTheme.typography.bodyLarge, color = Color.White)
                    if (transcript.isNotBlank()) Text("Algılanan konuşma: " + transcript)
                    if (autoMode) {
                        Surface(modifier = Modifier.fillMaxWidth(), color = Color(0xFF17352D), shape = MaterialTheme.shapes.large) {
                            Text(if (listening) "Otomatik dinleme açık · Seni dinliyorum" else "Otomatik dinleme açık · Hazırlanıyor",
                                modifier = Modifier.padding(18.dp), color = Color(0xFF66D6A4), fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Button(onClick = {
                            if (ContextCompat.checkSelfPermission(this@VoiceCommandActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startVoiceRecognition()
                            else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }, enabled = !listening, modifier = Modifier.fillMaxWidth()) {
                            Text(if (listening) "Dinleniyor..." else "Mikrofona bas ve konuş")
                        }
                    }
                    OutlinedButton(onClick = { recognizer.cancel(); listening = false; message = "Dinleme durduruldu" }, enabled = listening, modifier = Modifier.fillMaxWidth()) { Text("Dinlemeyi durdur") }
                    OutlinedTextField(
                        value = command,
                        onValueChange = { command = it },
                        label = { Text("Komutunu yaz", color = Color(0xFFB987D7)) },
                        placeholder = { Text("Örn: YouTube'u aç", color = Color(0xFF8E8798)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = false,
                        minLines = 2,
                        textStyle = TextStyle(color = Color(0xFFF4F0FA), fontWeight = FontWeight.Medium),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color(0xFFF4F0FA),
                            unfocusedTextColor = Color(0xFFF4F0FA),
                            focusedContainerColor = Color(0xFF171420),
                            unfocusedContainerColor = Color(0xFF171420),
                            focusedBorderColor = Color(0xFFB36BD0),
                            unfocusedBorderColor = Color(0xFF51485C),
                            cursorColor = Color(0xFFB36BD0),
                            focusedLabelColor = Color(0xFFB36BD0),
                            unfocusedLabelColor = Color(0xFFB7AFC1)
                        )
                    )
                    Button(onClick = { if (command.isNotBlank()) { message = "Komut Jarvis'e gönderiliyor..."; submitCommand(command.trim()) { message = it } } }, enabled = command.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Komutu çalıştır") }
                    Text("İşlem durumu: " + when (agentState) {
                        is AgentState.Idle -> "Hazır"
                        is AgentState.Running -> "Çalışıyor"
                        is AgentState.Done -> "Tamamlandı"
                        is AgentState.Error -> "Hata"
                        is AgentState.NeedsInput -> "Girdi bekleniyor"
                        is AgentState.AwaitingConfirmation -> "Onay bekleniyor"
                    }, style = MaterialTheme.typography.bodySmall, color = Color(0xFFB7AFC1))
                }
                }
            }
        }
    }
    }


    private fun submitCommand(text: String, updateStatus: (String) -> Unit) {
        val lower = text.lowercase(java.util.Locale.forLanguageTag("tr-TR"))
        if (lower.contains("daha normal konuş") || lower.contains("daha doğal konuş") || lower.contains("sesini yavaşlat")) {
            voice.setSpeechRate(0.96f)
            updateStatus("Türkçe konuşma hızı daha doğal olacak şekilde ayarlandı.")
            speakAndResume("Konuşma hızımı daha doğal olacak şekilde ayarladım.")
            return
        }
        val deviceVerbs = listOf("aç", "kapat", "başlat", "durdur", "tıkla", "dokun", "kaydır", "geri git", "ana ekrana", "uygulamayı", "uygulama aç", "mesaj gönder", "arama yap", "ekran görüntüsü")
        if (deviceVerbs.any { lower.contains(it) }) {
            updateStatus("Komut Jarvis'e gönderiliyor...")
            agent.executeTask(text)
            return
        }
        lifecycleScope.launch {
            updateStatus("Jarvis düşünüyor...")
            val memoryContext = loadConversationMemory()
            val system = "Sen Open Jarvis'sin. Kullanıcıyla daima Türkçe, doğal ve kısa konuş. Önceki konuşmalardaki bilgileri ve tercihleri dikkate al; kullanıcı daha önce verdiği bir bilgiyi tekrar sorma. Bilmediğin şeyi hatırlıyormuş gibi yapma. Varsayılan olarak 1-3 cümleyle cevap ver. Kullanıcı başka dil istemedikçe İngilizce kullanma. Kendini tanıtman istenirse Open Jarvis, kişisel dijital asistanı olduğunu söyle. JSON veya eylem listesi döndürme.\n\nKALICI KONUŞMA HAFIZASI:\n" + memoryContext
            adapter.complete(system, text).fold(
                onSuccess = { reply ->
                    val clean = reply.trim().removePrefix("```").removeSuffix("```").trim()
                    rememberConversation(text, clean)
                    updateStatus(clean)
                    speakAndResume(clean)
                },
                onFailure = { error ->
                    val detail = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
                    val friendly = when {
                        detail.contains("401") -> "Yapay zekâ API anahtarı geçersiz."
                        detail.contains("429") -> "İstek sınırına ulaşıldı. Biraz bekleyip tekrar dene."
                        detail.contains("model", true) -> "Seçili yapay zekâ modeli kullanılamıyor. Ayarlardan desteklenen bir model seç."
                        detail.contains("timeout", true) || detail.contains("network", true) -> "İnternet bağlantısında sorun var."
                        else -> "Yapay zekâ bağlantı hatası: " + detail.take(180)
                    }
                    updateStatus(friendly)
                    speakAndResume(friendly)
                }
            )
        }
    }

    private fun loadConversationMemory(): String {
        return runCatching {
            val array = JSONArray(conversationPrefs.getString("turns", "[]") ?: "[]")
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val role = item.optString("role")
                val content = item.optString("content")
                if (role.isBlank() || content.isBlank()) null else "$role: $content"
            }.takeLast(16).joinToString("\\n").take(5000)
        }.getOrDefault("")
    }

    private fun rememberConversation(userText: String, assistantText: String) {
        runCatching {
            val array = JSONArray(conversationPrefs.getString("turns", "[]") ?: "[]")
            array.put(JSONObject().put("role", "Kullanıcı").put("content", userText.take(1200)))
            array.put(JSONObject().put("role", "Jarvis").put("content", assistantText.take(1800)))
            val trimmed = JSONArray()
            val start = (array.length() - 40).coerceAtLeast(0)
            for (index in start until array.length()) trimmed.put(array.getJSONObject(index))
            conversationPrefs.edit().putString("turns", trimmed.toString()).apply()
        }
    }

    private fun speakAndResume(text: String) {
        runCatching { recognizer.cancel() }
        voice.speak(text) {
            if (!isFinishing && voice.getSTTMode() == STTMode.AUTO_VAD) {
                lifecycleScope.launch {
                    delay(500)
                    if (!isFinishing) startVoiceRecognition()
                }
            }
        }
    }

    private fun startVoiceRecognition() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 2001)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            android.widget.Toast.makeText(this, "Bu cihazda konuşma tanıma hizmeti bulunamadı", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        runCatching { recognizer.startListening(intent) }.onFailure {
            android.widget.Toast.makeText(this, "Mikrofon başlatılamadı: " + it.message, android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
