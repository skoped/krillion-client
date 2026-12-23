package io.krillion.client

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Everything this client knows about krillion.io lives here.
 *
 * The endpoints, field names and the Firebase web config below were read from
 * the live site (its HTML, its JS bundles and the network calls it makes).
 */
object Krillion {
    const val BASE = "https://krillion.io"
    const val FIREBASE_API_KEY = "AIzaSyBaZVDjFZV4zv5OaOApvy-nVQSOl0bf_ok"
    const val FIREBASE_AUTH_DOMAIN = "krillion.io"
    const val FIREBASE_PROJECT_ID = "krillion-io"
    const val FIREBASE_APP_ID = "1:167885572463:web:e35c5630d193922e33409a"

    /** Dive #1 was played on this date (America/New_York). */
    const val DAY_ONE = "2026-07-16"
    const val ROUNDS = 7
    const val ANSWER_MS = 25_000L
    const val PREVIEW_MS = 2_500L
    const val MAX_SCORE = 700
    const val METRES_PER_POINT = 10
}

data class Tier(
    val id: String,
    val name: String,
    val score: Int,
    val emoji: String,
    val blurb: String,
    val color: Long
)

val TIERS = listOf(
    Tier("plankton", "Plankton", 10, "🫧", "The answer everyone blurts out.", 0xFF8FA3C4),
    Tier("tooclever", "Too Clever", 15, "🤡", "A famously “obscure” pick. Everyone reaches for it.", 0xFFFF9F43),
    Tier("schooler", "Schooler", 30, "🐟", "Solid — swims with the school.", 0xFF4DE3FF),
    Tier("rare", "Rare", 60, "🦑", "Genuinely uncommon. Nice pull.", 0xFFFF5252),
    Tier("deepcut", "Deep Cut", 85, "🏮", "True obscurity. Few go this deep.", 0xFF9D7BFF),
    Tier("krillion", "One in a Krillion", 100, "🌟", "The designated gem. Trench floor.", 0xFFFFD166)
)

fun tierFor(id: String?): Tier? = TIERS.firstOrNull { it.id == id }

data class ScoreBand(val min: Int, val tier: String, val range: String, val verdict: String)

val SCORE_BANDS = listOf(
    ScoreBand(0, "plankton", "0–150", "Plankton. Plenty of ocean left down there."),
    ScoreBand(151, "schooler", "151–250", "Schooler. Swimming with the school."),
    ScoreBand(251, "rare", "251–350", "Rare. Below the thermocline. Nice."),
    ScoreBand(351, "deepcut", "351–449", "Deep cut. Seriously deep dive."),
    ScoreBand(450, "krillion", "450+", "One in a krillion. Trench dweller. Absurd.")
)

fun bandFor(score: Int): ScoreBand = SCORE_BANDS.lastOrNull { score >= it.min } ?: SCORE_BANDS.first()

/** Date label for a dive number (dive #1 = 2026-07-16, America/New_York). */
fun dayDate(day: Int): String =
    LocalDate.parse(Krillion.DAY_ONE).plusDays((day - 1).toLong())
        .format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US))

data class Prompt(val id: String, val text: String)

data class DiveGame(
    val game: Int,
    val date: String,
    val version: String,
    val prompts: List<Prompt>,
    val isArchive: Boolean
)

data class SubmitOutcome(
    val accepted: Boolean = false,
    val correction: String? = null,
    val checkSpelling: Boolean = false,
    val rejectionReason: String? = null,
    val answer: String? = null,
    val displayAnswer: String? = null,
    val tier: String? = null,
    val score: Int = 0,
    val quip: String? = null,
    val receipt: String? = null,
    val blocked: Boolean = false
)

data class CompleteOutcome(
    val betterThan: Double? = null,
    val dist: List<Int> = emptyList(),
    val sample: Int = 0
)

sealed class ArchiveLoad {
    data class Ok(val game: DiveGame) : ArchiveLoad()
    data object Locked : ArchiveLoad()
    data class Missing(val lastGame: Int?) : ArchiveLoad()
    data class Fail(val message: String) : ArchiveLoad()
}

data class Account(val uid: String, val email: String, val name: String, val photo: String)

data class RoundResult(
    val promptId: String,
    val promptText: String,
    val rawAnswer: String?,
    val answer: String?,
    val displayAnswer: String?,
    val tier: String?,
    val score: Int,
    val quip: String?,
    val receipt: String?
)

class HttpResult(val code: Int, val body: String) {
    fun json(): JSONObject? = runCatching { JSONObject(body) }.getOrNull()
}

