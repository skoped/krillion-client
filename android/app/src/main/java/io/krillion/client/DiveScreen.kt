package io.krillion.client

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

fun openWeb(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun money(value: Int): String = String.format(Locale.US, "%,d", value)

private fun percentText(v: Double): String {
    val p = if (v <= 1.0) v * 100.0 else v
    return String.format(Locale.US, "%.1f", p)
}

@Composable
fun DiveScreen(vm: AppViewModel, onOpenArchive: () -> Unit) {
    val ui by vm.ui.collectAsState()
    val session by vm.session.collectAsState()
    val context = LocalContext.current

    // Pace the sinking: the bubble forms, it pops, then the krill drops to its new depth.
    var visualScore by remember { mutableStateOf(0) }
    var bubbleFill by remember { mutableStateOf(0f) }
    var popScale by remember { mutableStateOf(1f) }
    var burst by remember { mutableStateOf(1f) }
    val wiggle = rememberWiggle()

    LaunchedEffect(ui.game?.game, ui.game?.isArchive) {
        visualScore = 0
        bubbleFill = 0f
        popScale = 1f
        burst = 1f
    }

    LaunchedEffect(ui.totalScore) {
        val target = ui.totalScore
        if (target <= 0) {
            visualScore = 0
            return@LaunchedEffect
        }
        // 1. A liquid bubble wraps the krill.
        bubbleFill = 0f
        popScale = 1f
        animate(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow)
        ) { value, _ -> bubbleFill = value }
        delay(140)
        // 2. The bubble pops.
        animate(
            initialValue = 1f,
            targetValue = 0f,
            animationSpec = tween(200, easing = CubicBezierEasing(0.3f, 0f, 0.7f, 1f))
        ) { value, _ ->
            bubbleFill = value
            popScale = 0.7f + value * 0.75f
        }
        // 3. The krill drops and sinks to the new depth while bubbles rush up.
        visualScore = target
        burst = 0f
        animate(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = tween(1500, easing = LinearEasing)
        ) { value, _ -> burst = value }
        burst = 1f
    }

    val targetFraction = (ui.depth.toFloat() / 10f / Krillion.MAX_SCORE.toFloat()).coerceIn(0f, 1f)
    val depthFraction by animateFloatAsState(
        targetValue = (visualScore.toFloat() / Krillion.MAX_SCORE.toFloat()).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 1500, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
        label = "krillDepth"
    )
    val sinking = abs(depthFraction - targetFraction) > 0.004f

    // Auto-advance after feedback.
    LaunchedEffect(ui.phase, ui.lastResult) {
        if (ui.phase == DivePhase.FEEDBACK) {
            delay(3000)
            vm.next()
        }
    }

    if (ui.phase == DivePhase.DONE) {
        ResultsView(
            ui = ui,
            onOpenArchive = onOpenArchive,
            onPlayToday = { vm.openToday(force = true) },
            onReplayToday = { vm.openToday(force = true, replay = true) }
        )
        return
    }

    Box(Modifier.fillMaxSize()) {
        OceanBackground(
            depthFraction = depthFraction,
            modifier = Modifier.fillMaxSize(),
            burst = burst,
            burstCenter = Offset(0.5f, 0.42f),
            sinking = sinking
        )

        Column(Modifier.fillMaxSize()) {
            DiveHeader(ui = ui, onToday = { vm.openToday() })

            // The play area: krill, bubble and depth marks.
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                val h = maxHeight
                val krillW = 138.dp
                val krillH = 80.dp
                val travel = (h - krillH - 16.dp).coerceAtLeast(0.dp)
                val krillY = travel * depthFraction

                // Depth ruler on the left.
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 2.dp)
                        .height(h - 20.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    listOf("0m", "1,750m", "3,500m", "5,250m").forEach { label ->
                        Text(
                            text = label,
                            color = Color.White.copy(alpha = 0.38f),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Text(
                        text = "7,000m · TRENCH",
                        color = KrillGold.copy(alpha = 0.6f),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                // Bubble + krill.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = krillY)
                        .size(krillW, krillH),
                    contentAlignment = Alignment.Center
                ) {
                    if (bubbleFill > 0.01f) {
                        KrillBubble(
                            modifier = Modifier
                                .size(150.dp)
                                .graphicsLayer {
                                    scaleX = popScale
                                    scaleY = popScale
                                    alpha = bubbleFill.coerceIn(0f, 1f)
                                },
                            fill = bubbleFill
                        )
                    }
                    KrillGlyph(
                        modifier = Modifier.size(krillW, krillH),
                        tiltDeg = if (sinking) -20f else wiggle * 5f,
                        wiggle = wiggle
                    )
                }

                // "Sinking" tag while the krill travels down.
                if (sinking) {
                    Text(
                        text = "sinking…",
                        color = KrillCyan.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = krillY + krillH + 6.dp)
                    )
                }
            }

            BottomCard(ui = ui, session = session, vm = vm, onOpenArchive = onOpenArchive, onOpenUrl = { openWeb(context, it) })
        }
    }
}

