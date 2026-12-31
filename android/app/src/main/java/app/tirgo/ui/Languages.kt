package app.tirgo.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgo.R
import app.tirgo.engine.Lang
import app.tirgo.engine.Voice
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.delay

/** Languages without a flag of their own are known by a letter of their script. */
private val letters = mapOf("as" to "ৰ", "gu" to "ગ", "or" to "ଓ", "ta" to "த", "te" to "తె", "kn" to "ಕ", "ml" to "മ", "mr" to "म", "pa" to "ਪ")

@Composable private fun Flag(l: Lang, size: Dp = 28.dp) {
    val p = LocalPalette.current
    val letter = letters[l.code]
    if (letter != null) Box(Modifier.size(size).background(p.line, CircleShape), Alignment.Center) { Text(letter, fontSize = 15.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, color = p.ink) }
    else {
        val assets = LocalContext.current.assets
        val flag = remember(l) { assets.open("flags/${l.code}.webp").use(BitmapFactory::decodeStream).asImageBitmap() }
        Image(flag, null, Modifier.size(size).clip(CircleShape).border(1.dp, p.ink.copy(alpha = .08f), CircleShape))
    }
}

/** Shows the chosen language. Tapped, it becomes a search box over the list of all of them. */
@Composable internal fun LanguageField(title: String, chosen: Lang, downloadMb: (Lang) -> Int, pick: (Lang) -> Unit) {
    val p = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val view = remember { BringIntoViewRequester() }
    val focus = LocalFocusManager.current
    fun close() { open = false; query = ""; focus.clearFocus() }
    Column(Modifier.bringIntoViewRequester(view)) {
        Text(title, Modifier.padding(top = 26.dp, bottom = 12.dp).semantics { heading() }, fontSize = 15.sp, color = p.soft)
        SearchBox(query, { query = it }, name(chosen), if (open) null else chosen, label = title, toggle = { if (open) close() else open = true })
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            // the end of the list must not start dragging the sheet
            val hold = remember { object : NestedScrollConnection {
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = available
                override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
            } }
            Box(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).border(1.dp, p.line, RoundedCornerShape(24.dp)).nestedScroll(hold)) {
                LanguageList(query, chosen, downloadMb, Modifier.heightIn(max = 300.dp), PaddingValues(horizontal = 16.dp, vertical = 6.dp)) { pick(it); close() }
            }
        }
    }
    if (open) LaunchedEffect(Unit) { delay(350); view.bringIntoView() } // once the list and the keyboard are in place
}

