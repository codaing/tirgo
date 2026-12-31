package app.tirgo.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgo.R
import app.tirgo.engine.Lang
import app.tirgo.engine.Pair
import app.tirgo.engine.Phase
import app.tirgo.engine.UiState
import app.tirgo.update.UpdateState

class Actions(val download: () -> Unit, val allowMic: () -> Unit, val listen: (Boolean) -> Unit, val press: () -> Unit, val release: () -> Unit,
    val setPair: (Pair) -> Unit, val goBack: () -> Unit, val setVoice: (String) -> Unit, val setLiveHear: (Boolean) -> Unit, val setLiveTalk: (Boolean) -> Unit, val downloadMb: (Lang) -> Int,
    val setAppLanguage: (String) -> Unit, val setUpdates: (Boolean) -> Unit, val update: () -> Unit, val openProject: () -> Unit, val openCredits: () -> Unit, val setQuality: (Boolean) -> Unit = {})

@Composable internal fun name(l: Lang) = l.name(LocalConfiguration.current.locales[0])

internal fun android.content.Context.languageName(l: Lang) = l.name(resources.configuration.locales[0])

private enum class Stage { Hello, Updates, Models, Downloading, Failed, Mic, Talk }

@Composable fun TirgoScreen(s: UiState, u: UpdateState, micDenied: Boolean, act: Actions) {
    val p = LocalPalette.current
    var sheet by rememberSaveable { mutableStateOf(false) }
    val stage = when {
        s.phase == Phase.Welcome -> Stage.Hello
        u.on == null -> Stage.Updates // also once for those who had the app before it could update itself
        s.phase == Phase.NeedsModels -> Stage.Models
        s.phase == Phase.Downloading -> Stage.Downloading
        s.phase == Phase.Failed -> Stage.Failed
        micDenied -> Stage.Mic
        else -> Stage.Talk // also while loading: it takes a moment, and the orb is already alive
    }
    Crossfade(stage, Modifier.fillMaxSize().background(p.ground).safeDrawingPadding(), tween(400), label = "stage") {
        when (it) {
            Stage.Hello -> Onboarding(act)
            Stage.Updates -> Welcome(stringResource(R.string.updates_title), stringResource(if (u.allowed) R.string.updates_body_allowed else R.string.updates_body),
                stringResource(R.string.updates_action), { act.setUpdates(true) }, second = stringResource(R.string.not_now), onSecond = { act.setUpdates(false) })
            Stage.Talk -> Talk(s, u, act) { sheet = true }
            Stage.Models -> Welcome(stringResource(R.string.models_title, name(s.pair.mine), name(s.pair.theirs)),
                when {
                    s.spaceMb > 0 -> stringResource(R.string.no_space, s.spaceMb)
                    s.error != null -> stringResource(R.string.download_failed)
                    else -> stringResource(R.string.models_body, s.downloadMb)
                },
                stringResource(if (s.error == null) R.string.download else R.string.resume_download), act.download,
                second = stringResource(if (s.canGoBack) R.string.go_back else R.string.change_languages), onSecond = { if (s.canGoBack) act.goBack() else sheet = true })
            Stage.Downloading -> Welcome("${(s.progress * 100).toInt()}%", stringResource(R.string.downloading_body), progress = s.progress)
            Stage.Mic -> Welcome(stringResource(R.string.mic_title), stringResource(R.string.mic_body), stringResource(R.string.mic_action), act.allowMic)
            Stage.Failed -> Welcome(stringResource(R.string.failed_title), stringResource(R.string.failed_body), mood = Mood.Still)
        }
    }
    if (sheet) SettingsSheet(s, u, act) { sheet = false }
}

/** Everything before the first conversation: one orb, one sentence, one action. */
@Composable internal fun Welcome(title: String, body: String, action: String? = null, onAction: () -> Unit = {}, progress: Float? = null, mood: Mood = Mood.Other,
    second: String? = null, onSecond: () -> Unit = {}) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp).padding(bottom = 28.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            Orb(mood, .12f, mood != Mood.Still, Modifier.size(260.dp))
            if (progress != null) {
                val at by animateFloatAsState(progress, tween(400), label = "progress")
                Canvas(Modifier.size(228.dp)) {
                    val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(p.line, 0f, 360f, false, style = stroke)
                    drawArc(p.ink, -90f, 360f * at, false, style = stroke)
                }
            }
        }
        Text(title, Modifier.fillMaxWidth(), fontSize = 32.sp, lineHeight = 39.sp, fontWeight = FontWeight.SemiBold, style = LocalTextStyle.current.copy(textDirection = TextDirection.ContentOrRtl.takeIf { LocalLayoutDirection.current == LayoutDirection.Rtl } ?: TextDirection.Content))
        Text(body, Modifier.widthIn(max = 420.dp).padding(top = 14.dp), fontSize = 17.sp, lineHeight = 26.sp, color = p.soft)
        if (action != null) Box(
            Modifier.padding(top = 32.dp).fillMaxWidth().clip(CircleShape).background(p.ink).clickable(role = Role.Button, onClick = onAction).heightIn(min = 56.dp),
            Alignment.Center,
        ) { Text(action, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = p.ground) }
        else Spacer(Modifier.height(88.dp))
        if (second != null) Box(Modifier.padding(top = 4.dp).fillMaxWidth().clip(CircleShape).clickable(role = Role.Button, onClick = onSecond).heightIn(min = 48.dp), Alignment.Center) {
            Text(second, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = p.soft)
        }
    }
}
