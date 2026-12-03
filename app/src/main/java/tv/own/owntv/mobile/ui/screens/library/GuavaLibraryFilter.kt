package tv.own.owntv.mobile.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.guava.GuavaVodFilter
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.nav.windowHeightDp
import tv.own.owntv.mobile.ui.screens.home.formatCount
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageButtonStyle
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageText

/**
 * Guavaplayer (mockup 16): the row of languages under the Library's title. "All", then each language the
 * category names carry (French first); several can be ticked. Ticking one shows "All" filtered.
 */
@Composable
internal fun GuavaLangChips(
    options: List<GuavaVodFilter.LangOption>,
    ticked: Set<String>,
    onToggle: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GuavaChip(stringResource(R.string.guava_lang_all), on = ticked.isEmpty()) { onToggle(null) }
        options.forEach { o -> GuavaChip(o.code, on = o.code in ticked) { onToggle(o.code) } }
    }
}

@Composable
private fun GuavaChip(text: String, on: Boolean, onClick: () -> Unit) {
    val palette = LocalStagePalette.current
    val accent = stageAccent
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .height(38.dp)
            .clip(shape)
            .background(if (on) accent.accent else palette.text.copy(alpha = 0.08f))
            .clickable(role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (on) StageIcon(MobileIcons.Check, 16.dp, accent.onAccent)
        Text(text, style = stageText(15f, if (on) 800 else 700), color = if (on) accent.onAccent else palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A square to tick, drawn at the start of a genre row. */
@Composable
private fun GuavaTick(on: Boolean) {
    val accent = stageAccent
    val palette = LocalStagePalette.current
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier.size(22.dp).clip(shape)
            .then(if (on) Modifier.background(accent.accent) else Modifier.border(2.dp, palette.dim, shape)),
        contentAlignment = Alignment.Center,
    ) {
        if (on) StageIcon(MobileIcons.Check, 16.dp, accent.onAccent)
    }
}

/**
 * The genres sheet: the ticked languages' categories merged by genre, each with a box to tick, "Tick all" /
 * "Untick all", the count, and a way back to OwnTV's own one-category sheet.
 */
@Composable
internal fun GuavaGenresSheet(
    langs: Set<String>,
    genres: List<GuavaVodFilter.GenreOption>,
    countText: String,
    onGenre: (String, Boolean) -> Unit,
    onAll: (Boolean) -> Unit,
    onOneCategory: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title = if (langs.isEmpty()) stringResource(R.string.guava_genres_title)
    else stringResource(R.string.guava_genres_title_langs, langs.sorted().joinToString(" + "))
    MobileBottomSheet(onDismissRequest = onDismiss, title = title) {
        StageSheetHeader(title = title)
        Row(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StageButton(text = stringResource(R.string.guava_genres_all_on), onClick = { onAll(true) }, small = true)
            StageButton(text = stringResource(R.string.guava_genres_all_off), onClick = { onAll(false) }, small = true)
        }
        val listMax = (windowHeightDp() * 0.79f).dp - 220.dp
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = listMax.coerceAtLeast(160.dp))) {
            if (genres.isEmpty()) item(key = "empty") {
                Text(
                    stringResource(R.string.guava_genres_empty),
                    style = stageText(15f, 500),
                    color = LocalStagePalette.current.dim,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(12.dp),
                )
            }
            items(genres, key = { it.key }) { g ->
                StageMenuItem(
                    label = genreName(g),
                    onClick = { onGenre(g.key, !g.on) },
                    leading = { GuavaTick(g.on) },
                    value = g.langs.joinToString(" · ").takeIf { it.isNotEmpty() && langs.size != 1 },
                    count = formatCount(g.count),
                    role = Role.Checkbox,
                    height = 50.dp,
                )
            }
            item(key = "one-category") {
                StageMenuItem(
                    label = stringResource(R.string.guava_genres_one_category),
                    onClick = onOneCategory,
                    icon = MobileIcons.FormatListBulleted,
                    chevron = true,
                )
            }
        }
        StageButton(
            text = stringResource(R.string.guava_genres_show, countText),
            onClick = onDismiss,
            style = StageButtonStyle.PRIMARY,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp),
        )
    }
}

