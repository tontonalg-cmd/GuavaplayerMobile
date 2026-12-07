package tv.own.owntv.mobile.guava

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.koin.core.context.GlobalContext
import tv.own.owntv.mobile.R
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.mobile.ui.screens.library.VodTuner
import tv.own.owntv.mobile.ui.screens.live.LiveTuner

/**
 * Guavaplayer (mockup 21): « Envoyer à Guavaplayer TV ». While the app is on screen it looks for
 * Guavaplayer TV on the same Wi-Fi (Android's network service discovery), and sends it what to play:
 * the playlist's server and the provider's own id for the film, episode or channel, plus where it had
 * got to. The TV plays it with its own subscription; the phone then stops, so the account is used once.
 */
object GuavaTvLink {
    private const val SERVICE_TYPE = "_guavaplayer._tcp."
    private const val NAME_PREFIX = "Guavaplayer · "

    data class Tv(val name: String, val host: String, val port: Int)

    /** What the phone shows after a send: in progress, done, or why not. */
    sealed interface Status {
        val tvName: String
        val title: String
        data class Sending(override val tvName: String, override val title: String) : Status
        data class Playing(override val tvName: String, override val title: String, val positionMs: Long, val resume: Resume?) : Status
        data class Failed(override val tvName: String, override val title: String, val reason: Reason, val resume: Resume? = null) : Status
    }
    enum class Reason { UNREACHABLE, REFUSED, NOT_FOUND }

    /** How to take the film back on the phone. */
    sealed interface Resume {
        data class Movie(val id: Long, val positionMs: Long) : Resume
        data class Episode(val id: Long, val positionMs: Long) : Resume
        data class Live(val channelId: Long) : Resume
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _tvs = MutableStateFlow<List<Tv>>(emptyList())
    val tvs: StateFlow<List<Tv>> = _tvs.asStateFlow()

    private val _status = MutableStateFlow<Status?>(null)
    val status: StateFlow<Status?> = _status.asStateFlow()

    fun dismiss() { _status.value = null }

    // --- Voyant (mockup 23) -------------------------------------------------------------------------

    /** What each TV said it is playing, by name: "" = free. A TV not in the map has not answered yet. */
    private val _playing = MutableStateFlow<Map<String, String>>(emptyMap())
    val playingOnTv: StateFlow<Map<String, String>> = _playing.asStateFlow()

    /** A send waiting for « Remplacer » because the TV is already playing something. */
    data class Confirm(val tv: Tv, val tvPlaying: String, val title: String, val send: () -> Unit)
    private val _confirm = MutableStateFlow<Confirm?>(null)
    val confirm: StateFlow<Confirm?> = _confirm.asStateFlow()
    fun confirmReplace() { _confirm.value?.let { _confirm.value = null; it.send() } }
    fun cancelReplace() { _confirm.value = null }

    /** Sends at once to a free TV; asks first when it is already playing something else. */
    fun requestSend(tv: Tv, title: String, send: () -> Unit) {
        val busy = _playing.value[tv.name].orEmpty()
        if (busy.isBlank()) send() else _confirm.value = Confirm(tv, busy, title, send)
    }

    /** What the phone itself is playing, for the TV's little orange line (option 4). */
    fun playingTitle(): String? =
        vod()?.playing?.value?.title ?: live()?.channel?.value?.name

    private var pollJob: Job? = null
    private var reportJob: Job? = null

    /** Light: one tiny question per TV every 15 s, only while the app is on screen and a TV is found. */
    private fun startPolling() {
        if (pollJob != null) return
        pollJob = scope.launch {
            while (true) {
                val found = _tvs.value
                if (found.isNotEmpty()) {
                    val answers = found.associate { it.name to hello(it) }
                    _playing.value = answers.filterValues { it != null }.mapValues { it.value.orEmpty() }
                    // Still watching: say it again, so the TV's orange line stays (it fades after ~100 s).
                    playingTitle()?.let { report(it) }
                }
                delay(15_000)
            }
        }
        // Tell the TVs what the phone is watching, as soon as it changes.
        reportJob = scope.launch {
            val vodFlow = vod()?.playing ?: flowOf(null)
            val liveFlow = live()?.channel ?: flowOf(null)
            combine(vodFlow, liveFlow) { v, c -> v?.title ?: c?.name }
                .distinctUntilChanged()
                .collect { title -> report(title) }
        }
    }

