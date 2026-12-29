package com.chettriz.aitrader.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class BrokerId(val displayName: String) {
    PAPER("Paper (built-in)"),
    ZERODHA("Zerodha Kite"),
    UPSTOX("Upstox"),
    ANGEL_ONE("Angel One"),
    FYERS("Fyers"),
    DHAN("Dhan"),
    GROWW("Groww"),
    WEBHOOK("Webhook"),
}

data class BrokerField(
    val key: String,
    val label: String,
    val hint: String,
    val secret: Boolean = true,
    val required: Boolean = true,
)

data class BrokerDef(
    val id: BrokerId,
    val summary: String,
    val fields: List<BrokerField>,
    val docsNote: String,
)

/**
 * Broker capability catalogue. Field keys are the stable contract the UI form and
 * [BrokerStore] use:
 * - ZERODHA: api_key, access_token (daily login token)
 * - UPSTOX: api_key (client id), access_token
 * - ANGEL_ONE: api_key, client_id (user id), jwt_token (session token),
 *   totp_secret (optional secret; for future automated session refresh)
 * - FYERS: client_id, access_token
 * - DHAN: client_id, access_token
 * - GROWW: api_key, api_secret (see the honest summary - no general retail API yet)
 * - WEBHOOK: url, auth_header (optional)
 */
object BrokerCatalog {
    val defs: List<BrokerDef> = listOf(
        BrokerDef(
            id = BrokerId.PAPER,
            summary = "Built-in simulated trading. No credentials, fills instantly on this device.",
            fields = emptyList(),
            docsNote = "Default mode. Orders are simulated locally by the paper engine.",
        ),
        BrokerDef(
            id = BrokerId.ZERODHA,
            summary = "Zerodha Kite Connect. Paid subscription charged by Zerodha; access token expires daily after login.",
            fields = listOf(
                BrokerField("api_key", "API Key", "Kite Connect app API key"),
                BrokerField("access_token", "Access Token", "Daily login token (regenerate after each login)"),
            ),
            docsNote = "Profile: GET api.kite.trade/user/profile. Orders: POST api.kite.trade/orders/regular.",
        ),
        BrokerDef(
            id = BrokerId.UPSTOX,
            summary = "Upstox API v2. Free developer app; access token must be refreshed on Upstox's schedule.",
            fields = listOf(
                BrokerField("api_key", "Client ID / API Key", "Upstox developer app client id"),
                BrokerField("access_token", "Access Token", "Bearer token from the Upstox login flow"),
            ),
            docsNote = "Profile: GET api-v2.upstox.com/v2/user/profile. Orders: POST api-v2.upstox.com/v2/order (needs an instrument token; the symbol is sent as fallback and Upstox may reject unknown instruments).",
        ),
        BrokerDef(
            id = BrokerId.ANGEL_ONE,
            summary = "Angel One SmartAPI. Free with an Angel One account; session JWT is typically valid for a trading day.",
            fields = listOf(
                BrokerField("api_key", "API Key", "SmartAPI API key"),
                BrokerField("client_id", "Client ID (User ID)", "Your Angel One client code, e.g. A123456"),
                BrokerField("jwt_token", "JWT Session Token", "Session token from the SmartAPI login"),
                BrokerField("totp_secret", "TOTP Secret (optional)", "Base32 TOTP secret for automated session refresh", required = false),
            ),
            docsNote = "Profile: GET apiconnect.angelone.in portfolioData. Orders: POST /rest/secure/apex/api/order/order (symbol token mapping may be required by Angel One).",
        ),
        BrokerDef(
            id = BrokerId.FYERS,
            summary = "Fyers API. Free developer app; access token must be refreshed daily.",
            fields = listOf(
                BrokerField("client_id", "Client ID (App ID)", "Fyers app id"),
                BrokerField("access_token", "Access Token", "Bearer token from the Fyers login flow"),
            ),
            docsNote = "Profile check is implemented. Order placement needs a symbol-to-instrument-id mapping that is not resolved here, so placeOrder returns an honest failure instead of a fake success - use Webhook for Fyers order relay meanwhile.",
        ),
        BrokerDef(
            id = BrokerId.DHAN,
            summary = "Dhan API. Free with a Dhan account; token validity follows Dhan policy (long-lived for API-only tokens).",
            fields = listOf(
                BrokerField("client_id", "Client ID", "Dhan client id"),
                BrokerField("access_token", "Access Token", "Dhan API access token"),
            ),
            docsNote = "Profile check is implemented. Orders need a security_id per instrument (see Dhan instrument list), which cannot be derived from the symbol alone, so placeOrder returns an honest failure - configure the mapping or use Webhook.",
        ),
        BrokerDef(
            id = BrokerId.GROWW,
            summary = "Groww does not offer a general public retail trading API yet (API access is limited/partner-based). Paper or Webhook is recommended for Groww users.",
            fields = listOf(
                BrokerField("api_key", "API Key", "If/when Groww issues you API credentials"),
                BrokerField("api_secret", "API Secret", "Treat as a secret; stored encrypted on-device"),
            ),
            docsNote = "Honest limitation: there is no public retail order API to call, so testConnection and placeOrder always fail with an explanation rather than pretending to trade.",
        ),
        BrokerDef(
            id = BrokerId.WEBHOOK,
            summary = "POSTs order JSON to any HTTPS URL - relay signals to TradingView, Tradetron, your own server, or a broker bridge.",
            fields = listOf(
                BrokerField("url", "Webhook URL", "Full https URL that receives order JSON"),
                BrokerField("auth_header", "Auth Header (optional)", "Either 'Header-Name: value' or a bare bearer token", required = false),
            ),
            docsNote = "Ping sends {\"event\":\"ping\"}; orders send {\"event\":\"order\", ...}. Success means the endpoint returned HTTP 2xx.",
        ),
    )