/** The name of a genre: translated for the ones the table knows, the provider's own words otherwise. */
@Composable
private fun genreName(g: GuavaVodFilter.GenreOption): String = when (g.key) {
    "general" -> stringResource(R.string.guava_genre_general)
    "football" -> stringResource(R.string.guava_genre_football)
    "basketball" -> stringResource(R.string.guava_genre_basketball)
    "hockey" -> stringResource(R.string.guava_genre_hockey)
    "baseball" -> stringResource(R.string.guava_genre_baseball)
    "rugby" -> stringResource(R.string.guava_genre_rugby)
    "americanfootball" -> stringResource(R.string.guava_genre_americanfootball)
    "fight" -> stringResource(R.string.guava_genre_fight)
    "motorsport" -> stringResource(R.string.guava_genre_motorsport)
    "golf" -> stringResource(R.string.guava_genre_golf)
    "cycling" -> stringResource(R.string.guava_genre_cycling)
    "handball" -> stringResource(R.string.guava_genre_handball)
    "tennis" -> stringResource(R.string.guava_genre_tennis)
    "afl" -> stringResource(R.string.guava_genre_afl)
    "classics" -> stringResource(R.string.guava_genre_classics)
    "martial" -> stringResource(R.string.guava_genre_martial)
    "top" -> stringResource(R.string.guava_genre_top)
    "saga" -> stringResource(R.string.guava_genre_saga)
    "ad" -> stringResource(R.string.guava_genre_ad)
    "hbo" -> stringResource(R.string.guava_genre_hbo)
    "paramount" -> stringResource(R.string.guava_genre_paramount)
    "discovery" -> stringResource(R.string.guava_genre_discovery)
    "marvel" -> stringResource(R.string.guava_genre_marvel)
    "showtime" -> stringResource(R.string.guava_genre_showtime)
    "starwars" -> stringResource(R.string.guava_genre_starwars)
    "asia" -> stringResource(R.string.guava_genre_asia)
    "reality" -> stringResource(R.string.guava_genre_reality)
    "kids" -> stringResource(R.string.guava_genre_kids)
    "animation" -> stringResource(R.string.guava_genre_animation)
    "action" -> stringResource(R.string.guava_genre_action)
    "adventure" -> stringResource(R.string.guava_genre_adventure)
    "comedy" -> stringResource(R.string.guava_genre_comedy)
    "drama" -> stringResource(R.string.guava_genre_drama)
    "horror" -> stringResource(R.string.guava_genre_horror)
    "thriller" -> stringResource(R.string.guava_genre_thriller)
    "scifi" -> stringResource(R.string.guava_genre_scifi)
    "western" -> stringResource(R.string.guava_genre_western)
    "documentary" -> stringResource(R.string.guava_genre_documentary)
    "romance" -> stringResource(R.string.guava_genre_romance)
    "fantasy" -> stringResource(R.string.guava_genre_fantasy)
    "war" -> stringResource(R.string.guava_genre_war)
    "crime" -> stringResource(R.string.guava_genre_crime)
    "music" -> stringResource(R.string.guava_genre_music)
    "sport" -> stringResource(R.string.guava_genre_sport)
    "christmas" -> stringResource(R.string.guava_genre_christmas)
    "history" -> stringResource(R.string.guava_genre_history)
    "biography" -> stringResource(R.string.guava_genre_biography)
    "family" -> stringResource(R.string.guava_genre_family)
    "mystery" -> stringResource(R.string.guava_genre_mystery)
    "new" -> stringResource(R.string.guava_genre_new)
    "4k" -> stringResource(R.string.guava_genre_4k)
    "netflix" -> stringResource(R.string.guava_genre_netflix)
    "disney" -> stringResource(R.string.guava_genre_disney)
    "prime" -> stringResource(R.string.guava_genre_prime)
    "apple" -> stringResource(R.string.guava_genre_apple)
    "standup" -> stringResource(R.string.guava_genre_standup)
    else -> g.label
}