    private fun stopPolling() {
        pollJob?.cancel(); pollJob = null
        reportJob?.cancel(); reportJob = null
        _playing.value = emptyMap()
    }

    private fun report(title: String?) {
        val found = _tvs.value
        if (found.isEmpty()) return
        val body = JSONObject().put("deviceId", GuavaSettings.phoneId()).put("device", phoneName()).put("playing", title.orEmpty())
        scope.launch { found.forEach { post(it, "/guava/status", body, quick = true) } }
    }

    /** What the TV is playing ("" = nothing), or null when it does not answer. */
    private suspend fun hello(tv: Tv): String? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = URL("http", tv.host, tv.port, "/guava/hello").openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 3_000
                connection.readTimeout = 3_000
                if (connection.responseCode != 200) return@runCatching null
                val text = connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                JSONObject(text).optString("playing")
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    // --- Finding the TV ---------------------------------------------------------------------------

    private var nsd: NsdManager? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    private val resolving = ArrayDeque<NsdServiceInfo>()
    private var busy = false

    fun startDiscovery(context: Context) {
        if (discovery != null) return
        val manager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, error: Int) { discovery = null }
            override fun onStopDiscoveryFailed(type: String, error: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) { scope.launch { queueResolve(info) } }
            override fun onServiceLost(info: NsdServiceInfo) {
                scope.launch { _tvs.value = _tvs.value.filterNot { it.name == displayName(info.serviceName) } }
            }
        }
        runCatching { manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }.onSuccess {
            nsd = manager
            discovery = listener
        }
        startPolling()
    }

    fun stopDiscovery() {
        // The app leaves the screen: the TVs stop showing the phone after a short while on their own.
        stopPolling()
        runCatching { discovery?.let { nsd?.stopServiceDiscovery(it) } }
        discovery = null
        resolving.clear()
        busy = false
        _tvs.value = emptyList()
    }

    private fun displayName(serviceName: String) = serviceName.removePrefix(NAME_PREFIX).ifBlank { serviceName }

    /** Android resolves one service at a time, so they wait their turn. */
    private fun queueResolve(info: NsdServiceInfo) {
        resolving.addLast(info)
        if (!busy) resolveNext()
    }

    @Suppress("DEPRECATION")
    private fun resolveNext() {
        val manager = nsd ?: return
        val next = resolving.removeFirstOrNull() ?: run { busy = false; return }
        busy = true
        runCatching {
            manager.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, error: Int) { scope.launch { resolveNext() } }
                override fun onServiceResolved(info: NsdServiceInfo) {
                    val host = info.host?.hostAddress
                    scope.launch {
                        if (host != null) {
                            val tv = Tv(displayName(info.serviceName), host, info.port)
                            _tvs.value = _tvs.value.filterNot { it.name == tv.name } + tv
                        }
                        resolveNext()
                    }
                }
            })
        }.onFailure { busy = false }
    }

    // --- Sending ----------------------------------------------------------------------------------

    /** Whether something is playing on the phone that the TV could take. */
    fun canSendPlaying(): Boolean = vod()?.playing?.value != null || live()?.channel?.value != null

    /** The film, episode or channel playing on the phone; the phone stops once the TV has it. */
    fun sendPlaying(tv: Tv, onSent: () -> Unit = {}) {
        afterSend = onSent
        scope.launch {
            val vod = vod()
            val playing = vod?.playing?.value
            if (playing != null) {
                vod.saveProgress()
                when (playing.mediaType) {
                    MediaType.MOVIE -> sendMovieNow(tv, playing.itemId, stopPhone = true)
                    MediaType.EPISODE -> sendEpisodeNow(tv, playing.itemId, stopPhone = true)
                    else -> Unit
                }
                return@launch
            }
            live()?.channel?.value?.let { sendChannelNow(tv, it, stopPhone = true) }
        }
    }

    fun sendMovie(tv: Tv, movieId: Long) { afterSend = null; scope.launch { sendMovieNow(tv, movieId, stopPhone = false) } }
    fun sendEpisode(tv: Tv, episodeId: Long) { afterSend = null; scope.launch { sendEpisodeNow(tv, episodeId, stopPhone = false) } }
    fun sendChannel(tv: Tv, channel: ChannelEntity) { afterSend = null; scope.launch { sendChannelNow(tv, channel, stopPhone = false) } }

    private suspend fun sendMovieNow(tv: Tv, movieId: Long, stopPhone: Boolean) {
        val movie = io { koin().get<MovieDao>().getById(movieId) } ?: return
        val position = savedPosition(MediaType.MOVIE, movie.id)
        val body = base("movie", movie.sourceId, movie.remoteId, movie.name, position)
        send(tv, movie.name, body, position, Resume.Movie(movie.id, position)) { if (stopPhone) vod()?.stop() }
    }

    private suspend fun sendEpisodeNow(tv: Tv, episodeId: Long, stopPhone: Boolean) {
        val dao = koin().get<SeriesDao>()
        val episode = io { dao.getEpisodeById(episodeId) } ?: return
        val show = io { dao.getSeriesById(episode.seriesId) } ?: return
        val position = savedPosition(MediaType.EPISODE, episode.id)
        val title = koin().get<Context>().getString(R.string.guava_tv_episode_title, show.name, episode.seasonNumber, episode.episodeNumber)
        val body = base("episode", show.sourceId, episode.remoteId, title, position)
            .put("seriesRemoteId", show.remoteId ?: "")
            .put("seriesName", show.name)
            .put("season", episode.seasonNumber)
            .put("episode", episode.episodeNumber)
        send(tv, title, body, position, Resume.Episode(episode.id, position)) { if (stopPhone) vod()?.stop() }
    }

    private suspend fun sendChannelNow(tv: Tv, channel: ChannelEntity, stopPhone: Boolean) {
        val body = base("live", channel.sourceId, channel.remoteId, channel.name, 0)
        send(tv, channel.name, body, 0, Resume.Live(channel.id)) { if (stopPhone) live()?.stop() }
    }

    private suspend fun base(kind: String, sourceId: Long, remoteId: String?, name: String, position: Long): JSONObject {
        val source = io { koin().get<SourceDao>().getById(sourceId) }
        return JSONObject()
            .put("v", 1)
            .put("deviceId", GuavaSettings.phoneId())
            .put("device", phoneName())
            .put("kind", kind)
            .put("host", source?.url?.let(::hostOf) ?: "")
            .put("remoteId", remoteId ?: "")
            .put("name", name)
            .put("positionMs", position)
    }

    /** What to do on the phone once the TV has it — the player closes itself (mockup 22). */
    private var afterSend: (() -> Unit)? = null

    private suspend fun send(tv: Tv, title: String, body: JSONObject, position: Long, resume: Resume, onPlaying: () -> Unit) {
        _status.value = Status.Sending(tv.name, title)
        // The subscription has one connection: the phone lets go of it BEFORE the TV starts, and the
        // provider gets a moment to notice — otherwise the TV is refused (458/460) while the phone still
        // holds the stream. This covers a send from the ⋯ menu while the mini player is still playing.
        val phonePlaying = vod()?.playing?.value != null || live()?.channel?.value != null
        if (phonePlaying) {
            runCatching { vod()?.saveProgress() }
            vod()?.stop()
            live()?.stop()
            report(null)
            delay(HAND_OVER_MS)
        }
        val code = post(tv, "/guava/play", body)
        val after = afterSend
        afterSend = null
        _status.value = when (code) {
            200 -> {
                onPlaying()
                runCatching { after?.invoke() }
                _playing.value = _playing.value + (tv.name to title)
                Status.Playing(tv.name, title, position, resume)
            }
            403 -> Status.Failed(tv.name, title, Reason.REFUSED, resume.takeIf { phonePlaying })
            404 -> Status.Failed(tv.name, title, Reason.NOT_FOUND, resume.takeIf { phonePlaying })
            else -> Status.Failed(tv.name, title, Reason.UNREACHABLE, resume.takeIf { phonePlaying })
        }
    }

    /** How long the provider is given to free the phone's connection before the TV asks for one. */
    private const val HAND_OVER_MS = 3_000L

    /** « Arrêter sur la TV » (mockup 24): the TV closes its player; then [after], once it has let go. */
    fun stopTv(tv: Tv, after: () -> Unit = {}) {
        scope.launch {
            post(tv, "/guava/stop", JSONObject().put("deviceId", GuavaSettings.phoneId()).put("device", phoneName()), quick = true)
            // The provider takes a moment to free the connection.
            delay(2_000)
            hello(tv)?.let { now -> _playing.value = _playing.value + (tv.name to now) }
            after()
        }
    }

    /** « Reprendre ici » (mockup 21): the TV stops, the phone plays from where it had been sent. */
    fun takeBack() {
        val current = _status.value
        // From a failed send too: the phone had stopped to make room, so it can pick up again.
        if (current is Status.Failed) {
            _status.value = null
            scope.launch { resumeHere(current.resume) }
            return
        }
        val playing = current as? Status.Playing ?: return
        _status.value = null
        scope.launch {
            _tvs.value.firstOrNull { it.name == playing.tvName }?.let { tv ->
                post(tv, "/guava/stop", JSONObject().put("deviceId", GuavaSettings.phoneId()).put("device", phoneName()))
            }
            // The TV needs a moment to let go of the connection too.
            delay(HAND_OVER_MS)
            resumeHere(playing.resume)
        }
    }

    private suspend fun resumeHere(resume: Resume?) {
        when (resume) {
            is Resume.Movie -> vod()?.playMovie(resume.id, resume.positionMs)
            is Resume.Episode -> vod()?.playEpisode(resume.id, resume.positionMs)
            is Resume.Live -> live()?.tune(resume.channelId)
            null -> Unit
        }
    }

    /** The HTTP status the TV answered, or -1 when it could not be reached. Waits while the TV asks. */
    private suspend fun post(tv: Tv, path: String, body: JSONObject, quick: Boolean = false): Int = withContext(Dispatchers.IO) {
        runCatching {
            val connection = URL("http", tv.host, tv.port, path).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 5_000
                connection.readTimeout = if (quick) 3_000 else 75_000 // the TV may be asking « Accepter ce téléphone ? »
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                connection.responseCode
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(-1)
    }

    private suspend fun savedPosition(type: MediaType, id: Long): Long {
        val koin = koin()
        val profile = koin.get<SettingsRepository>().activeProfileId.first()
        if (profile < 0) return 0L
        return io { koin.get<ProgressDao>().get(profile, type, id)?.positionMs } ?: 0L
    }

    private fun hostOf(url: String): String =
        runCatching { URI(url.trim()).host }.getOrNull()?.lowercase()
            ?: url.substringAfter("://").substringBefore('/').substringBefore(':').lowercase()

    private fun phoneName(): String {
        val context = runCatching { GlobalContext.get().get<Context>() }.getOrNull()
        val named = context?.let {
            runCatching { android.provider.Settings.Global.getString(it.contentResolver, "device_name") }.getOrNull()
        }
        return named?.takeIf { it.isNotBlank() } ?: Build.MODEL
    }

    private fun koin() = GlobalContext.get()
    private fun vod(): VodTuner? = runCatching { koin().get<VodTuner>() }.getOrNull()
    private fun live(): LiveTuner? = runCatching { koin().get<LiveTuner>() }.getOrNull()
    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }
}
