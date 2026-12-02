package tv.own.owntv.mobile.guava

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import java.util.Calendar
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.launcher.LauncherContinuationKind
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.GuavaPink
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.screens.home.HomeViewModel
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.stageText

/** One card of the "Resume" row: a channel, or a movie / episode with its progress. */
private sealed interface Resume {
    data class Live(val channel: ChannelEntity) : Resume
    data class Vod(val item: LauncherContinuationItem) : Resume
}

/** One station per logo: "TF1 4K" and "VIP: TF1" are the same channel to a viewer. */
private fun List<ChannelEntity>.stations() = distinctBy { it.logoUrl?.takeIf(String::isNotBlank) ?: it.name.lowercase() }

/**
 * Guavaplayer simple mode on the phone (mockup 13): a greeting with search and settings, Live TV as a big
 * tile (the last six channels; a long press resumes the last one), Movies and Series side by side with
 * their newest French posters, then a "Resume" row. The bottom bar is cut to Home, TV, Movies, Series.
 */
@Composable
fun SimpleHomeMobile(
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLive: () -> Unit,
    onOpenMovies: () -> Unit,
    onOpenSeries: () -> Unit,
    onPlayChannel: (Long) -> Unit,
    onPlayerOpened: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: HomeViewModel = koinViewModel()
    val feed by vm.feed.collectAsStateWithLifecycle()
    val settings: tv.own.owntv.core.settings.SettingsRepository = koinInject()
    val profileId by settings.activeProfileId.collectAsStateWithLifecycle(initialValue = -1L)
    val latest by rememberGuavaLatest(profileId.takeIf { it >= 0 }, Unit)
    val palette = LocalStagePalette.current

    val recent = remember(feed) { feed?.recentLive.orEmpty().stations() }
    val resume = remember(feed, recent) {
        val vod = (feed?.continueMovies.orEmpty() + feed?.continueSeries.orEmpty()).sortedByDescending { it.lastEngagementAt }
        buildList<Resume> {
            recent.firstOrNull()?.let { add(Resume.Live(it)) }
            vod.take(8).forEach { add(Resume.Vod(it)) }
            recent.drop(1).take(4).forEach { add(Resume.Live(it)) }
        }
    }
    val greeting = when (remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }) {
        in 5..11 -> R.string.simple_home_good_morning
        in 12..17 -> R.string.simple_home_good_afternoon
        else -> R.string.simple_home_good_evening
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Greeting and settings, then search.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(greeting), style = stageText(24f, 800), color = palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.simple_home_question), style = stageText(14f, 500), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).background(Color.Black.copy(alpha = 0.35f))
                    .combinedClickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center,
            ) { Icon(MobileIcons.Settings, contentDescription = stringResource(R.string.common_nav_settings), tint = palette.text) }
        }
        Row(
            Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(23.dp))
                .background(Color.Black.copy(alpha = 0.4f))
                .combinedClickable(onClick = onOpenSearch)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MobileIcons.Search, contentDescription = null, tint = GuavaPink, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.simple_home_search), style = stageText(15f, 500), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        // 2. Live TV, big: the last six stations; a long press resumes the last one.
        Tile(
            title = stringResource(R.string.common_nav_live_tv),
            subtitle = recent.firstOrNull()?.let { stringResource(R.string.simple_home_last_channel, it.name) }
                ?: stringResource(R.string.simple_home_live_subtitle),
            onClick = onOpenLive,
            onLongClick = recent.firstOrNull()?.let { ch -> { onPlayChannel(ch.id) } },
            modifier = Modifier.fillMaxWidth().height(220.dp),
        ) {
            Badge(stringResource(R.string.simple_home_badge_live), live = true, modifier = Modifier.align(Alignment.TopStart).padding(10.dp))
            Mosaic(recent.take(6))
        }

        // 3. Movies and Series side by side, with their newest posters.
        Row(Modifier.fillMaxWidth().height(190.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(
                title = stringResource(R.string.common_nav_movies),
                subtitle = stringResource(R.string.simple_home_movies_subtitle),
                onClick = onOpenMovies,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { Posters(latest.movies.mapNotNull { it.posterUrl?.takeIf(String::isNotBlank) }.take(3)) }
            Tile(
                title = stringResource(R.string.common_nav_series),
                subtitle = stringResource(R.string.simple_home_series_subtitle),
                onClick = onOpenSeries,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { Posters(latest.series.mapNotNull { it.posterUrl?.takeIf(String::isNotBlank) }.take(3)) }
        }

        // 4. Resume: the last channel, the movies and episodes in progress, then other channels.
        if (resume.isNotEmpty()) {
            Text(stringResource(R.string.simple_home_resume), style = stageText(17f, 800), color = palette.text)
            LazyRow(contentPadding = PaddingValues(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(resume, key = { r -> when (r) { is Resume.Live -> "l" + r.channel.id; is Resume.Vod -> "v" + r.item.stableKey } }) { r ->
                    ResumeCard(r) {
                        when (r) {
                            is Resume.Live -> onPlayChannel(r.channel.id)
                            is Resume.Vod -> if (r.item.kind == LauncherContinuationKind.EPISODE) {
                                vm.playEpisode(r.item.targetItemId, r.item.positionMs, onPlayerOpened)
                            } else {
                                vm.playMovie(r.item.sourceItemId, r.item.positionMs, onPlayerOpened)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Tile(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    picture: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier.clip(RoundedCornerShape(20.dp)).background(Color.Black.copy(alpha = 0.32f))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        picture()
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xF208100B), Color(0xF208100B))))
                .padding(start = 14.dp, end = 14.dp, top = 22.dp, bottom = 10.dp),
        ) {
            Text(title, style = stageText(20f, 800), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = stageText(12f, 500), color = Color(0xFFD7DED9), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The last stations as a 3 × 2 grid of logo cards; the TV icon while there are none. */
@Composable
private fun BoxScope.Mosaic(channels: List<ChannelEntity>) {
    if (channels.isEmpty()) {
        Icon(MobileIcons.LiveTv, contentDescription = null, tint = GuavaPink, modifier = Modifier.align(Alignment.Center).padding(bottom = 40.dp).size(64.dp))
        return
    }
    Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 40.dp, bottom = 62.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (r in 0 until 2) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in 0 until 3) {
                    val ch = channels.getOrNull(r * 3 + c)
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = if (ch != null) 0.10f else 0.04f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (ch != null) {
                            if (!ch.logoUrl.isNullOrBlank()) {
                                AsyncImage(model = ch.logoUrl, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(8.dp))
                            } else {
                                Text(ch.name, style = stageText(11f, 700), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(4.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The newest posters side by side above the title; the section's icon while there are none. */
@Composable
private fun BoxScope.Posters(urls: List<String>) {
    if (urls.isEmpty()) {
        Icon(MobileIcons.Movie, contentDescription = null, tint = GuavaPink, modifier = Modifier.align(Alignment.Center).padding(bottom = 40.dp).size(52.dp))
        return
    }
    Row(Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 52.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        urls.forEach { url ->
            AsyncImage(
                model = url, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(Color(0xFF0F2218)),
            )
        }
    }
}

@Composable
private fun Badge(text: String, live: Boolean, modifier: Modifier = Modifier) {
    Text(
        text,
        style = stageText(10f, 800),
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.clip(RoundedCornerShape(7.dp)).background(if (live) Color(0xFFE5484D) else Color.Black.copy(alpha = 0.6f)).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
private fun ResumeCard(r: Resume, onClick: () -> Unit) {
    Box(
        Modifier.size(150.dp, 88.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.35f))
            .combinedClickable(onClick = onClick),
    ) {
        when (r) {
            is Resume.Live -> {
                if (!r.channel.logoUrl.isNullOrBlank()) {
                    AsyncImage(model = r.channel.logoUrl, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.align(Alignment.Center).padding(bottom = 18.dp).size(52.dp))
                }
                Badge(stringResource(R.string.simple_home_badge_live), live = true, modifier = Modifier.align(Alignment.TopStart).padding(6.dp))
            }
            is Resume.Vod -> {
                if (!r.item.posterUrl.isNullOrBlank()) {
                    AsyncImage(model = r.item.posterUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Badge(
                    stringResource(if (r.item.kind == LauncherContinuationKind.EPISODE) R.string.simple_home_badge_series else R.string.simple_home_badge_movie),
                    live = false,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                )
            }
        }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))
                .padding(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
        ) {
            val sep = stringResource(R.string.content_epg_bits_separator)
            val title = when (r) {
                is Resume.Live -> r.channel.name
                is Resume.Vod -> listOfNotNull(r.item.containerTitle?.takeIf { r.item.kind == LauncherContinuationKind.EPISODE }, r.item.title).joinToString(sep)
            }
            Text(title, style = stageText(11f, 700), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (r is Resume.Vod && r.item.durationMs > 0) {
                val progress = (r.item.positionMs.toFloat() / r.item.durationMs).coerceIn(0f, 1f)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.25f))) {
                    Box(Modifier.fillMaxWidth(progress).height(3.dp).background(GuavaPink))
                }
            }
        }
    }
}
