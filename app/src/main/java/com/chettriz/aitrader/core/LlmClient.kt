package com.chettriz.aitrader.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** How the AI assistant / CEO agent answers: built-in offline brain, your online LLM, or auto. */
enum class LlmMode(val label: String) {
    OFFLINE("Offline (on-device brain)"),
    ONLINE("Online LLM only"),
    AUTO("Auto (online, fallback offline)"),
}

data class LlmProviderDef(
    val id: String,
    val label: String,
    val defaultModel: String,
    val baseUrl: String,
    val gemini: Boolean = false,
    val hint: String,
)

object LlmCatalog {
    val providers: List<LlmProviderDef> = listOf(
        LlmProviderDef("OPENROUTER", "OpenRouter", "openai/gpt-4o-mini", "https://openrouter.ai/api/v1",
            hint = "Free/paid models via one key - openrouter.ai/keys"),
        LlmProviderDef("OPENAI", "OpenAI", "gpt-4o-mini", "https://api.openai.com/v1",
            hint = "platform.openai.com API keys"),
        LlmProviderDef("GROQ", "Groq (fast)", "llama-3.3-70b-versatile", "https://api.groq.com/openai/v1",
            hint = "console.groq.com - free tier available"),
        LlmProviderDef("GEMINI", "Google Gemini", "gemini-2.0-flash", "",
            gemini = true, hint = "aistudio.google.com API keys"),
        LlmProviderDef("CUSTOM", "Custom endpoint", "gpt-4o-mini", "https://your-server.example.com/v1",
            hint = "Any OpenAI-compatible /chat/completions server"),
    )

    fun def(id: String): LlmProviderDef = providers.firstOrNull { it.id == id } ?: providers[0]
}

data class LlmSettings(
    val mode: LlmMode = LlmMode.OFFLINE,
    val provider: String = "OPENROUTER",
    val model: String = "",
    val baseUrl: String = "",
    val apiKey: String = "",
    val marketApiKey: String = "",
    val dataSource: DataSource = DataSource.YAHOO,
    /** Last 4 chars of the saved key, stored in plaintext so the UI can prove a key is saved without decrypting or exposing it. */
    val apiKeyHint: String = "",
) {
    val effectiveModel: String get() = model.ifBlank { LlmCatalog.def(provider).defaultModel }
    val effectiveBaseUrl: String
        get() = baseUrl.ifBlank { LlmCatalog.def(provider).baseUrl }.trimEnd('/')
    val configured: Boolean get() = apiKey.isNotBlank()
}

/**
 * Encrypted storage for the user's own LLM key + market key (AES-256-GCM,
 * Android Keystore, same alias as broker keys). Keys are never logged or shown.
 */
class LlmStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("chettriz_llm", Context.MODE_PRIVATE)

    fun load(): LlmSettings = LlmSettings(
        mode = runCatching { LlmMode.valueOf(prefs.getString("mode", LlmMode.OFFLINE.name) ?: "OFFLINE") }
            .getOrDefault(LlmMode.OFFLINE),
        provider = prefs.getString("provider", "OPENROUTER") ?: "OPENROUTER",
        model = prefs.getString("model", "") ?: "",
        baseUrl = prefs.getString("baseUrl", "") ?: "",
        apiKey = prefs.getString("apiKey_enc", "")?.takeIf { it.isNotBlank() }?.let { decrypt(it) } ?: "",
        marketApiKey = prefs.getString("marketApiKey_enc", "")?.takeIf { it.isNotBlank() }?.let { decrypt(it) } ?: "",
        dataSource = runCatching { DataSource.valueOf(prefs.getString("dataSource", DataSource.YAHOO.name) ?: "YAHOO") }
            .getOrDefault(DataSource.YAHOO),
        apiKeyHint = prefs.getString("apiKeyHint", "") ?: "",
    )

    fun save(s: LlmSettings) {
        prefs.edit()
            .putString("mode", s.mode.name)
            .putString("provider", s.provider)
            .putString("model", s.model.trim())
            .putString("baseUrl", s.baseUrl.trim())
            .putString("dataSource", s.dataSource.name)
            .putString("apiKey_enc", s.apiKey.trim().takeIf { it.isNotBlank() }?.let { encrypt(it) } ?: "")
            .putString("marketApiKey_enc", s.marketApiKey.trim().takeIf { it.isNotBlank() }?.let { encrypt(it) } ?: "")
            .putString("apiKeyHint", s.apiKey.trim().takeLast(4))
            // commit() (synchronous disk write), NOT apply(): with apply() the key can be
            // lost if the process is killed before the async disk flush happens.
            .commit()
    }

    fun wipeKeys() {
        prefs.edit().putString("apiKey_enc", "").putString("marketApiKey_enc", "").putString("apiKeyHint", "").commit()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val ct = Base64.encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        return "$iv|$ct"
    }

    private fun decrypt(stored: String): String = try {
        val parts = stored.split("|")
        if (parts.size != 2) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE, secretKey(),
            GCMParameterSpec(GCM_TAG_BITS, Base64.decode(parts[0], Base64.NO_WRAP)),
        )
        String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
    } catch (e: Exception) {
        ""
    }

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore")
        ks.load(null)
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "chettriz_broker_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}

