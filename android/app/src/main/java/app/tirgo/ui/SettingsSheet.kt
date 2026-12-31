package app.tirgo.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgo.BuildConfig
import app.tirgo.R
import app.tirgo.engine.Pair
import app.tirgo.engine.UiState
import app.tirgo.update.Step
import app.tirgo.update.UpdateState

/** Everything that can be changed, in one sheet. New languages apply when it closes. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable internal fun SettingsSheet(s: UiState, u: UpdateState, act: Actions, close: () -> Unit) {
    val p = LocalPalette.current
    var confirmForce by rememberSaveable { mutableStateOf(false) }
    var mine by rememberSaveable { mutableStateOf(s.pair.mine) }
    var theirs by rememberSaveable { mutableStateOf(s.pair.theirs) }
    val done = { close(); act.setPair(Pair(mine, theirs)) }

    @Composable fun <T> Choice(title: String, options: List<T>, chosen: T, label: @Composable (T) -> String, pick: (T) -> Unit) {
        Text(title, Modifier.padding(top = 26.dp, bottom = 12.dp).semantics { heading() }, fontSize = 15.sp, color = p.soft)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (o in options) {
                val on = o == chosen
                val back by animateColorAsState(if (on) p.ink else p.ground, tween(180), label = "back")
                Row(Modifier.clip(CircleShape).background(back).border(1.dp, if (on) p.ink else p.line, CircleShape)
                    .selectable(on, role = Role.RadioButton) { pick(o) }.heightIn(min = 48.dp).padding(horizontal = 18.dp),
                    Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                    Text(label(o), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = if (on) p.ground else p.ink)
                }
            }
        }
    }

    ModalBottomSheet(done, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.ground, contentColor = p.ink,
        scrimColor = Color.Black.copy(alpha = .5f), dragHandle = { Box(Modifier.padding(top = 12.dp).size(36.dp, 4.dp).background(p.line, CircleShape)) }) {
    if (confirmForce) AlertDialog(
        onDismissRequest = { confirmForce = false },
        title = { Text(stringResource(R.string.quality_force)) },
        text = { Text(stringResource(R.string.quality_force_warning)) },
        confirmButton = { TextButton(onClick = { confirmForce = false; close(); act.setQuality("force") }) { Text(stringResource(R.string.quality_force)) } },
        dismissButton = { TextButton(onClick = { confirmForce = false }) { Text(stringResource(android.R.string.cancel)) } }
    )
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp).padding(bottom = 20.dp)) {
            // choosing the other side's language swaps the two
            LanguageField(stringResource(R.string.my_language), mine, act.downloadMb) { if (it == theirs) theirs = mine; mine = it }
            LanguageField(stringResource(R.string.their_language), theirs, act.downloadMb) { if (it == mine) mine = theirs; theirs = it }
            if (setOf(s.pair.mine.code, s.pair.theirs.code) == setOf("en", "zh") && mine == s.pair.mine && theirs == s.pair.theirs) {
                Choice(stringResource(R.string.translation_quality), listOf("fast", "auto", "force"), s.qualityMode, { stringResource(when (it) { "force" -> R.string.quality_force; "auto" -> R.string.quality_auto; else -> R.string.quality_fast }) }) {
                    if (it != s.qualityMode || (it == "force" && !s.quality)) { if (it == "force") confirmForce = true else { close(); act.setQuality(it) } }
                }
                Text(stringResource(if (s.chineseVoice) R.string.chinese_voice_ready else R.string.chinese_voice_missing), Modifier.padding(top = 10.dp), fontSize = 14.sp, lineHeight = 20.sp, color = p.soft)
                Text(stringResource(R.string.quality_ram, s.ramGiB, s.availableGiB, stringResource(if (s.quality) R.string.quality_high else R.string.quality_fast)), Modifier.padding(top = 10.dp), fontSize = 14.sp, lineHeight = 20.sp, color = p.soft)
                if (s.qualityFallback) Text(stringResource(R.string.quality_fallback), Modifier.padding(top = 10.dp), fontSize = 14.sp, color = p.soft)
                Text(stringResource(if (s.qualityError) R.string.quality_error else R.string.quality_note), Modifier.padding(top = 10.dp), fontSize = 14.sp, lineHeight = 20.sp, color = p.soft)
            }
            Choice(stringResource(R.string.live_hear), listOf(true, false), s.liveHear, { stringResource(if (it) R.string.live_on else R.string.live_hear_off) }) { act.setLiveHear(it) }
            if (s.liveHear) Text(stringResource(R.string.live_hear_note), Modifier.padding(top = 10.dp), fontSize = 14.sp, lineHeight = 20.sp, color = p.soft)
            Choice(stringResource(R.string.live_talk), listOf(true, false), s.liveTalk, { stringResource(if (it) R.string.live_on else R.string.live_talk_off) }) { act.setLiveTalk(it) }
            Choice(stringResource(R.string.voice), listOf("noa", "adam"), s.voice, { stringResource(if (it == "noa") R.string.voice_noa else R.string.voice_adam) }) { act.setVoice(it) }
            val ui = if (LocalLayoutDirection.current == LayoutDirection.Rtl) "he" else "en"
            Choice(stringResource(R.string.app_language), listOf("he", "en"), ui, { if (it == "he") "עברית" else "English" }) { if (it != ui) act.setAppLanguage(it) }
            Choice(stringResource(R.string.updates), listOf(true, false), u.on == true && u.allowed, { stringResource(if (it) R.string.updates_on else R.string.updates_off) }) { act.setUpdates(it) }
            val news = u.on == true && u.step != Step.Current
            Row(Modifier.padding(top = 4.dp).clip(CircleShape).clickable(news && u.step != Step.Downloading, role = Role.Button) { act.update() }.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(when {
                    !news -> stringResource(R.string.version, BuildConfig.VERSION_NAME)
                    u.step == Step.Downloading -> stringResource(R.string.update_downloading, u.version, (u.progress * 100).toInt())
                    u.step == Step.Installing -> stringResource(R.string.update_installing, u.version)
                    else -> stringResource(R.string.update_tap, u.version)
                }, fontSize = 14.sp, color = if (news) p.ink else p.soft)
            }
            Spacer(Modifier.height(20.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
            for ((label, open) in listOf(R.string.project to act.openProject, R.string.credits to act.openCredits)) {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).heightIn(min = 52.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(stringResource(label), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text(if (ui == "he") "↖" else "↗", fontSize = 18.sp, color = p.soft)
                }
            }
        }
    }
}