suspend fun httpJson(
    method: String,
    url: String,
    body: JSONObject? = null,
    headers: Map<String, String> = emptyMap(),
    bodyText: String? = null,
    contentType: String = "application/json"
): HttpResult = withContext(Dispatchers.IO) {
    var conn: HttpURLConnection? = null
    try {
        conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "KrillionClient/1.0 (Android)")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            val payload = bodyText ?: body?.toString()
            if (payload != null) {
                doOutput = true
                setRequestProperty("Content-Type", contentType)
            }
        }
        val payload = bodyText ?: body?.toString()
        if (payload != null) {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use(BufferedReader::readText) ?: ""
        HttpResult(code, text)
    } catch (e: Exception) {
        HttpResult(0, "{\"error\":\"network\"}")
    } finally {
        conn?.disconnect()
    }
}

private fun parsePrompts(array: JSONArray?): List<Prompt> {
    val out = ArrayList<Prompt>()
    if (array == null) return out
    for (i in 0 until array.length()) {
        val o = array.optJSONObject(i) ?: continue
        val id = o.optString("id").ifEmpty { o.optString("round") }
        val text = o.optString("text").ifEmpty { o.optString("promptText") }
        if (id.isNotEmpty() && text.isNotEmpty()) out.add(Prompt(id, text))
    }
    return out
}

suspend fun fetchToday(): Result<DiveGame> {
    val res = httpJson("GET", "${Krillion.BASE}/api/today")
    val o = res.json()
    if (res.code != 200 || o == null) {
        return Result.failure(Exception(o?.optString("error")?.ifEmpty { null } ?: "Couldn't load today's dive"))
    }
    val prompts = parsePrompts(o.optJSONArray("prompts"))
    if (prompts.size != Krillion.ROUNDS) return Result.failure(Exception("Today's dive looks incomplete. Try again."))
    val date = o.optString("date")
    return Result.success(
        DiveGame(
            game = o.optInt("dayNumber", 0),
            date = date,
            version = date,
            prompts = prompts,
            isArchive = false
        )
    )
}

suspend fun fetchArchive(day: Int, prefs: Prefs, allowRestore: Boolean = true): ArchiveLoad {
    val res = httpJson(
        "GET",
        "${Krillion.BASE}/api/archive/$day",
        headers = mapOf("x-krillion-unlock" to (prefs.unlockToken ?: ""))
    )
    if (res.code == 402) {
        if (allowRestore && prefs.refreshToken != null && prefs.unlockToken == null) {
            restorePurchases(prefs)
            if (prefs.unlockToken != null) return fetchArchive(day, prefs, allowRestore = false)
        }
        return ArchiveLoad.Locked
    }
    val o = res.json()
    if (res.code == 404) return ArchiveLoad.Missing(o?.optInt("lastGame", -1)?.takeIf { it > 0 })
    if (res.code != 200 || o == null) {
        return ArchiveLoad.Fail(o?.optString("error")?.ifEmpty { null } ?: "Couldn't load dive #$day")
    }
    var prompts = parsePrompts(o.optJSONArray("prompts"))
    if (prompts.isEmpty()) prompts = parsePrompts(o.optJSONArray("rounds"))
    if (prompts.size != Krillion.ROUNDS) return ArchiveLoad.Fail("Dive #$day looks incomplete. Try again.")
    return ArchiveLoad.Ok(
        DiveGame(
            game = o.optInt("game", day),
            date = o.optString("date"),
            version = o.optString("version"),
            prompts = prompts,
            isArchive = true
        )
    )
}

private fun parseSubmit(res: HttpResult): SubmitOutcome {
    if (res.code == 403) {
        return SubmitOutcome(
            blocked = true,
            rejectionReason = "Krillion blocked this request (rate limit or check). Wait a moment and try again."
        )
    }
    val o = res.json() ?: return SubmitOutcome(rejectionReason = "signal lost. try again.")
    if (res.code !in 200..299) {
        return SubmitOutcome(
            blocked = res.code == 429,
            rejectionReason = o.optString("error").ifEmpty { "signal lost. try again." }
        )
    }
    if (o.has("correction") && !o.isNull("correction")) {
        return SubmitOutcome(correction = o.optString("correction"))
    }
    if (o.optBoolean("accepted", false)) {
        val tier = o.optString("tier").ifEmpty { null }
        val score = if (o.has("score")) o.optInt("score") else (tierFor(tier)?.score ?: 0)
        return SubmitOutcome(
            accepted = true,
            answer = o.optString("answer").ifEmpty { null },
            displayAnswer = o.optString("displayAnswer").ifEmpty { null },
            tier = tier,
            score = score,
            quip = o.optString("quip").ifEmpty { null },
            receipt = o.optString("receipt").ifEmpty { null }
        )
    }
    return SubmitOutcome(
        checkSpelling = o.optBoolean("checkSpelling", false),
        rejectionReason = o.optString("rejectionReason").ifEmpty { null }
    )
}

