package io.krillion.client

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

enum class DivePhase { LOADING, LOCKED, ERROR, ANSWERING, FEEDBACK, COMPLETING, DONE }

data class DiveUi(
    val phase: DivePhase = DivePhase.LOADING,
    val game: DiveGame? = null,
    val roundIndex: Int = 0,
    val preview: Boolean = false,
    val remainingMs: Long = Krillion.ANSWER_MS,
    val answerText: String = "",
    val correction: String? = null,
    val rejection: String? = null,
    val busy: Boolean = false,
    val results: List<RoundResult> = emptyList(),
    val lastResult: RoundResult? = null,
    val complete: CompleteOutcome? = null,
    val savedScore: Int? = null,
    val error: String? = null,
    val archiveDay: Int? = null,
    val todayDayNumber: Int? = null,
    val todayDate: String? = null,
    val replay: Boolean = false
) {
    val totalScore: Int get() = results.sumOf { it.score }
    val depth: Int get() = totalScore * Krillion.METRES_PER_POINT
    val currentPrompt: Prompt? get() = game?.let { it.prompts.getOrNull(roundIndex) }
}

data class SessionUi(
    val account: Account? = null,
    val signedIn: Boolean = false,
    val hasUnlock: Boolean = false,
    val busy: Boolean = false,
    val restoreMessage: String? = null,
    val loginStatus: String = ""
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)

    private val _ui = MutableStateFlow(DiveUi())
    val ui: StateFlow<DiveUi> = _ui

    private val _session = MutableStateFlow(
        SessionUi(
            account = prefs.account,
            signedIn = prefs.refreshToken != null,
            hasUnlock = prefs.unlockToken != null
        )
    )
    val session: StateFlow<SessionUi> = _session

    private var loadJob: Job? = null
    private var ticker: Job? = null
    private var loadedKey: String? = null
    private var runId: String = newRunId()
    private var previewDeadline: Long = 0L
    private var answerDeadline: Long = 0L
    private var completing = false

    init {
        // Fill in today's dive number so the archive list is ready before the Dive tab opens.
        if (_ui.value.todayDayNumber == null) {
            viewModelScope.launch {
                fetchToday().onSuccess { g ->
                    _ui.value = _ui.value.copy(todayDayNumber = g.game, todayDate = g.date)
                }
            }
        }
        // Refresh a stored session so the Settings tab shows the right state.
        if (prefs.refreshToken != null) {
            viewModelScope.launch {
                val id = refreshIdToken(prefs)
                _session.value = _session.value.copy(
                    account = prefs.account,
                    signedIn = id != null,
                    hasUnlock = prefs.unlockToken != null
                )
            }
        }
    }

    /** Refresh the dive number that the archive list counts down from. */
    fun refreshTodayInfo() {
        if (_ui.value.todayDayNumber != null) return
        viewModelScope.launch {
            fetchToday().onSuccess { g ->
                _ui.value = _ui.value.copy(todayDayNumber = g.game, todayDate = g.date)
            }
        }
    }

    private fun newRunId(): String {
        val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
        val rand = (1..24).map { alphabet[(Math.random() * alphabet.length).toInt()] }.joinToString("")
        val stamp = java.lang.Long.toString(System.currentTimeMillis(), 36).padStart(10, '0')
        return "run_${stamp}_$rand"
    }

    private fun cancelJobs() {
        loadJob?.cancel()
        ticker?.cancel()
        ticker = null
        completing = false
    }

    // ---------------------------------------------------------------- loading

    fun openToday(force: Boolean = false, replay: Boolean = false) {
        if (!force && loadedKey == "today" && _ui.value.phase !in listOf(DivePhase.LOADING, DivePhase.ERROR)) return
        loadedKey = "today"
        cancelJobs()
        runId = newRunId()
        _ui.value = DiveUi(
            phase = DivePhase.LOADING,
            todayDayNumber = _ui.value.todayDayNumber,
            todayDate = _ui.value.todayDate,
            replay = replay
        )
        loadJob = viewModelScope.launch {
            fetchToday().fold(
                onSuccess = { game ->
                    _ui.value = _ui.value.copy(
                        game = game,
                        todayDayNumber = game.game,
                        todayDate = game.date
                    )
                    val done = prefs.dailyScore(game.date)
                    if (done != null && !replay) {
                        _ui.value = _ui.value.copy(phase = DivePhase.DONE, savedScore = done)
                    } else {
                        _ui.value = _ui.value.copy(phase = DivePhase.ANSWERING, roundIndex = 0, results = emptyList())
                        startRound()
                    }
                },
                onFailure = { e ->
                    _ui.value = _ui.value.copy(
                        phase = DivePhase.ERROR,
                        error = e.message ?: "Couldn't load today's dive"
                    )
                }
            )
        }
    }

    fun openArchive(day: Int) {
        val key = "archive:$day"
        if (loadedKey == key && _ui.value.phase !in listOf(DivePhase.LOADING, DivePhase.ERROR)) return
        loadedKey = key
        cancelJobs()
        runId = newRunId()
        _ui.value = DiveUi(
            phase = DivePhase.LOADING,
            archiveDay = day,
            todayDayNumber = _ui.value.todayDayNumber,
            todayDate = _ui.value.todayDate
        )
        loadJob = viewModelScope.launch {
            when (val load = fetchArchive(day, prefs)) {
                is ArchiveLoad.Ok -> {
                    _ui.value = _ui.value.copy(game = load.game, phase = DivePhase.ANSWERING, roundIndex = 0, results = emptyList())
                    startRound()
                }
                ArchiveLoad.Locked -> _ui.value = _ui.value.copy(phase = DivePhase.LOCKED)
                is ArchiveLoad.Missing -> _ui.value = _ui.value.copy(
                    phase = DivePhase.ERROR,
                    error = "That day hasn't surfaced into the archive yet."
                )
                is ArchiveLoad.Fail -> _ui.value = _ui.value.copy(phase = DivePhase.ERROR, error = load.message)
            }
        }
    }

    // ---------------------------------------------------------------- rounds

    private fun startRound(previewMs: Long = Krillion.PREVIEW_MS) {
        ticker?.cancel()
        val now = System.currentTimeMillis()
        previewDeadline = now + previewMs
        answerDeadline = previewDeadline + Krillion.ANSWER_MS
        _ui.value = _ui.value.copy(
            phase = DivePhase.ANSWERING,
            preview = previewMs > 0,
            remainingMs = Krillion.ANSWER_MS,
            busy = false,
            correction = null,
            rejection = null
        )
        ticker = viewModelScope.launch {
            while (isActive) {
                val t = System.currentTimeMillis()
                val cur = _ui.value
                if (cur.phase != DivePhase.ANSWERING) break
                if (t < previewDeadline) {
                    if (!cur.preview) _ui.value = cur.copy(preview = true, remainingMs = Krillion.ANSWER_MS)
                } else {
                    val left = answerDeadline - t
                    if (left <= 0) {
                        if (!cur.busy) {
                            timeout()
                            break
                        }
                    } else if (cur.preview || cur.remainingMs != left) {
                        _ui.value = cur.copy(preview = false, remainingMs = left)
                    }
                }
                delay(50)
            }
        }
    }

    private fun timeout() {
        ticker?.cancel()
        ticker = null
        val cur = _ui.value
        val prompt = cur.currentPrompt ?: return
        val result = RoundResult(
            promptId = prompt.id,
            promptText = prompt.text,
            rawAnswer = null,
            answer = null,
            displayAnswer = null,
            tier = null,
            score = 0,
            quip = "Out of time.",
            receipt = null
        )
        _ui.value = cur.copy(
            phase = DivePhase.FEEDBACK,
            lastResult = result,
            results = cur.results + result,
            preview = false,
            remainingMs = 0,
            busy = false,
            correction = null,
            rejection = null
        )
    }

    fun updateAnswer(text: String) {
        val cur = _ui.value
        if (cur.phase != DivePhase.ANSWERING || cur.busy) return
        _ui.value = cur.copy(answerText = text, rejection = null, correction = null)
    }

    fun submit() {
        val cur = _ui.value
        if (cur.phase != DivePhase.ANSWERING || cur.preview || cur.busy) return
        val game = cur.game ?: return
        val prompt = cur.currentPrompt ?: return
        val answer = cur.answerText.trim()
        if (answer.isEmpty()) return
        _ui.value = cur.copy(busy = true, rejection = null, correction = null)
        viewModelScope.launch {
            val outcome = submitAnswer(game, prompt.id, answer, prefs.playerId, runId, prefs)
            val now = _ui.value
            if (now.phase != DivePhase.ANSWERING || now.currentPrompt?.id != prompt.id) return@launch
            when {
                outcome.accepted -> {
                    ticker?.cancel()
                    ticker = null
                    val result = RoundResult(
                        promptId = prompt.id,
                        promptText = prompt.text,
                        rawAnswer = answer,
                        answer = outcome.answer,
                        displayAnswer = outcome.displayAnswer,
                        tier = outcome.tier,
                        score = outcome.score,
                        quip = outcome.quip,
                        receipt = outcome.receipt
                    )
                    _ui.value = now.copy(
                        phase = DivePhase.FEEDBACK,
                        busy = false,
                        correction = null,
                        rejection = null,
                        lastResult = result,
                        results = now.results + result,
                        remainingMs = 0,
                        preview = false
                    )
                }
                outcome.correction != null -> {
                    _ui.value = now.copy(
                        busy = false,
                        correction = outcome.correction,
                        answerText = outcome.correction,
                        rejection = null
                    )
                }
                outcome.blocked -> {
                    _ui.value = now.copy(
                        busy = false,
                        rejection = outcome.rejectionReason ?: "Krillion blocked this request. Wait a moment and try again."
                    )
                }
                else -> {
                    val msg = when {
                        outcome.rejectionReason != null -> outcome.rejectionReason
                        outcome.checkSpelling -> "Check your spelling."
                        else -> "no echo. try again"
                    }
                    _ui.value = now.copy(busy = false, rejection = msg)
                }
            }
        }
    }

    fun next() {
        val cur = _ui.value
        if (cur.phase != DivePhase.FEEDBACK) return
        val game = cur.game ?: return
        if (cur.roundIndex + 1 < game.prompts.size) {
            _ui.value = cur.copy(
                roundIndex = cur.roundIndex + 1,
                answerText = "",
                correction = null,
                rejection = null,
                lastResult = null
            )
            startRound()
        } else {
            finish()
        }
    }

    private fun finish() {
        val cur = _ui.value
        val game = cur.game ?: return
        if (completing) return
        completing = true
        ticker?.cancel()
        ticker = null
        _ui.value = cur.copy(phase = DivePhase.COMPLETING, busy = true, lastResult = null)
        viewModelScope.launch {
            val results = _ui.value.results
            val score = results.sumOf { it.score }
            val outcome = completeDive(game, results, score, runId, prefs)
            val saved = if (game.isArchive) {
                val best = maxOf(score, prefs.archiveScore(game.game) ?: 0)
                prefs.saveArchiveScore(game.game, best)
                best
            } else {
                val best = maxOf(score, prefs.dailyScore(game.date) ?: 0)
                prefs.saveDailyScore(game.date, best)
                best
            }
            completing = false
            _ui.value = _ui.value.copy(phase = DivePhase.DONE, busy = false, complete = outcome, savedScore = saved)
        }
    }

    // ---------------------------------------------------------------- account

    fun onAuthJson(json: String) {
        val o = runCatching { JSONObject(json) }.getOrNull()
        if (o == null || !o.optBoolean("ok", false)) {
            val msg = o?.optString("error")?.ifEmpty { null }
                ?: "Sign-in did not finish. Try again."
            _session.value = _session.value.copy(loginStatus = msg)
            return
        }
        val refresh = o.optString("refreshToken")
        if (refresh.isEmpty()) {
            _session.value = _session.value.copy(loginStatus = "Google did not return a session. Try again.")
            return
        }
        val account = Account(
            uid = o.optString("uid"),
            email = o.optString("email"),
            name = o.optString("name"),
            photo = o.optString("photo")
        )
        prefs.saveSession(account, refresh, o.optString("idToken").ifEmpty { null })
        _session.value = SessionUi(
            account = account,
            signedIn = true,
            hasUnlock = prefs.unlockToken != null,
            loginStatus = "Signed in."
        )
        viewModelScope.launch {
            val id = refreshIdToken(prefs, force = true)
            if (id == null) {
                prefs.clearSession()
                _session.value = SessionUi(
                    hasUnlock = prefs.unlockToken != null,
                    loginStatus = "Session could not be refreshed. Sign in again."
                )
                return@launch
            }
            val msg = restorePurchases(prefs)
            _session.value = _session.value.copy(
                account = prefs.account,
                signedIn = true,
                hasUnlock = prefs.unlockToken != null,
                restoreMessage = msg,
                loginStatus = "Signed in."
            )
        }
    }

    fun clearLoginStatus() {
        _session.value = _session.value.copy(loginStatus = "")
    }

    fun signOut() {
        prefs.clearSession()
        _session.value = SessionUi(
            hasUnlock = prefs.unlockToken != null,
            loginStatus = "Signed out."
        )
    }

    fun restore() {
        if (prefs.refreshToken == null) {
            _session.value = _session.value.copy(restoreMessage = "Sign in first.")
            return
        }
        _session.value = _session.value.copy(busy = true)
        viewModelScope.launch {
            val msg = restorePurchases(prefs)
            _session.value = _session.value.copy(
                busy = false,
                hasUnlock = prefs.unlockToken != null,
                restoreMessage = msg
            )
        }
    }
}
