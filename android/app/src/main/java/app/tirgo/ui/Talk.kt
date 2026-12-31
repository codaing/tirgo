package app.tirgo.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgo.R
import app.tirgo.engine.Line
import app.tirgo.engine.Phase
import app.tirgo.engine.UiState
import app.tirgo.update.Step
import app.tirgo.update.UpdateState

@Composable internal fun Talk(s: UiState, u: UpdateState, act: Actions, openSettings: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 28.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${name(s.pair.theirs)} ⇄ ${name(s.pair.mine)}", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Crossfade(s.headphones, label = "route") { Text(stringResource(if (it) R.string.headphones else R.string.speaker), fontSize = 15.sp, color = p.soft) }
            val label = stringResource(R.string.settings)
            Canvas(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = openSettings).semantics { contentDescription = label }) {
                for (y in -1..1) drawCircle(p.ink, 1.9.dp.toPx(), center.copy(y = center.y + y * 6.dp.toPx()))
            }
        }
        AnimatedVisibility(u.on == true && (u.step == Step.Ready || u.step == Step.Installing) && !s.talking) {
            Row(Modifier.padding(horizontal = 28.dp).fillMaxWidth().clip(CircleShape).background(p.line).clickable(u.step == Step.Ready, role = Role.Button, onClick = act.update)
                .heightIn(min = 48.dp).padding(horizontal = 20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(stringResource(if (u.step == Step.Ready) R.string.update_ready else R.string.update_installing, u.version), fontSize = 15.sp)
                if (u.step == Step.Ready) Text(stringResource(R.string.update_now), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        val paused = s.phase == Phase.Ready && !s.listening && !s.talking
        AnimatedContent(s.lines.isEmpty(), Modifier.weight(1f).fillMaxWidth(), { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, label = "transcript") { empty ->
            if (empty) Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), Arrangement.Center) {
                Text(if (paused) stringResource(R.string.paused_title) else stringResource(R.string.empty_title, name(s.pair.theirs), name(s.pair.mine)), Modifier.fillMaxWidth(), fontSize = 32.sp, lineHeight = 39.sp, fontWeight = FontWeight.SemiBold)
                Text(if (paused) stringResource(R.string.paused_body) else stringResource(if (s.pair.theirs.voice != null || (s.pair.theirs.code == "zh" && s.chineseVoice)) R.string.empty_body else R.string.empty_body_text, name(s.pair.mine)), Modifier.widthIn(max = 420.dp).padding(top = 14.dp), fontSize = 17.sp, lineHeight = 26.sp, color = p.soft)
            } else Transcript(s.lines)
        }
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TalkOrb(s, act)
            val status = when { s.talking -> stringResource(if (s.pair.theirs.voice == null && !(s.pair.theirs.code == "zh" && s.chineseVoice)) R.string.release_text else if (s.liveTalk && !s.quality && s.pair.theirs.code != "zh") R.string.release_live else R.string.release, name(s.pair.mine)); s.speaking -> stringResource(R.string.playing); else -> stringResource(R.string.hold) }
            AnimatedContent(status, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "status") {
                Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(14.dp))
            ListenSwitch(s.listening || s.phase == Phase.Loading, act.listen)
        }
    }
}

@Composable private fun ListenSwitch(on: Boolean, listen: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val back by animateColorAsState(if (on) p.ground else p.ink, label = "back")
    val front by animateColorAsState(if (on) p.soft else p.ground, label = "front")
    val edge by animateColorAsState(if (on) p.line else p.ink, label = "edge")
    Row(Modifier.clip(CircleShape).background(back).border(1.dp, edge, CircleShape).clickable(role = Role.Button) { listen(!on) }
        .heightIn(min = 48.dp).padding(horizontal = 22.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Canvas(Modifier.size(12.dp)) {
            if (on) for (x in listOf(.25f, .75f)) drawLine(front, center.copy(x = size.width * x, y = size.height * .1f), center.copy(x = size.width * x, y = size.height * .9f), 2.5.dp.toPx(), StrokeCap.Round)
            else drawCircle(front, size.minDimension * .36f)
        }
        Text(stringResource(if (on) R.string.pause else R.string.resume), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = front)
    }
}

@Composable private fun Transcript(lines: List<Line>) {
    val list = rememberLazyListState()
    LaunchedEffect(lines.last().id) { if (list.firstVisibleItemIndex <= 1) list.animateScrollToItem(0) }
    LazyColumn(
        // older sentences dissolve under the title
        Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(0f to Color.Transparent, .22f to Color.Black), blendMode = BlendMode.DstIn)
        },
        list, contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 96.dp, bottom = 20.dp), reverseLayout = true,
        verticalArrangement = Arrangement.spacedBy(30.dp, Alignment.Bottom),
    ) { itemsIndexed(lines.asReversed(), key = { _, l -> l.id }) { i, l -> Sentence(l, i == 0, Modifier.animateItem()) } }
}

