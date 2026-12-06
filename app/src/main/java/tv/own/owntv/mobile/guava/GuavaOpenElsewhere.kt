package tv.own.owntv.mobile.guava

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.mediarouter.app.MediaRouteChooserDialogFragment
import androidx.mediarouter.app.MediaRouteDialogFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.player.ExternalPlayerLauncher
import tv.own.owntv.core.settings.SourceOverrides
import tv.own.owntv.core.stalker.StreamUrlResolver
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.screens.library.VodTuner
import tv.own.owntv.mobile.ui.screens.live.LiveTuner

/**
 * « Ouvrir dans un autre lecteur… » in the cast chooser (mockup 18): hands what is playing to another
 * app — Google Photos, VLC, MX Player… — through Android's own "Open with" window, then stops it here so
 * the playlist is not streamed twice. Google Photos casts to more devices than the Cast SDK reaches.
 */
object GuavaOpenElsewhere {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun vod(): VodTuner? = runCatching { GlobalContext.get().get<VodTuner>() }.getOrNull()
    private fun live(): LiveTuner? = runCatching { GlobalContext.get().get<LiveTuner>() }.getOrNull()

    /** Whether something of ours is playing that another app could take. */
    fun canOpen(): Boolean = vod()?.playing?.value != null || live()?.channel?.value != null

    fun open() {
        val vod = vod()
        if (vod?.playing?.value != null) {
            vod.openPlayingElsewhere()
            return
        }
        val live = live() ?: return
        val channel = live.channel.value ?: return
        scope.launch {
            runCatching {
                val koin = GlobalContext.get()
                val source = withContext(Dispatchers.IO) { koin.get<SourceDao>().getById(channel.sourceId) }
                val resolver = koin.get<StreamUrlResolver>()
                val url = if (resolver.needsResolve(source)) resolver.resolve(source!!, channel.streamUrl) else channel.streamUrl
                koin.get<ExternalPlayerLauncher>().launch(
                    url = url,
                    title = channel.name,
                    userAgent = source?.userAgent,
                    httpHeaders = SourceOverrides.headersWithReferer(channel.httpHeaders, source),
                )
                live.stop()
            }
        }
    }
}

/** The cast button's chooser, with the « Ouvrir dans un autre lecteur… » line under the devices. */
class GuavaCastDialogFactory : MediaRouteDialogFactory() {
    override fun onCreateChooserDialogFragment(): MediaRouteChooserDialogFragment = GuavaCastChooserFragment()
}

class GuavaCastChooserFragment : MediaRouteChooserDialogFragment() {
    override fun onCreateChooserDialog(context: Context, savedInstanceState: Bundle?): androidx.mediarouter.app.MediaRouteChooserDialog {
        val dialog = super.onCreateChooserDialog(context, savedInstanceState)
        dialog.setOnShowListener { addOpenElsewhereRow(dialog) }
        return dialog
    }

    private fun addOpenElsewhereRow(dialog: Dialog) {
        if (!GuavaOpenElsewhere.canOpen()) return
        val ctx = dialog.context
        val dp = { v: Int -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics).toInt() }
        val row = TextView(ctx).apply {
            text = ctx.getString(R.string.guava_open_elsewhere)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(GUAVA_CORAL_DARK)
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(52)
            setPadding(dp(24), dp(6), dp(24), dp(6))
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.guava_ic_open_in_new, 0, 0, 0)
            compoundDrawablePadding = dp(18)
            isClickable = true
            isFocusable = true
            val ripple = TypedValue()
            if (ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) setBackgroundResource(ripple.resourceId)
            setOnClickListener {
                dismissAllowingStateLoss()
                GuavaOpenElsewhere.open()
            }
        }
        val list = dialog.findViewById<ListView>(androidx.mediarouter.R.id.mr_chooser_list)
        if (list != null) {
            list.addFooterView(row, null, false)
            return
        }
        // Another chooser layout (the dynamic one): put the line at the bottom of the dialog instead.
        val content = dialog.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0) as? LinearLayout ?: return
        content.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private companion object {
        /** A darker « Chair de goyave », readable on the chooser's light background as on a dark one. */
        const val GUAVA_CORAL_DARK = 0xFFD9584A.toInt()
    }
}