    fun def(id: BrokerId): BrokerDef = defs.first { it.id == id }
}

data class BrokerOrder(
    val symbol: String,
    val side: String, // "BUY" or "SELL"
    val qty: Int,
    val orderType: String = "MARKET",
    val product: String = "MIS",
    val price: Double = 0.0,
)

data class BrokerResult(
    val ok: Boolean,
    val message: String,
)

/**
 * Live broker client. Honesty rules enforced here:
 * - `ok=true` is returned **only** on an HTTP 2xx response (or for PAPER, which is
 *   explicitly simulated).
 * - GROWW always fails with an explanation (no public retail API exists).
 * - DHAN and FYERS orders fail with a "needs instrument/security id mapping"
 *   explanation because a bare symbol cannot be converted to their ids on-device.
 * - Error messages never echo credential values: response bodies are truncated to
 *   200 chars and any stored secret value found in them is scrubbed.
 */
object BrokerClient {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun missingFields(def: BrokerDef, values: Map<String, String>): List<BrokerField> =
        def.fields.filter { it.required && values[it.key].isNullOrBlank() }

    private fun scrub(text: String, values: Map<String, String>): String {
        var out = text
        for ((_, v) in values) {
            if (v.length >= 4) out = out.replace(v, "•••")
        }
        return out.take(200)
    }

    private data class HttpResult(val code: Int, val body: String)

