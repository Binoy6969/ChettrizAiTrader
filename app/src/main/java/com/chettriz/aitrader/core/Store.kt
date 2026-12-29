package com.chettriz.aitrader.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A price alert (UI lane renders/edits these; [AppStore] persists them). */
data class PriceAlert(
    val id: String,
    val symbol: String,
    val above: Boolean,
    val threshold: Double,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * Encrypted broker credential store.
 *
 * Values for each broker are JSON-encoded and encrypted with AES-256-GCM under a key
 * held in the Android Keystore (alias `chettriz_broker_key`); only
 * `Base64(iv)|Base64(ciphertext)` lands in SharedPreferences (`chettriz_brokers`),
 * one entry per broker id. Plaintext secrets are never written to preferences.
 * If the keystore key is lost (app data cleared / key invalidated) [load] returns an
 * empty map rather than crashing - the user simply re-enters credentials.
 */
class BrokerStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Master switch the UI must check before any live order. Default false. */
    var liveOrdersEnabled: Boolean
        get() = prefs.getBoolean(KEY_LIVE_ORDERS, false)
        set(value) {
            prefs.edit().putBoolean(KEY_LIVE_ORDERS, value).apply()
        }

    @Synchronized
    fun save(id: BrokerId, values: Map<String, String>) {
        val json = JSONObject()
        for ((k, v) in values) json.put(k, v)
        val encrypted = encrypt(json.toString())
        prefs.edit().putString(prefKey(id), encrypted).apply()
    }

    @Synchronized
    fun load(id: BrokerId): Map<String, String> {
        val stored = prefs.getString(prefKey(id), null) ?: return emptyMap()
        return try {
            val plain = decrypt(stored)
            val json = JSONObject(plain)
            val out = LinkedHashMap<String, String>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[k] = json.optString(k, "")
            }
            out
        } catch (e: Exception) {
            emptyMap()
        }
    }

    @Synchronized
    fun wipe(id: BrokerId) {
        prefs.edit().remove(prefKey(id)).apply()
    }

    /** Values with secret fields masked as "••••<last4>" (non-secret fields shown raw). */
    fun masked(id: BrokerId): Map<String, String> {
        val values = load(id)
        if (values.isEmpty()) return emptyMap()
        val secretKeys = BrokerCatalog.def(id).fields.filter { it.secret }.map { it.key }.toSet()
        return values.mapValues { (k, v) ->
            if (k in secretKeys && v.isNotEmpty()) "••••" + v.takeLast(4) else v
        }
    }

    fun isConfigured(id: BrokerId): Boolean = load(id).isNotEmpty()

    private fun prefKey(id: BrokerId): String = "broker_" + id.name

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val ctB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "$ivB64|$ctB64"
    }

    private fun decrypt(stored: String): String {
        val parts = stored.split("|", limit = 2)
        require(parts.size == 2) { "Malformed stored secret" }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)
        val existing = keyStore.getEntry(KEY_ALIAS, null)
        if (existing is KeyStore.SecretKeyEntry) return existing.secretKey
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val PREFS_NAME = "chettriz_brokers"
        private const val KEY_ALIAS = "chettriz_broker_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val KEY_LIVE_ORDERS = "live_orders_enabled"
    }
}

/**
 * Plain (non-secret) app persistence in SharedPreferences (`chettriz_store`):
 * strategies, deployments, closed trades, watchlist, price alerts, paper cash and
 * the user's name/phone. Broker credentials do NOT belong here - see [BrokerStore].
 * Serialization is org.json based (Android-only, intentionally not unit-tested on
 * the JVM where org.json is stubbed).
 */
class AppStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var paperCash: Double
        get() = prefs.getLong(KEY_PAPER_CASH_BITS, java.lang.Double.doubleToLongBits(1_000_000.0))
            .let { java.lang.Double.longBitsToDouble(it) }
        set(value) {
            prefs.edit().putLong(KEY_PAPER_CASH_BITS, java.lang.Double.doubleToLongBits(value)).apply()
        }

    var userName: String
        get() = prefs.getString(KEY_USER_NAME, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_USER_NAME, value).apply()
        }

    var userPhone: String
        get() = prefs.getString(KEY_USER_PHONE, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_USER_PHONE, value).apply()
        }

    // ---------- strategies ----------

    fun saveStrategies(strategies: List<Strategy>) {
        val arr = JSONArray()
        for (s in strategies) arr.put(strategyToJson(s))
        prefs.edit().putString(KEY_STRATEGIES, arr.toString()).apply()
    }

    fun loadStrategies(): MutableList<Strategy> {
        val raw = prefs.getString(KEY_STRATEGIES, null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<Strategy>(arr.length())
            for (i in 0 until arr.length()) out.add(strategyFromJson(arr.getJSONObject(i)))
            out
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    // ---------- deployments ----------

    fun saveDeployments(deployments: List<Deployment>) {
        val arr = JSONArray()
        for (d in deployments) arr.put(deploymentToJson(d))
        prefs.edit().putString(KEY_DEPLOYMENTS, arr.toString()).apply()
    }

    fun loadDeployments(): MutableList<Deployment> {
        val raw = prefs.getString(KEY_DEPLOYMENTS, null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<Deployment>(arr.length())
            for (i in 0 until arr.length()) out.add(deploymentFromJson(arr.getJSONObject(i)))
            out
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    // ---------- trades ----------

    fun saveTrades(trades: List<ClosedTrade>) {
        val arr = JSONArray()
        for (t in trades) arr.put(tradeToJson(t))
        prefs.edit().putString(KEY_TRADES, arr.toString()).apply()
    }

    fun loadTrades(): MutableList<ClosedTrade> {
        val raw = prefs.getString(KEY_TRADES, null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<ClosedTrade>(arr.length())
            for (i in 0 until arr.length()) out.add(tradeFromJson(arr.getJSONObject(i)))
            out
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    // ---------- watchlist ----------

    fun saveWatchlist(symbols: List<String>) {
        val arr = JSONArray()
        for (s in symbols) arr.put(s)
        prefs.edit().putString(KEY_WATCHLIST, arr.toString()).apply()
    }

    /** Stored watchlist, or the first 6 synthetic symbols when nothing was saved yet. */
    fun loadWatchlist(): MutableList<String> {
        if (!prefs.contains(KEY_WATCHLIST)) {
            return SyntheticMarket.symbols.take(6).map { it.symbol }.toMutableList()
        }
        return try {
            val arr = JSONArray(prefs.getString(KEY_WATCHLIST, "[]"))
            val out = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) out.add(arr.optString(i))
            out
        } catch (e: Exception) {
            SyntheticMarket.symbols.take(6).map { it.symbol }.toMutableList()
        }
    }

    // ---------- alerts ----------

    fun saveAlerts(alerts: List<PriceAlert>) {
        val arr = JSONArray()
        for (a in alerts) {
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("symbol", a.symbol)
                    .put("above", a.above)
                    .put("threshold", a.threshold)
                    .put("enabled", a.enabled)
                    .put("createdAt", a.createdAt),
            )
        }
        prefs.edit().putString(KEY_ALERTS, arr.toString()).apply()
    }

    fun loadAlerts(): MutableList<PriceAlert> {
        val raw = prefs.getString(KEY_ALERTS, null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<PriceAlert>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    PriceAlert(
                        id = o.optString("id"),
                        symbol = o.optString("symbol"),
                        above = o.optBoolean("above", true),
                        threshold = o.optDouble("threshold", 0.0),
                        enabled = o.optBoolean("enabled", true),
                        createdAt = o.optLong("createdAt", 0L),
                    ),
                )
            }
            out
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    // ---------- JSON mapping helpers ----------

    private fun conditionToJson(c: Condition): JSONObject = JSONObject()
        .put("leftKind", c.leftKind.name)
        .put("leftPeriod", c.leftPeriod)
        .put("op", c.op.name)
        .put("rightKind", c.rightKind?.name ?: JSONObject.NULL)
        .put("rightPeriod", c.rightPeriod)
        .put("rightValue", c.rightValue ?: JSONObject.NULL)

    private fun conditionFromJson(o: JSONObject): Condition = Condition(
        leftKind = enumValue(SeriesKind::class.java, o.optString("leftKind"), SeriesKind.CLOSE),
        leftPeriod = o.optInt("leftPeriod", 0),
        op = enumValue(Op::class.java, o.optString("op"), Op.GT),
        rightKind = if (o.isNull("rightKind")) null
        else enumValue(SeriesKind::class.java, o.optString("rightKind"), SeriesKind.CLOSE),
        rightPeriod = o.optInt("rightPeriod", 0),
        rightValue = if (o.isNull("rightValue")) null else o.optDouble("rightValue"),
    )

    private fun ruleToJson(r: Rule): JSONObject {
        val arr = JSONArray()
        for (c in r.conditions) arr.put(conditionToJson(c))
        return JSONObject().put("combine", r.combine.name).put("conditions", arr)
    }

    private fun ruleFromJson(o: JSONObject?): Rule {
        if (o == null) return Rule(Combine.AND, emptyList())
        val arr = o.optJSONArray("conditions") ?: JSONArray()
        val conditions = ArrayList<Condition>(arr.length())
        for (i in 0 until arr.length()) conditions.add(conditionFromJson(arr.getJSONObject(i)))
        return Rule(
            combine = enumValue(Combine::class.java, o.optString("combine"), Combine.AND),
            conditions = conditions,
        )
    }

    private fun strategyToJson(s: Strategy): JSONObject = JSONObject()
        .put("id", s.id)
        .put("name", s.name)
        .put("symbol", s.symbol)
        .put("timeframe", s.timeframe)
        .put("capital", s.capital)
        .put("qty", s.qty)
        .put("direction", s.direction.name)
        .put("slPct", s.slPct)
        .put("tpPct", s.tpPct)
        .put("trailingPct", s.trailingPct)
        .put("rule", ruleToJson(s.rule))
        .put("enabled", s.enabled)
        .put("createdAt", s.createdAt)
        .put("source", s.source)

    private fun strategyFromJson(o: JSONObject): Strategy = Strategy(
        id = o.optString("id"),
        name = o.optString("name"),
        symbol = o.optString("symbol", "NIFTY"),
        timeframe = o.optString("timeframe", "5m"),
        capital = o.optDouble("capital", 100000.0),
        qty = o.optInt("qty", 1),
        direction = enumValue(Direction::class.java, o.optString("direction"), Direction.LONG_ONLY),
        slPct = o.optDouble("slPct", 0.0),
        tpPct = o.optDouble("tpPct", 0.0),
        trailingPct = o.optDouble("trailingPct", 0.0),
        rule = ruleFromJson(o.optJSONObject("rule")),
        enabled = o.optBoolean("enabled", true),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        source = o.optString("source", "manual"),
    )

    private fun deploymentToJson(d: Deployment): JSONObject = JSONObject()
        .put("id", d.id)
        .put("strategyId", d.strategyId)
        .put("strategyName", d.strategyName)
        .put("symbol", d.symbol)
        .put("timeframe", d.timeframe)
        .put("mode", d.mode.name)
        .put("brokerId", d.brokerId)
        .put("status", d.status.name)
        .put("capital", d.capital)
        .put("qty", d.qty)
        .put("direction", d.direction.name)
        .put("slPct", d.slPct)
        .put("tpPct", d.tpPct)
        .put("trailingPct", d.trailingPct)
        .put("rule", ruleToJson(d.rule))
        .put("deployedAt", d.deployedAt)
        .put("note", d.note)

    private fun deploymentFromJson(o: JSONObject): Deployment = Deployment(
        id = o.optString("id"),
        strategyId = o.optString("strategyId"),
        strategyName = o.optString("strategyName"),
        symbol = o.optString("symbol", "NIFTY"),
        timeframe = o.optString("timeframe", "5m"),
        mode = enumValue(TradeMode::class.java, o.optString("mode"), TradeMode.PAPER),
        brokerId = o.optString("brokerId", "PAPER"),
        status = enumValue(DeploymentStatus::class.java, o.optString("status"), DeploymentStatus.STOPPED),
        capital = o.optDouble("capital", 100000.0),
        qty = o.optInt("qty", 1),
        direction = enumValue(Direction::class.java, o.optString("direction"), Direction.LONG_ONLY),
        slPct = o.optDouble("slPct", 0.0),
        tpPct = o.optDouble("tpPct", 0.0),
        trailingPct = o.optDouble("trailingPct", 0.0),
        rule = ruleFromJson(o.optJSONObject("rule")),
        deployedAt = o.optLong("deployedAt", System.currentTimeMillis()),
        note = o.optString("note", ""),
    )

    private fun tradeToJson(t: ClosedTrade): JSONObject = JSONObject()
        .put("id", t.id)
        .put("strategyId", t.strategyId)
        .put("strategyName", t.strategyName)
        .put("symbol", t.symbol)
        .put("side", t.side)
        .put("entryTime", t.entryTime)
        .put("exitTime", t.exitTime)
        .put("entryPrice", t.entryPrice)
        .put("exitPrice", t.exitPrice)
        .put("qty", t.qty)
        .put("pnl", t.pnl)
        .put("reason", t.reason)

    private fun tradeFromJson(o: JSONObject): ClosedTrade = ClosedTrade(
        id = o.optString("id"),
        strategyId = o.optString("strategyId"),
        strategyName = o.optString("strategyName"),
        symbol = o.optString("symbol"),
        side = o.optString("side", "LONG"),
        entryTime = o.optLong("entryTime", 0L),
        exitTime = o.optLong("exitTime", 0L),
        entryPrice = o.optDouble("entryPrice", 0.0),
        exitPrice = o.optDouble("exitPrice", 0.0),
        qty = o.optInt("qty", 0),
        pnl = o.optDouble("pnl", 0.0),
        reason = o.optString("reason", "EXIT"),
    )

    private fun <T : Enum<T>> enumValue(type: Class<T>, name: String?, fallback: T): T {
        if (name.isNullOrBlank()) return fallback
        return try {
            java.lang.Enum.valueOf(type, name)
        } catch (e: Exception) {
            fallback
        }
    }

    companion object {
        private const val PREFS_NAME = "chettriz_store"
        private const val KEY_STRATEGIES = "strategies"
        private const val KEY_DEPLOYMENTS = "deployments"
        private const val KEY_TRADES = "trades"
        private const val KEY_WATCHLIST = "watchlist"
        private const val KEY_ALERTS = "alerts"
        private const val KEY_PAPER_CASH_BITS = "paper_cash_bits"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_USER_PHONE = "user_phone"
    }
}