suspend fun submitAnswer(
    game: DiveGame,
    promptId: String,
    answer: String,
    playerId: String,
    runId: String,
    prefs: Prefs
): SubmitOutcome {
    return if (game.isArchive) {
        val body = JSONObject()
            .put("round", promptId)
            .put("answer", answer)
            .put("previewCorrection", false)
            .put("version", game.version)
            .put("playerId", playerId)
            .put("runId", runId)
        parseSubmit(
            httpJson(
                "POST",
                "${Krillion.BASE}/api/archive/${game.game}/submit",
                body,
                headers = mapOf("x-krillion-unlock" to (prefs.unlockToken ?: ""))
            )
        )
    } else {
        val body = JSONObject()
            .put("date", game.date)
            .put("promptId", promptId)
            .put("answer", answer)
            .put("previewCorrection", false)
            .put("playerId", playerId)
            .put("runId", runId)
        parseSubmit(httpJson("POST", "${Krillion.BASE}/api/submit", body))
    }
}

private fun parseComplete(res: HttpResult): CompleteOutcome {
    if (res.code !in 200..299) return CompleteOutcome()
    val o = res.json() ?: return CompleteOutcome()
    val dist = ArrayList<Int>()
    o.optJSONArray("dist")?.let { a -> for (i in 0 until a.length()) dist.add(a.optInt(i)) }
    return CompleteOutcome(
        betterThan = if (o.has("betterThan") && !o.isNull("betterThan")) o.optDouble("betterThan") else null,
        dist = dist,
        sample = o.optInt("sample", 0)
    )
}

private suspend fun zeroReceipts(game: DiveGame, results: List<RoundResult>, prefs: Prefs): List<String> {
    val receipts = ArrayList<String>()
    val playerId = prefs.playerId
    for (r in results) {
        var rc = r.receipt
        if (rc == null) {
            rc = if (game.isArchive) {
                val body = JSONObject()
                    .put("round", r.promptId).put("answer", "").put("previewCorrection", false)
                    .put("version", game.version).put("playerId", playerId)
                httpJson(
                    "POST",
                    "${Krillion.BASE}/api/archive/${game.game}/submit",
                    body,
                    headers = mapOf("x-krillion-unlock" to (prefs.unlockToken ?: ""))
                ).json()?.optString("receipt")?.ifEmpty { null }
            } else {
                val body = JSONObject()
                    .put("date", game.date).put("playerId", playerId)
                    .put("promptId", r.promptId).put("answer", "")
                httpJson("POST", "${Krillion.BASE}/api/submit", body).json()?.optString("receipt")?.ifEmpty { null }
            }
        }
        if (rc != null) receipts.add(rc)
    }
    return receipts
}

suspend fun completeDive(
    game: DiveGame,
    results: List<RoundResult>,
    score: Int,
    runId: String,
    prefs: Prefs
): CompleteOutcome {
    val receipts = zeroReceipts(game, results, prefs)
    if (receipts.size != Krillion.ROUNDS) return CompleteOutcome()
    return if (game.isArchive) {
        val body = JSONObject()
            .put("playerId", prefs.playerId)
            .put("score", score)
            .put("receipts", JSONArray(receipts))
            .put("version", game.version)
        parseComplete(
            httpJson(
                "POST",
                "${Krillion.BASE}/api/archive/${game.game}/complete",
                body,
                headers = mapOf("x-krillion-unlock" to (prefs.unlockToken ?: ""))
            )
        )
    } else {
        val body = JSONObject()
            .put("date", game.date)
            .put("playerId", prefs.playerId)
            .put("score", score)
            .put("record", true)
            .put("runId", runId)
            .put("receipts", JSONArray(receipts))
        parseComplete(httpJson("POST", "${Krillion.BASE}/api/today/complete", body))
    }
}

/** Trade the Firebase refresh token for a fresh ID token. */
suspend fun refreshIdToken(prefs: Prefs, force: Boolean = false): String? {
    val rt = prefs.refreshToken ?: return null
    val cached = prefs.idToken
    if (!force && cached != null && System.currentTimeMillis() < prefs.idTokenExpiry - 60_000L) return cached
    val form = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(rt, "UTF-8")
    val res = httpJson(
        "POST",
        "https://securetoken.googleapis.com/v1/token?key=${Krillion.FIREBASE_API_KEY}",
        bodyText = form,
        contentType = "application/x-www-form-urlencoded"
    )
    if (res.code !in 200..299) {
        // A rejected refresh token means the session is gone.
        if (res.code in 400..403) prefs.clearSession()
        return null
    }
    val o = res.json() ?: return null
    val id = o.optString("id_token")
    if (id.isEmpty()) return null
    prefs.idToken = id
    prefs.idTokenExpiry = System.currentTimeMillis() + (o.optString("expires_in").toLongOrNull() ?: 3600L) * 1000L
    val newRefresh = o.optString("refresh_token")
    if (newRefresh.isNotEmpty()) prefs.refreshToken = newRefresh
    return id
}