/** [chosen]: closed, showing that language; null: ready to type, with [hint] in the empty box. */
@Composable internal fun SearchBox(query: String, change: (String) -> Unit, hint: String, chosen: Lang? = null, label: String = hint, toggle: (() -> Unit)? = null) {
    val p = LocalPalette.current
    val typing = chosen == null
    val edge by animateColorAsState(if (typing && toggle != null) p.ink else p.line, label = "edge")
    val turn by animateFloatAsState(if (typing) 180f else 0f, label = "turn")
    val keys = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).border(1.dp, edge, RoundedCornerShape(24.dp))
        .then(if (toggle != null) Modifier.clickable(role = Role.DropdownList, onClickLabel = label, onClick = toggle) else Modifier)
        .heightIn(min = 60.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Crossfade(chosen, label = "sign") { l ->
            if (l != null) Flag(l) else Canvas(Modifier.size(28.dp).padding(5.dp)) { // a magnifier
                val r = size.width * .38f
                drawCircle(p.soft, r, Offset(r + 1.dp.toPx(), r + 1.dp.toPx()), style = Stroke(1.8.dp.toPx()))
                drawLine(p.soft, Offset(r * 1.85f, r * 1.85f), Offset(size.width, size.height), 1.8.dp.toPx(), StrokeCap.Round)
            }
        }
        if (typing) {
            val here = remember { FocusRequester() }
            BasicTextField(query, change, Modifier.weight(1f).focusRequester(here).semantics { contentDescription = label }, singleLine = true,
                textStyle = TextStyle(p.ink, 18.sp, FontWeight.Medium, fontFamily = Heebo), cursorBrush = SolidColor(p.ink),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { keys.clearFocus() },
                decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) { if (query.isEmpty()) Text(hint, fontSize = 18.sp, color = p.soft, maxLines = 1, overflow = TextOverflow.Ellipsis); field() } })
            if (toggle != null) LaunchedEffect(Unit) { here.requestFocus() }
        } else Text(hint, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (toggle != null) Canvas(Modifier.size(12.dp, 7.dp).graphicsLayer { rotationZ = turn }) {
            drawLine(p.soft, Offset.Zero, Offset(size.width / 2, size.height), 2.dp.toPx(), StrokeCap.Round)
            drawLine(p.soft, Offset(size.width / 2, size.height), Offset(size.width, 0f), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

private class Entry(val lang: Lang, val name: String, val own: String, val mb: Int, val words: List<String>)

private fun plain(s: String) = java.text.Normalizer.normalize(s.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD).filter { it.isLetterOrDigit() || it == ' ' }

/** The app's own language and what is already on the phone come first, then the smaller downloads, then the rest by name. */
@Composable internal fun LanguageList(query: String, chosen: Lang?, downloadMb: (Lang) -> Int, modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(bottom = 28.dp), except: Lang? = null, pick: (Lang) -> Unit) {
    val p = LocalPalette.current
    val locale = LocalConfiguration.current.locales[0]
    val all = remember(locale) {
        val order = Collator.getInstance(locale)
        Lang.all.map { l ->
            val own = l.ownName.replaceFirstChar { it.titlecase(Locale.forLanguageTag(l.code)) }
            Entry(l, l.name(locale), own, downloadMb(l), listOf(l.name(locale), own, l.name(Locale.ENGLISH), l.name(Locale.forLanguageTag("he"))).map(::plain))
        }.sortedWith(compareBy<Entry> { if (it.mb == 0 || it.lang.code == locale.toLanguageTag().take(2)) 0 else if (it.lang.voice == Voice.Blue) 1 else 2 }.thenComparing({ it.name }, order))
    }
    val q = plain(query).trim()
    val found = remember(q, all, except) {
        all.filter { e -> e.lang != except && e.words.any { q in it } }.sortedBy { e -> if (e.words.any { it.startsWith(q) }) 0 else 1 }
    }
    val state = rememberLazyListState()
    LaunchedEffect(q) { state.scrollToItem(0) }
    LazyColumn(modifier.fillMaxWidth(), state, padding) {
        items(found, { it.lang.code }) { e ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).selectable(e.lang == chosen, role = Role.RadioButton) { pick(e.lang) }.heightIn(min = 56.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Flag(e.lang)
                Column(Modifier.weight(1f)) {
                    Text(e.name, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
                    if (e.own != e.name) Text(e.own, fontSize = 13.sp, lineHeight = 17.sp, color = p.soft)
                }
                if (e.lang == chosen) Canvas(Modifier.size(16.dp, 12.dp)) { // a check mark
                    drawLine(p.ink, Offset(0f, size.height * .55f), Offset(size.width * .36f, size.height), 2.2.dp.toPx(), StrokeCap.Round)
                    drawLine(p.ink, Offset(size.width * .36f, size.height), Offset(size.width, 0f), 2.2.dp.toPx(), StrokeCap.Round)
                } else {
                    val notes = listOfNotNull(stringResource(if (e.lang.code == "zh") R.string.chinese_voice_device else R.string.no_voice).takeIf { e.lang.voice == null }, stringResource(R.string.needs_mb, e.mb).takeIf { e.mb > 0 })
                    Text(notes.joinToString(" · "), fontSize = 13.sp, color = p.soft)
                }
            }
        }
        if (found.isEmpty()) item { Text(stringResource(R.string.no_language), Modifier.padding(vertical = 18.dp), fontSize = 16.sp, color = p.soft) }
    }
}