/**
 * Blocking HTTP LLM client (call from IO dispatcher only).
 * Supports OpenAI-compatible /chat/completions (OpenAI, OpenRouter, Groq, custom)
 * and Google Gemini generateContent. Parsers are pure string functions (JVM-testable).
 */
object LlmClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun chat(settings: LlmSettings, system: String, user: String): String {
        if (settings.apiKey.isBlank()) throw IOException("No LLM API key saved - add one in AI Settings (More tab)")
        val def = LlmCatalog.def(settings.provider)
        return if (def.gemini) chatGemini(settings, system, user)
        else chatOpenAiCompat(settings, system, user)
    }

    fun testConnection(settings: LlmSettings): String = chat(settings, "You are a connectivity checker.", "Reply with exactly: OK")

    private fun chatOpenAiCompat(settings: LlmSettings, system: String, user: String): String {
        val base = settings.effectiveBaseUrl
        if (!base.startsWith("http")) throw IOException("Invalid base URL: $base")
        val messages = JSONArray()
        if (system.isNotBlank()) messages.put(JSONObject().put("role", "system").put("content", system))
        messages.put(JSONObject().put("role", "user").put("content", user))
        val bodyJson = JSONObject()
            .put("model", settings.effectiveModel)
            .put("messages", messages)
            .put("temperature", 0.4)
            .put("max_tokens", 800)
            .toString()
        val req = Request.Builder()
            .url("$base/chat/completions")
            .header("Authorization", "Bearer ${settings.apiKey}")
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: throw IOException("Empty response (HTTP ${resp.code})")
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}: ${body.take(180)}")
            return parseOpenAi(body).ifBlank { throw IOException("Model returned no text") }
        }
    }

    private fun chatGemini(settings: LlmSettings, system: String, user: String): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/" +
            URLEncoder.encode(settings.effectiveModel, "UTF-8") +
            ":generateContent?key=" + URLEncoder.encode(settings.apiKey, "UTF-8")
        val bodyJson = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", user)))))
            .put("generationConfig", JSONObject().put("temperature", 0.4).put("maxOutputTokens", 800))
            .toString()
        val req = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: throw IOException("Empty response (HTTP ${resp.code})")
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}: ${body.take(180)}")
            return parseGemini(body).ifBlank { throw IOException("Model returned no text") }
        }
    }

    /** Extract choices[0].message.content via regex (no org.json dependency). Pure. */
    fun parseOpenAi(body: String): String {
        val m = Regex(""""content"\s*:\s*"((?:\\.|[^"\\])*)"""").find(body) ?: return ""
        return unescapeJson(m.groupValues[1]).trim()
    }

    /** Extract candidates[0].content.parts[0].text via regex. Pure. */
    fun parseGemini(body: String): String {
        val m = Regex(""""text"\s*:\s*"((?:\\.|[^"\\])*)"""").find(body) ?: return ""
        return unescapeJson(m.groupValues[1]).trim()
    }

    fun unescapeJson(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    'n' -> { sb.append('\n'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    '"' -> { sb.append('"'); i += 2 }
                    '\\' -> { sb.append('\\'); i += 2 }
                    '/' -> { sb.append('/'); i += 2 }
                    'u' -> {
                        val hex = s.substring(i + 2, minOf(i + 6, s.length))
                        val code = hex.toIntOrNull(16)
                        if (code != null) sb.append(code.toChar())
                        i += 2 + hex.length
                    }
                    else -> { sb.append(s[i + 1]); i += 2 }
                }
            } else {
                sb.append(c); i++
            }
        }
        return sb.toString()
    }
}

/**
 * Routes assistant/CEO questions by [LlmSettings.mode]. Offline behaviour is the
 * existing deterministic AiEngine/CeoAgent; online failures always fall back
 * honestly and say so (never fake a live answer).
 */
object AiRouter {

    fun assistantReply(settings: LlmSettings, user: String, context: String, offline: () -> String): String =
        route(settings, user, context, "Chettriz AI assistant", offline)

    fun ceoReply(settings: LlmSettings, user: String, context: String, offline: () -> String): String =
        route(settings, user, context, "Chettriz CEO agent", offline)

    private fun route(
        settings: LlmSettings,
        user: String,
        context: String,
        persona: String,
        offline: () -> String,
    ): String {
        if (settings.mode == LlmMode.OFFLINE || !settings.configured) return offline()
        val system = "You are the $persona inside the Chettriz AI Trader Android app for Indian markets. " +
            "Answer helpfully and concisely in plain English. Education only - never give personalised financial advice, " +
            "never claim data is live unless stated. Current app context: $context"
        return try {
            LlmClient.chat(settings, system, user)
        } catch (e: Exception) {
            if (settings.mode == LlmMode.ONLINE) {
                "⚠ Online AI unavailable (${e.message?.take(140)}). Showing the built-in offline answer instead:\n\n" + offline()
            } else {
                offline()
            }
        }
    }
}
