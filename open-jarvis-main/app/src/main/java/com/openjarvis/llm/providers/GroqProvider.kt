package com.openjarvis.llm.providers

import com.openjarvis.llm.ConnectionResult
import com.openjarvis.llm.HttpClient
import com.openjarvis.llm.LLMProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class GroqProvider(
    private val apiKey: String,
    private val model: String = "openai/gpt-oss-120b"
) : LLMProvider {
    
    override val name: String = "Groq"
    override val baseUrl: String = "https://api.groq.com/openai/v1"
    
    override suspend fun complete(
        systemPrompt: String,
        userMessage: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val requestBody = JSONObject().apply {
                put("model", model)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userMessage)
                    })
                })
                put("max_tokens", 2048)
                put("temperature", 0.1)
                put("stream", false)
            }.toString()
            
            val request = Request.Builder()
                .url("$baseUrl/chat/completions")
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("Content-Type", "application/json")
                .post(requestBody.toRequestBody("application/json".toMediaType()))
                .build()
            
            HttpClient.client.newCall(request).execute().use { response ->
                val body = response.body?.string()
                if (body.isNullOrBlank()) throw Exception("HTTP ${response.code}: boş cevap")
                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: throw Exception("HTTP ${response.code}: ${body.take(120)}")
                if (json.has("error")) {
                    val err = json.optJSONObject("error")
                    throw Exception("HTTP ${response.code}: ${err?.optString("message") ?: body.take(120)}")
                }
                if (!response.isSuccessful) throw Exception("HTTP ${response.code}: ${body.take(120)}")
                val message = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                    ?: throw Exception("Beklenmeyen cevap: ${body.take(120)}")
                // Reasoning models (gpt-oss) can return null content when the
                // token budget is spent on reasoning; never surface "null".
                val content = if (message.isNull("content")) "" else message.optString("content")
                if (content.isBlank()) throw Exception("Model boş cevap döndü, tekrar deneyin")
                content
            }
        }
    }
    
    override suspend fun testConnection(): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val startTime = System.currentTimeMillis()
            val request = Request.Builder()
                .url("$baseUrl/models")
                .addHeader("Authorization", "Bearer $apiKey")
                .get()
                .build()
            
            HttpClient.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw Exception("HTTP ${response.code}")
                }
            }
            System.currentTimeMillis() - startTime
        }
    }
}

