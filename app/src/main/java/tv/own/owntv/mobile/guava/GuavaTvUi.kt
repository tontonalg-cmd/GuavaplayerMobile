package tv.own.owntv.mobile.guava

import androidx.compose.foundation.background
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

/** The phone's side after « Envoyer à Guavaplayer TV » (mockup 21): sending, on the TV, or why not. */
@Composable
fun GuavaTvStatusCard() {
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
    return if (h > 0) "%d:%02d:%02d".format(java.util.Locale.ROOT, h, m, sec) else "%d:%02d".format(java.util.Locale.ROOT, m, sec)
}

/**
 * The player's « Envoyer à la TV » button (mockup 22), just before the Cast button. Like Cast, it only
 * shows when there is somewhere to send to: a Guavaplayer TV found on the Wi-Fi. One TV sends at once;
 * several open a small menu to pick one.
 */
@Composable
fun GuavaSendToTvButton(onSent: () -> Unit) {
    val tvs by GuavaTvLink.tvs.collectAsStateWithLifecycle()
    if (tvs.isEmpty()) return
    var menu by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Box {
        androidx.compose.material3.IconButton(onClick = {
            if (tvs.size == 1) GuavaTvLink.sendPlaying(tvs.first(), onSent) else menu = true
        }) {
            androidx.compose.material3.Icon(
                tv.own.owntv.mobile.ui.components.MobileIcons.Tv,
                contentDescription = stringResource(R.string.guava_tv_send),
                tint = Coral,
            )
        }
        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            tvs.forEach { target ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(target.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        menu = false
                        GuavaTvLink.sendPlaying(target, onSent)
                    },
                )
            }
        }
    }
}

/**
 * In the player's error panel: the provider's « account already in use » answers (458/460) get a
 * plain explanation — on a one-connection subscription, another device is usually playing.
 */
@Composable
fun GuavaAccountInUseHint(raw: String?) {
    if (raw == null || !Regex("\\b(458|460)\\b").containsMatchIn(raw)) return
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

/**
 * Under the cast error (« L'appareil … ne peut pas lire ce flux »): the two other ways to get the
 * picture on the big screen — a Guavaplayer TV on the Wi-Fi, or another app (Google Photos, VLC…),
 * many of which cast streams the default receiver refuses. Each only shows when it can do something.
 */
@Composable
fun GuavaCastFallbackButtons() {
    val tvs by GuavaTvLink.tvs.collectAsStateWithLifecycle()
    val canOpen = GuavaOpenElsewhere.canOpen()
    if (tvs.isEmpty() && !canOpen) return
    var menu by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 6.dp)) {
        Text(
            stringResource(R.string.guava_cast_fallback_hint),
            color = TextSoft,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
        if (tvs.isNotEmpty()) {
            Box {
                androidx.compose.material3.TextButton(onClick = {
                    if (tvs.size == 1) GuavaTvLink.sendPlaying(tvs.first()) else menu = true
                }) {
                    Text(
                        if (tvs.size == 1) stringResource(R.string.guava_tv_send_named, tvs.first().name)
                        else stringResource(R.string.guava_tv_send),
                        color = Coral,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    tvs.forEach { target ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(target.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            onClick = {
                                menu = false
                                GuavaTvLink.sendPlaying(target)
                            },
                        )
                    }
                }
            }
        }
        if (canOpen) {
            androidx.compose.material3.TextButton(onClick = { GuavaOpenElsewhere.open() }) {
                Text(stringResource(R.string.guava_open_elsewhere), color = Coral)
            }
        }
    }
}
