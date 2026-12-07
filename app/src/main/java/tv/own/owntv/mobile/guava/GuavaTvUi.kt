package tv.own.owntv.mobile.guava

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.mobile.R

private val CardBg = Color(0xFF121A17)
private val Coral = Color(0xFFFF7F6E)
private val OnCoral = Color(0xFF1A0E0B)
private val TextMain = Color(0xFFF4F1EC)
private val TextSoft = Color(0xFFC9D6CC)
private val ButtonDim = Color(0xFF22302A)
private val Busy = Color(0xFFFFB020)
private val Free = Color(0xFF4CD07D)

/** The phone's side after « Envoyer à Guavaplayer TV » (mockup 21): sending, on the TV, or why not. */
@Composable
fun GuavaTvStatusCard() {
    val confirm by GuavaTvLink.confirm.collectAsStateWithLifecycle()
    confirm?.let { ReplaceDialog(it) }
    val status by GuavaTvLink.status.collectAsStateWithLifecycle()
    val s = status ?: return
    Dialog(onDismissRequest = { if (s !is GuavaTvLink.Status.Sending) GuavaTvLink.dismiss() }) {
        Column(
            Modifier.fillMaxWidth().background(CardBg, RoundedCornerShape(24.dp)).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (s) {
                is GuavaTvLink.Status.Sending -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = Coral, strokeWidth = 3.dp)
                        Label(stringResource(R.string.guava_tv_sending, s.tvName))
                    }
                    Title(s.title)
                    Body(stringResource(R.string.guava_tv_sending_hint))
                }
                is GuavaTvLink.Status.Playing -> {
                    Label(stringResource(R.string.guava_tv_playing))
                    Title(s.title)
                    Body(
                        if (s.positionMs > 0) stringResource(R.string.guava_tv_playing_at, s.tvName, position(s.positionMs))
                        else s.tvName,
                    )
                    Body(stringResource(R.string.guava_tv_playing_hint))
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CardButton(stringResource(R.string.guava_tv_take_back), Coral, OnCoral, Modifier.weight(1f)) { GuavaTvLink.takeBack() }
                        CardButton(stringResource(R.string.guava_tv_ok), ButtonDim, TextMain, Modifier.weight(1f)) { GuavaTvLink.dismiss() }
                    }
                }
                is GuavaTvLink.Status.Failed -> {
                    Label(stringResource(R.string.guava_tv_failed))
                    Title(s.title)
                    Body(
                        when (s.reason) {
                            GuavaTvLink.Reason.UNREACHABLE -> stringResource(R.string.guava_tv_failed_unreachable, s.tvName)
                            GuavaTvLink.Reason.REFUSED -> stringResource(R.string.guava_tv_failed_refused, s.tvName)
                            GuavaTvLink.Reason.NOT_FOUND -> stringResource(R.string.guava_tv_failed_notfound, s.tvName)
                        },
                    )
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // The phone had stopped to make room for the TV: it can pick up where it was.
                        if (s.resume != null) {
                            CardButton(stringResource(R.string.guava_tv_take_back), Coral, OnCoral, Modifier.weight(1f)) { GuavaTvLink.takeBack() }
                        }
                        CardButton(stringResource(R.string.guava_tv_ok), ButtonDim, TextMain, Modifier.weight(1f)) { GuavaTvLink.dismiss() }
                    }
                }
            }
        }
    }
}

/** « La TV regarde déjà … — Remplacer ? » (mockup 23). */
@Composable
private fun ReplaceDialog(c: GuavaTvLink.Confirm) {
    Dialog(onDismissRequest = { GuavaTvLink.cancelReplace() }) {
        Column(
            Modifier.fillMaxWidth().background(CardBg, RoundedCornerShape(24.dp)).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.guava_tv_busy_label, c.tv.name), color = Busy, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Title(c.tvPlaying)
            Body(stringResource(R.string.guava_tv_busy_question, c.title))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CardButton(stringResource(R.string.guava_tv_replace), Coral, OnCoral, Modifier.weight(1f)) { GuavaTvLink.confirmReplace() }
                CardButton(stringResource(R.string.guava_tv_cancel), ButtonDim, TextMain, Modifier.weight(1f)) { GuavaTvLink.cancelReplace() }
            }
        }
    }
}

/** « Libre » / « En lecture » under a TV's name (mockup 23), or null while the TV has not answered. */
@Composable
fun guavaTvState(target: GuavaTvLink.Tv): String? {
    val playing by GuavaTvLink.playingOnTv.collectAsStateWithLifecycle()
    val now = playing[target.name] ?: return null
    return if (now.isBlank()) stringResource(R.string.guava_tv_state_free) else stringResource(R.string.guava_tv_state_busy)
}

@Composable
private fun Label(text: String) =
    Text(text, color = Coral, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)

@Composable
private fun Title(text: String) =
    Text(text, color = TextMain, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)

@Composable
private fun Body(text: String) =
    Text(text, color = TextSoft, fontSize = 15.sp, lineHeight = 21.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)