@Composable
private fun DiveHeader(ui: DiveUi, onToday: () -> Unit) {
    val game = ui.game
    val title = when {
        game == null && ui.archiveDay != null -> "ARCHIVE #${ui.archiveDay}"
        game?.isArchive == true -> "ARCHIVE #${game.game}"
        else -> "DIVE #${ui.todayDayNumber ?: "…"}"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "KRILLION",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 7.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = title + if (game?.isArchive == true && game.date.isNotEmpty()) " · ${game.date}" else " · THE DAILY DIVE",
                color = Color.White.copy(alpha = 0.62f),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp
            )
            if (ui.game?.isArchive == true) {
                Text(
                    text = "← back to today's dive",
                    color = KrillCyan,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clickable { onToday() }
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "SCORE",
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.sp
            )
            Text(
                text = ui.totalScore.toString(),
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "${money(ui.depth)} m",
                color = KrillCyan,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun BottomCard(
    ui: DiveUi,
    session: SessionUi,
    vm: AppViewModel,
    onOpenArchive: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        tonalElevation = 4.dp,
        shadowElevation = 12.dp
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            when (ui.phase) {
                DivePhase.LOADING -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Descending…", fontFamily = FontFamily.Monospace)
                }

                DivePhase.LOCKED -> LockedCard(session, vm, onOpenUrl, onOpenArchive)

                DivePhase.ERROR -> Column {
                    Text(
                        text = ui.error ?: "Something went wrong.",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = {
                            if (ui.game?.isArchive == true) vm.openArchive(ui.game.game)
                            else if (ui.archiveDay != null) vm.openArchive(ui.archiveDay)
                            else vm.openToday(force = true)
                        }) { Text("Try again") }
                        OutlinedButton(onClick = { vm.openToday(force = true) }) { Text("Today's dive") }
                    }
                }

                DivePhase.ANSWERING -> AnsweringCard(ui, vm)

                DivePhase.FEEDBACK -> FeedbackCard(ui, onTap = { vm.next() })

                DivePhase.COMPLETING -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Tallying your dive…", fontFamily = FontFamily.Monospace)
                }

                DivePhase.DONE -> Unit
            }
        }
    }
}