    private fun execute(request: Request): HttpResult {
        client.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            return HttpResult(resp.code, body)
        }
    }

    private fun authHeader(req: Request.Builder, authHeaderValue: String) {
        val v = authHeaderValue.trim()
        val colon = v.indexOf(':')
        val looksLikeHeader = colon > 0 && v.substring(0, colon).none { it.isWhitespace() } &&
            v.substring(0, colon).all { it.isLetterOrDigit() || it == '-' }
        if (looksLikeHeader) {
            req.header(v.substring(0, colon).trim(), v.substring(colon + 1).trim())
        } else {
            req.header("Authorization", "Bearer $v")
        }
    }

    private fun webhookRequest(url: String, values: Map<String, String>, json: JSONObject): Request {
        val b = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .post(json.toString().toRequestBody(jsonMedia))
        val auth = values["auth_header"].orEmpty()
        if (auth.isNotBlank()) authHeader(b, auth)
        return b.build()
    }

    suspend fun testConnection(def: BrokerDef, values: Map<String, String>): BrokerResult =
        withContext(Dispatchers.IO) {
            val missing = missingFields(def, values)
            if (missing.isNotEmpty()) {
                return@withContext BrokerResult(false, "Missing: " + missing.joinToString(", ") { it.label })
            }
            when (def.id) {
                BrokerId.PAPER -> BrokerResult(true, "Paper mode ready - simulated fills, no credentials needed.")
                BrokerId.GROWW -> BrokerResult(
                    false,
                    "Groww live API is not publicly available to retail users yet - use Paper/Webhook instead.",
                )
                else -> try {
                    val result = when (def.id) {
                        BrokerId.WEBHOOK -> {
                            val url = values["url"].orEmpty()
                            val req = webhookRequest(url, values, JSONObject().put("event", "ping").put("source", "chettriz-ai-trader"))
                            execute(req)
                        }
                        BrokerId.ZERODHA -> execute(
                            Request.Builder()
                                .url("https://api.kite.trade/user/profile")
                                .header("X-Api-Key", values["api_key"].orEmpty())
                                .header("Authorization", "Bearer ${values["access_token"].orEmpty()}")
                                .header("Accept", "application/json")
                                .get().build(),
                        )
                        BrokerId.UPSTOX -> execute(
                            Request.Builder()
                                .url("https://api-v2.upstox.com/v2/user/profile")
                                .header("Authorization", "Bearer ${values["access_token"].orEmpty()}")
                                .header("Accept", "application/json")
                                .get().build(),
                        )
                        BrokerId.ANGEL_ONE -> execute(
                            Request.Builder()
                                .url("https://apiconnect.angelone.in/rest/secure/apex/api/portfolio/portfolioData")
                                .header("X-UserId", values["client_id"].orEmpty())
                                .header("X-SessionId", values["jwt_token"].orEmpty())
                                .header("X-Api-Key", values["api_key"].orEmpty())
                                .header("Authorization", "Bearer ${values["jwt_token"].orEmpty()}")
                                .header("Accept", "application/json")
                                .get().build(),
                        )
                        BrokerId.FYERS -> execute(
                            Request.Builder()
                                .url("https://api-t1.fyers.in/api/v3/profile")
                                .header("Authorization", "Bearer ${values["access_token"].orEmpty()}")
                                .header("Accept", "application/json")
                                .get().build(),
                        )
                        BrokerId.DHAN -> execute(
                            Request.Builder()
                                .url("https://api.dhan.co/v2/profile")
                                .header("access-token", values["access_token"].orEmpty())
                                .header("client-id", values["client_id"].orEmpty())
                                .header("Accept", "application/json")
                                .get().build(),
                        )
                        else -> HttpResult(0, "")
                    }
                    val body = scrub(result.body, values)
                    if (result.code in 200..299) {
                        BrokerResult(true, "HTTP ${result.code}: connection OK${if (body.isNotBlank()) " - $body" else ""}")
                    } else {
                        BrokerResult(false, "HTTP ${result.code}${if (body.isNotBlank()) ": $body" else " (check credentials/token)"}")
                    }
                } catch (e: Exception) {
                    BrokerResult(false, "Network error: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }

    suspend fun placeOrder(def: BrokerDef, values: Map<String, String>, order: BrokerOrder): BrokerResult =
        withContext(Dispatchers.IO) {
            val missing = missingFields(def, values)
            if (missing.isNotEmpty()) {
                return@withContext BrokerResult(false, "Missing: " + missing.joinToString(", ") { it.label })
            }
            when (def.id) {
                BrokerId.PAPER -> BrokerResult(
                    true,
                    "Paper order simulated: ${order.side} ${order.qty} x ${order.symbol} (${order.orderType}/${order.product}).",
                )
                BrokerId.GROWW -> BrokerResult(
                    false,
                    "Groww live API is not publicly available to retail users yet - use Paper/Webhook instead.",
                )
                BrokerId.DHAN, BrokerId.FYERS -> BrokerResult(
                    false,
                    "Needs instrument/security id mapping for ${order.symbol} - configure it under Brokers or use Webhook. " +
                        "No order was sent.",
                )
                else -> try {
                    val result = when (def.id) {
                        BrokerId.WEBHOOK -> {
                            val json = JSONObject()
                                .put("event", "order")
                                .put("source", "chettriz-ai-trader")
                                .put("symbol", order.symbol)
                                .put("side", order.side)
                                .put("qty", order.qty)
                                .put("orderType", order.orderType)
                                .put("product", order.product)
                                .put("price", order.price)
                            execute(webhookRequest(values["url"].orEmpty(), values, json))
                        }
                        BrokerId.ZERODHA -> {
                            val form = FormBody.Builder()
                                .add("exchange", "NSE")
                                .add("tradingsymbol", order.symbol)
                                .add("transaction_type", order.side)
                                .add("quantity", order.qty.toString())
                                .add("order_type", order.orderType)
                                .add("product", order.product)
                                .add("validity", "DAY")
                                .build()
                            execute(
                                Request.Builder()
                                    .url("https://api.kite.trade/orders/regular")
                                    .header("X-Api-Key", values["api_key"].orEmpty())
                                    .header("Authorization", "Bearer ${values["access_token"].orEmpty()}")
                                    .header("Accept", "application/json")
                                    .post(form)
                                    .build(),
                            )
                        }
                        BrokerId.UPSTOX -> {
                            val json = JSONObject()
                                .put("quantity", order.qty)
                                .put("product", if (order.product == "NRML") "D" else "I")
                                .put("validity", "DAY")
                                .put("price", 0)
                                .put("tag", "chettriz")
                                .put("instrument_token", values["instrument_token"] ?: order.symbol)
                                .put("order_type", order.orderType)
                                .put("transaction_type", order.side)
                                .put("disclosed_quantity", 0)
                                .put("trigger_price", 0)
                                .put("is_amo", false)
                            execute(
                                Request.Builder()
                                    .url("https://api-v2.upstox.com/v2/order")
                                    .header("Authorization", "Bearer ${values["access_token"].orEmpty()}")
                                    .header("Accept", "application/json")
                                    .post(json.toString().toRequestBody(jsonMedia))
                                    .build(),
                            )
                        }
                        BrokerId.ANGEL_ONE -> {
                            val json = JSONObject()
                                .put("symbol", order.symbol)
                                .put("exchange", "NSE")
                                .put("variety", "NORMAL")
                                .put("transactiontype", order.side)
                                .put("ordertype", order.orderType)
                                .put("producttype", order.product)
                                .put("duration", "DAY")
                                .put("quantity", order.qty.toString())
                                .put("price", "0")
                                .put("squareoff", "0")
                                .put("stoploss", "0")
                                .put("tradingsymbol", order.symbol)
                                .put("symboltoken", values["symbol_token"] ?: "")
                            execute(
                                Request.Builder()
                                    .url("https://apiconnect.angelone.in/rest/secure/apex/api/order/order")
                                    .header("X-UserId", values["client_id"].orEmpty())
                                    .header("X-SessionId", values["jwt_token"].orEmpty())
                                    .header("X-Api-Key", values["api_key"].orEmpty())
                                    .header("Authorization", "Bearer ${values["jwt_token"].orEmpty()}")
                                    .header("Accept", "application/json")
                                    .post(json.toString().toRequestBody(jsonMedia))
                                    .build(),
                            )
                        }
                        else -> HttpResult(0, "")
                    }
                    val body = scrub(result.body, values)
                    if (result.code in 200..299) {
                        BrokerResult(true, "HTTP ${result.code}: order accepted${if (body.isNotBlank()) " - $body" else ""}")
                    } else {
                        BrokerResult(false, "HTTP ${result.code}${if (body.isNotBlank()) ": $body" else " (order rejected)"}")
                    }
                } catch (e: Exception) {
                    BrokerResult(false, "Network error: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }
}