@Composable
private fun CardButton(text: String, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.background(bg, RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 13.dp, horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun position(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val sec = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/**
 * The player's « Envoyer à la TV » button (mockup 22), just before the Cast button. Like Cast, it only
 * shows when there is somewhere to send to: a Guavaplayer TV found on the Wi-Fi. One TV sends at once;
 * several open a small menu to pick one.
 */
@Composable
fun GuavaSendToTvButton(onSent: () -> Unit) {
    val tvs by GuavaTvLink.tvs.collectAsStateWithLifecycle()
    val playing by GuavaTvLink.playingOnTv.collectAsStateWithLifecycle()
    if (tvs.isEmpty()) return
    var menu by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val send = { target: GuavaTvLink.Tv ->
        GuavaTvLink.requestSend(target, GuavaTvLink.playingTitle().orEmpty()) { GuavaTvLink.sendPlaying(target, onSent) }
    }
    Box {
        androidx.compose.material3.IconButton(onClick = {
            if (tvs.size == 1) send(tvs.first()) else menu = true
        }) {
            androidx.compose.material3.Icon(
                tv.own.owntv.mobile.ui.components.MobileIcons.Tv,
                contentDescription = stringResource(R.string.guava_tv_send),
                tint = Coral,
            )
        }
        // The voyant (mockup 23): green = the TV is free, orange = it is already playing something.
        val states = tvs.mapNotNull { playing[it.name] }
        if (states.isNotEmpty()) {
            val anyFree = states.any { it.isBlank() }
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp).size(10.dp)
                    .background(if (anyFree) Free else Busy, androidx.compose.foundation.shape.CircleShape),
            )
        }
        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            tvs.forEach { target ->
                androidx.compose.material3.DropdownMenuItem(
                    text = {
                        Column {
                            Text(target.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            guavaTvState(target)?.let { state ->
                                Text(state, fontSize = 12.sp, color = if (playing[target.name].isNullOrBlank()) Free else Busy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    },
                    onClick = {
                        menu = false
                        send(target)
                    },
                )
            }
        }
    }
}

/**
 * The voyant at the top of every main screen (mockup 24): orange « 📺 TV : … » while a Guavaplayer TV
 * is playing, green « 📺 TV libre » otherwise, nothing when no TV is found. A tap says more.
 */
@Composable
fun GuavaTvPill(modifier: Modifier = Modifier) {
    val tvs by GuavaTvLink.tvs.collectAsStateWithLifecycle()
    val playing by GuavaTvLink.playingOnTv.collectAsStateWithLifecycle()
    val known = tvs.filter { playing.containsKey(it.name) }
    if (known.isEmpty()) return
    val busy = known.firstOrNull { !playing[it.name].isNullOrBlank() }
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val color = if (busy != null) Busy else Free
    Row(
        modifier
            .background(color.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
            .border(1.5.dp, color, RoundedCornerShape(18.dp))
            .clickable { open = true }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(8.dp).background(color, androidx.compose.foundation.shape.CircleShape))
        Text(
            if (busy != null) stringResource(R.string.guava_tv_pill_busy, playing[busy.name].orEmpty())
            else stringResource(R.string.guava_tv_pill_free),
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (open) TvSheet(known, playing) { open = false }
}

/** What each TV is doing, with « Arrêter sur la TV » for one that is playing (mockup 24). */
@Composable
private fun TvSheet(tvs: List<GuavaTvLink.Tv>, playing: Map<String, String>, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().background(CardBg, RoundedCornerShape(24.dp)).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tvs.forEach { target ->
                val now = playing[target.name].orEmpty()
                if (now.isNotBlank()) {
                    Text(stringResource(R.string.guava_tv_busy_label, target.name), color = Busy, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Title(now)
                    Body(stringResource(R.string.guava_tv_one_connection))
                    Row(Modifier.padding(top = 4.dp, bottom = 8.dp)) {
                        CardButton(stringResource(R.string.guava_tv_stop_on_tv), Coral, OnCoral, Modifier.weight(1f)) {
                            GuavaTvLink.stopTv(target)
                            onClose()
                        }
                    }
                } else {
                    Text(stringResource(R.string.guava_tv_free_label, target.name), color = Free, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.padding(top = 4.dp)) {
                CardButton(stringResource(R.string.guava_tv_ok), ButtonDim, TextMain, Modifier.weight(1f), onClose)
            }
        }
    }
}

/**
 * In the player's error panel (mockup 24): when a Guavaplayer TV is playing, the likely reason the
 * stream would not start — a one-connection subscription — and a way to free it and try again here.
 */
@Composable
fun GuavaTvBusyHint(raw: String?, onRetry: () -> Unit) {
    val tvs by GuavaTvLink.tvs.collectAsStateWithLifecycle()
    val playing by GuavaTvLink.playingOnTv.collectAsStateWithLifecycle()
    val busy = tvs.firstOrNull { !playing[it.name].isNullOrBlank() }
    if (busy == null) {
        // The provider's « account in use » answers (458/460) with no TV of ours playing: another
        // device, or the connection a stream just closed that the provider has not freed yet.
        if (raw != null && Regex("\\b(458|460)\\b").containsMatchIn(raw)) {
            Text(
                stringResource(R.string.guava_account_in_use_hint),
                color = Color(0xFFFFD38A),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        return
    }
    Text(
        stringResource(R.string.guava_tv_busy_hint, playing[busy.name].orEmpty()),
        color = Color(0xFFFFD38A),
        fontSize = 13.sp,
        lineHeight = 18.sp,
        textAlign = TextAlign.Center,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 10.dp),
    )
    CardButton(stringResource(R.string.guava_tv_stop_and_play_here), Coral, OnCoral, Modifier.padding(top = 10.dp)) {
        GuavaTvLink.stopTv(busy) { onRetry() }
    }
}