/** The translation is what matters. The original sits under it, in the warm color when the user said it. */
@Composable private fun Sentence(l: Line, newest: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val ink by animateColorAsState(if (newest) p.ink else p.soft, tween(500), label = "ink")
    Column(modifier.fillMaxWidth()) {
        if (l.target.isNotEmpty()) Words(l.target, ink, animate = newest)
        Text(l.source, Modifier.fillMaxWidth().padding(top = 6.dp), fontSize = 15.sp, lineHeight = 22.sp, color = if (l.mine) p.me else p.soft, textAlign = TextAlign.Start)
    }
}

/** Words fade in one after another as they are translated. */
@Composable private fun Words(text: String, ink: Color, animate: Boolean) {
    val words = remember(text) { text.split(' ') }
    val born = remember { mutableStateListOf<Long>() }
    var now by remember { mutableLongStateOf(0L) }
    if (animate) LaunchedEffect(words.size) {
        while (born.size > words.size) born.removeAt(born.lastIndex)
        val start = withFrameNanos { it }
        val first = born.size
        while (born.size < words.size) born += start + (born.size - first) * 45_000_000L
        do { withFrameNanos { now = it } } while (now < (born.lastOrNull() ?: 0L) + 350_000_000L)
    }
    Text(buildAnnotatedString {
        words.forEachIndexed { i, w ->
            val seen = if (!animate) 1f else born.getOrNull(i)?.let { ((now - it) / 3.5e8f).coerceIn(0f, 1f) } ?: 0f
            withStyle(SpanStyle(color = ink.copy(alpha = ink.alpha * seen))) { append(w); if (i < words.lastIndex) append(' ') }
        }
    }, Modifier.fillMaxWidth(), fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Start)
}

/** Hold to talk. The orb is the button, the level meter and the status at once. */
@Composable private fun TalkOrb(s: UiState, act: Actions) {
    val haptic = LocalHapticFeedback.current
    val actions by rememberUpdatedState(act)
    val talking by rememberUpdatedState(s.talking)
    val size by animateFloatAsState(if (s.talking) 1.12f else 1f, spring(dampingRatio = .55f, stiffness = 260f), label = "size")
    val glyph by animateFloatAsState(if (s.talking) 0f else 1f, tween(180), label = "glyph")
    val label = stringResource(R.string.hold)
    val awake = s.phase == Phase.Loading || s.listening || s.talking || s.speaking
    val mood = when { s.talking || (s.speaking && s.lines.lastOrNull { it.done }?.mine == true) -> Mood.Me; awake -> Mood.Other; else -> Mood.Still }
    Box(
        Modifier.size(190.dp).clip(CircleShape).semantics {
            role = Role.Button
            contentDescription = label
            onClick { if (talking) actions.release() else actions.press(); true } // screen readers: tap to start, tap to finish
        }.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown().consume()
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                actions.press()
                try { do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed }) }
                finally { actions.release(); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            }
        },
        Alignment.Center,
    ) {
        Orb(mood, if (s.speaking) .35f else if (awake) s.level else 0f, awake, Modifier.fillMaxSize().scale(size))
        Canvas(Modifier.size(26.dp).graphicsLayer { alpha = glyph }) { // a microphone
            val w = 2.dp.toPx(); val u = this.size.width / 24f
            drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(8.5f * u, 2f * u), androidx.compose.ui.geometry.Size(7f * u, 12f * u), androidx.compose.ui.geometry.CornerRadius(3.5f * u))
            drawArc(Color.White, 0f, 180f, false, androidx.compose.ui.geometry.Offset(5f * u, 4f * u), androidx.compose.ui.geometry.Size(14f * u, 14f * u), style = Stroke(w, cap = StrokeCap.Round))
            drawLine(Color.White, androidx.compose.ui.geometry.Offset(12f * u, 18f * u), androidx.compose.ui.geometry.Offset(12f * u, 21.5f * u), w, StrokeCap.Round)
        }
    }
}
