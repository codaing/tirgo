package app.tirgo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgo.R
import app.tirgo.engine.Lang
import app.tirgo.engine.Pair

/** The first launch: what it does, then one question per screen. An answer moves on. */
@Composable internal fun Onboarding(act: Actions) {
    val p = LocalPalette.current
    var step by rememberSaveable { mutableStateOf(0) }
    var mine by rememberSaveable { mutableStateOf(Lang.Hebrew) }
    BackHandler(step > 0) { step-- }
    AnimatedContent(step, transitionSpec = { fadeIn(tween(350, 100)) togetherWith fadeOut(tween(150)) }, label = "step") { at ->
        if (at == 0) Box(Modifier.fillMaxSize()) {
            val other = if (LocalLayoutDirection.current == LayoutDirection.Rtl) "en" else "he"
            Welcome(stringResource(R.string.hello_title), stringResource(R.string.hello_body), stringResource(R.string.hello_action), { step = 1 })
            Box(Modifier.align(Alignment.TopEnd).padding(end = 12.dp).clip(CircleShape).clickable(role = Role.Button) { act.setAppLanguage(other) }
                .heightIn(min = 48.dp).padding(horizontal = 16.dp), Alignment.Center) {
                Text(if (other == "en") "English" else "עברית", fontSize = 15.sp, color = p.soft)
            }
        } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp).padding(top = 72.dp, bottom = 28.dp)) {
            Text(stringResource(if (at == 1) R.string.ask_mine else R.string.ask_theirs), Modifier.fillMaxWidth(), fontSize = 32.sp, lineHeight = 39.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(28.dp))
            for (l in Lang.entries) if (at == 1 || l != mine) {
                Box(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                    if (at == 1) { mine = l; step = 2 } else act.setPair(Pair(mine, l))
                }.heightIn(min = 68.dp), Alignment.CenterStart) { Text(name(l), fontSize = 22.sp, fontWeight = FontWeight.Medium) }
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
            }
        }
    }
}