/**
 * Ask krillion.io to restore purchases (and the archive unlock) for the signed-in
 * account. This is the same call the site makes after Google sign-in.
 */
suspend fun restorePurchases(prefs: Prefs): String {
    val idToken = refreshIdToken(prefs, force = true) ?: return "Sign in again to restore purchases."
    val res = httpJson("POST", "${Krillion.BASE}/api/restore", JSONObject().put("idToken", idToken))
    if (res.code == 404) return "No purchases found on this account. Progress sync is free."
    if (res.code == 429) return "Purchase restore reached its device limit today. Try tomorrow."
    if (res.code !in 200..299) {
        return res.json()?.optString("error")?.ifEmpty { null } ?: "Couldn't restore purchases. Try again."
    }
    val o = res.json() ?: return "Couldn't restore purchases. Try again."
    val token = o.optString("token").ifEmpty { null }
    if (token != null) prefs.unlockToken = token
    var found = token != null
    o.optJSONObject("packs")?.let { packs ->
        val keys = packs.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = packs.optString(k)
            if (v.isNotEmpty()) {
                found = true
                if (k == "classic" && prefs.unlockToken == null) prefs.unlockToken = v
            }
        }
    }
    return if (found) "Purchase restored. Archive dives are unlocked on this device."
    else "No purchases found on this account. Progress sync is free."
}

/** Local storage for session, settings and this device's dive history. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("krillion_client", Context.MODE_PRIVATE)

    val playerId: String
        get() = sp.getString("playerId", null)
            ?: ("kr_" + UUID.randomUUID().toString().replace("-", "")).also {
                sp.edit().putString("playerId", it).apply()
            }

    var refreshToken: String?
        get() = sp.getString("refreshToken", null)
        set(value) = sp.edit().putString("refreshToken", value).apply()

    var idToken: String?
        get() = sp.getString("idToken", null)
        set(value) = sp.edit().putString("idToken", value).apply()

    var idTokenExpiry: Long
        get() = sp.getLong("idTokenExpiry", 0L)
        set(value) = sp.edit().putLong("idTokenExpiry", value).apply()

    var unlockToken: String?
        get() = sp.getString("unlockToken", null)
        set(value) = sp.edit().putString("unlockToken", value).apply()

    var darkMode: Boolean
        get() = sp.getBoolean("darkMode", true)
        set(value) = sp.edit().putBoolean("darkMode", value).apply()

    var monet: Boolean
        get() = sp.getBoolean("monet", true)
        set(value) = sp.edit().putBoolean("monet", value).apply()

    var account: Account?
        get() {
            val raw = sp.getString("account", null) ?: return null
            return runCatching {
                val o = JSONObject(raw)
                Account(o.optString("uid"), o.optString("email"), o.optString("name"), o.optString("photo"))
            }.getOrNull()
        }
        set(value) {
            val e = sp.edit()
            if (value == null) e.remove("account") else e.putString(
                "account",
                JSONObject().put("uid", value.uid).put("email", value.email)
                    .put("name", value.name).put("photo", value.photo).toString()
            )
            e.apply()
        }

    fun saveSession(account: Account, refresh: String, id: String? = null) {
        sp.edit()
            .putString("refreshToken", refresh)
            .putString("account", JSONObject().put("uid", account.uid).put("email", account.email)
                .put("name", account.name).put("photo", account.photo).toString())
            .apply()
        if (id != null) idToken = id
    }

    fun clearSession() {
        sp.edit().remove("refreshToken").remove("idToken").remove("idTokenExpiry").remove("account").apply()
    }

    /** Completed daily dives on this device: date -> score. */
    fun saveDailyScore(date: String, score: Int) {
        val o = historyObject("dailyHistory")
        o.put(date, score)
        sp.edit().putString("dailyHistory", o.toString()).apply()
    }

    fun dailyScore(date: String): Int? {
        val o = historyObject("dailyHistory")
        return if (o.has(date)) o.optInt(date) else null
    }

    fun saveArchiveScore(day: Int, score: Int) {
        val o = historyObject("archiveHistory")
        o.put(day.toString(), score)
        sp.edit().putString("archiveHistory", o.toString()).apply()
    }

    fun archiveScore(day: Int): Int? {
        val o = historyObject("archiveHistory")
        val k = day.toString()
        return if (o.has(k)) o.optInt(k) else null
    }

    private fun historyObject(key: String): JSONObject =
        runCatching { JSONObject(sp.getString(key, "{}") ?: "{}") }.getOrDefault(JSONObject())
}