@Composable
private fun LockedCard(session: SessionUi, vm: AppViewModel, onOpenUrl: (String) -> Unit, onOpenArchive: () -> Unit) {
    Column {
        Text(
            text = "This day is locked",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Krillion keeps earlier dives behind its one-time $5 “Unlock Unlimited” on the website. " +
                "Unlock there (or restore it with the Google account that owns it) and every earlier dive plays here.",
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
            fontSize = 14.sp
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { onOpenUrl("https://krillion.io/unlimited/classic") }) {
                Text("Open krillion.io to unlock")
            }
            if (session.signedIn && !session.hasUnlock) {
                OutlinedButton(onClick = { vm.restore() }, enabled = !session.busy) {
                    Text("Restore purchase")
                }
            }
        }
        if (!session.signedIn) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Already unlocked with Google? Sign in from Settings to restore it on this device.",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                fontSize = 12.sp
            )
        }
        session.restoreMessage?.let { msg ->
            Spacer(Modifier.height(8.dp))
            Text(text = msg, color = KrillCyan, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Want to browse other days? Open the Archive tab.",
            color = KrillCyan,
            fontSize = 13.sp,
            modifier = Modifier.clickable { onOpenArchive() }
        )
    }
}

@Composable
private fun AnsweringCard(ui: DiveUi, vm: AppViewModel) {
    val prompt = ui.currentPrompt ?: return
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val promptId = prompt.id

    LaunchedEffect(promptId, ui.preview) {
        if (!ui.preview) {
            runCatching { focus.requestFocus() }
        }
    }

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "ROUND ${ui.roundIndex + 1} / ${Krillion.ROUNDS}",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.5.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (ui.preview) "get ready…" else String.format(Locale.US, "%.1fs", ui.remainingMs / 1000f),
                color = if (!ui.preview && ui.remainingMs < 6000) MaterialTheme.colorScheme.error else KrillCyan,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { if (ui.preview) 1f else (ui.remainingMs / Krillion.ANSWER_MS.toFloat()).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
            color = if (ui.preview) KrillCyan.copy(alpha = 0.5f) else KrillCyan,
            trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = prompt.text,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 27.sp
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = ui.answerText,
            onValueChange = { vm.updateAnswer(it) },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus),
            enabled = !ui.preview && !ui.busy,
            singleLine = true,
            placeholder = { Text(if (ui.preview) "Get ready…" else "type your answer…") },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = {
                vm.submit()
                focusManager.clearFocus()
            }),
            trailingIcon = {
                if (ui.busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        text = "DIVE",
                        color = KrillCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .clickable(enabled = !ui.preview) {
                                vm.submit()
                                focusManager.clearFocus()
                            }
                    )
                }
            }
        )
        ui.correction?.let { c ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Did you mean “$c”? It's filled in — tap DIVE to send it.",
                color = KrillCyan,
                fontSize = 13.sp
            )
        }
        ui.rejection?.let { r ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = r,
                color = MaterialTheme.colorScheme.error,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "rarer answers sink deeper · every point is 10 m down",
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun FeedbackCard(ui: DiveUi, onTap: () -> Unit) {
    val result = ui.lastResult ?: return
    val tier = tierFor(result.tier)
    val accent = if (tier != null) Color(tier.color) else Color(0xFF8FA3C4)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onTap() }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "ROUND ${ui.roundIndex + 1} / ${Krillion.ROUNDS}",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.5.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (tier != null) "+${result.score} · ${money(result.score * 10)} m deeper" else "no echo",
                color = if (tier != null) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (tier != null) {
                Text(text = tier.emoji, fontSize = 30.sp)
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = tier?.name ?: "Missed",
                    color = accent,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                val shown = result.displayAnswer ?: result.answer
                if (shown != null) {
                    Text(
                        text = shown,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Text(
                text = if (tier != null) "+${result.score}" else "0",
                color = accent,
                fontSize = 32.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = result.promptText,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
            fontSize = 13.sp
        )
        result.quip?.let { q ->
            Spacer(Modifier.height(4.dp))
            Text(
                text = q,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                fontSize = 14.sp
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "tap to continue →",
            color = KrillCyan,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun ResultsView(
    ui: DiveUi,
    onOpenArchive: () -> Unit,
    onPlayToday: () -> Unit,
    onReplayToday: () -> Unit
) {
    val game = ui.game
    val isArchive = game?.isArchive == true
    val score = if (ui.complete != null) ui.totalScore else (ui.savedScore ?: ui.totalScore)
    val depth = score * Krillion.METRES_PER_POINT
    val band = bandFor(score)
    val bandTier = tierFor(band.tier)
    val complete = ui.complete
    val fraction = (score.toFloat() / Krillion.MAX_SCORE.toFloat()).coerceIn(0f, 1f)

    Box(Modifier.fillMaxSize()) {
        OceanBackground(depthFraction = fraction, modifier = Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 18.dp)
        ) {
            Text(
                text = if (isArchive) "ARCHIVE #${game?.game} COMPLETE" else "DIVE #${game?.game ?: ui.todayDayNumber} COMPLETE",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.sp
            )
            Spacer(Modifier.height(10.dp))

            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    KrillMark(Modifier.size(92.dp))
                    Spacer(Modifier.height(8.dp))
                    if (ui.complete == null && ui.savedScore != null) {
                        Text(
                            text = "You already finished today's dive",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "One dive per day. A new dive surfaces at the next reset.",
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    Text(
                        text = score.toString(),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 56.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "${money(depth)} m deep",
                        color = KrillCyan,
                        fontSize = 16.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = band.verdict,
                        color = Color(bandTier?.color ?: 0xFF8FA3C4),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    complete?.betterThan?.let { bt ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "better than ${percentText(bt)}% of " + if (isArchive) "day #${game?.game}'s original players" else "today's players",
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (complete != null && complete.dist.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "score spread",
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.5.sp,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        val dist = complete.dist
                        Canvas(
                            Modifier
                                .fillMaxWidth()
                                .height(70.dp)
                        ) {
                            val maxV = (dist.maxOrNull() ?: 1).coerceAtLeast(1)
                            val bw = size.width / dist.size
                            val me = (score * dist.size / (Krillion.MAX_SCORE + 1)).coerceIn(0, dist.size - 1)
                            dist.forEachIndexed { i, v ->
                                val bh = (v.toFloat() / maxV) * (size.height - 4f)
                                drawRoundRect(
                                    color = if (i == me) KrillGold else KrillCyan.copy(alpha = 0.55f),
                                    topLeft = Offset(i * bw + 1.5f, size.height - bh),
                                    size = Size(bw - 3f, bh),
                                    cornerRadius = CornerRadius(2.5f, 2.5f)
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("0", color = Color.White.copy(alpha = 0.45f), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            Text("350", color = Color.White.copy(alpha = 0.45f), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            Text("700", color = Color.White.copy(alpha = 0.45f), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }

            if (ui.results.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp)) {
                        ui.results.forEachIndexed { index, r ->
                            val tier = tierFor(r.tier)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 7.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    color = Color.White.copy(alpha = 0.4f),
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.width(18.dp)
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = r.promptText,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                        fontSize = 12.sp
                                    )
                                    Text(
                                        text = r.displayAnswer ?: r.answer ?: "—",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = tier?.name ?: "miss",
                                        color = if (tier != null) Color(tier.color) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "+${r.score}",
                                        color = if (tier != null) Color(tier.color) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                        fontSize = 14.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                if (isArchive) {
                    Button(onClick = onOpenArchive, modifier = Modifier.weight(1f)) { Text("More archive days") }
                    OutlinedButton(onClick = onPlayToday, modifier = Modifier.weight(1f)) { Text("Today's dive") }
                } else {
                    if (ui.complete == null && ui.savedScore != null) {
                        OutlinedButton(onClick = onReplayToday, modifier = Modifier.weight(1f)) { Text("Practice again") }
                    }
                    Button(onClick = onOpenArchive, modifier = Modifier.weight(1f)) { Text("Browse the archive") }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Unofficial fan client · answers and scores come from krillion.io",
                color = Color.White.copy(alpha = 0.4f),
                fontSize = 11.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}
