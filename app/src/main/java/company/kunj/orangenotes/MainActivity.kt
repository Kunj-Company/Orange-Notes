package company.kunj.orangenotes

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.animation.PathInterpolator
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.ui.GlassBackdropHost
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.features.integration.NoteLauncher
import company.kunj.orangenotes.nav.AppNav

class MainActivity : FragmentActivity() {
    private var startNoteId by mutableStateOf<String?>(null)
    private var startAutoFocus by mutableStateOf(false)
    private var openReminders by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestHighRefreshRate()
        installSplashExit()
        readIntent(intent)
        val firstLaunch = savedInstanceState == null
        setContent {
            val settings by AppGraph.settings.flow.collectAsState(AppSettings())
            OrangeTheme(settings.themeMode, settings.colorTheme) {
                val colors = OrangeTheme.colors
                // Light/dark status + navigation bar icons follow the in-app theme, not just the system one.
                DisposableEffect(colors.isDark) {
                    val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { colors.isDark }
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    onDispose {}
                }
                // Opening animation: the app rises out of the splash (scale 0.94 -> 1, fade in, 28dp lift) on a soft spring.
                val reveal = remember { Animatable(if (firstLaunch) 0f else 1f) }
                LaunchedEffect(Unit) { reveal.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) }
                val lift = with(LocalDensity.current) { 28.dp.toPx() }
                val revealing = reveal.value < 0.999f
                // Root backdrop for Liquid Glass: screens mark their scrolling content with Modifier.glassSource().
                GlassBackdropHost {
                    Box(Modifier.fillMaxSize().background(colors.groupedBackground)) {
                        Box(
                            Modifier.fillMaxSize()
                                .then(if (revealing) Modifier.preferredFrameRate(FrameRateCategory.High) else Modifier)
                                .graphicsLayer {
                                    val v = reveal.value
                                    if (v < 0.999f) {
                                        alpha = (v * 1.4f).coerceIn(0f, 1f)
                                        scaleX = 0.94f + 0.06f * v; scaleY = scaleX
                                        translationY = (1f - v) * lift
                                    }
                                },
                        ) { AppNav(startNoteId, startAutoFocus, openReminders) }
                    }
                }
            }
        }
    }

    /**
     * Ask for the panel's fastest refresh rate (120 Hz on a Galaxy S23) at the current resolution. On Android 15+ Compose
     * already votes for a high rate while animations run (Modifier.preferredFrameRate), so the system can still drop to a
     * lower rate when the screen is idle; older versions need the window to ask for the mode explicitly.
     */
    private fun requestHighRefreshRate() {
        if (Build.VERSION.SDK_INT >= 35) return
        runCatching {
            @Suppress("DEPRECATION")
            val d = (if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay) ?: return
            val cur = d.mode
            val best = d.supportedModes
                .filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
                .maxByOrNull { it.refreshRate } ?: return
            if (best.refreshRate > cur.refreshRate + 1f || window.attributes.preferredDisplayModeId != best.modeId) {
                window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
            }
        }
    }

    /** Android 12+: the splash icon zooms up and the splash fades, while the app content rises in underneath. */
    private fun installSplashExit() {
        if (Build.VERSION.SDK_INT < 31) return
        splashScreen.setOnExitAnimationListener { view ->
            val ease = PathInterpolator(0.32f, 0.72f, 0f, 1f)
            view.iconView?.animate()?.scaleX(1.35f)?.scaleY(1.35f)?.alpha(0f)?.setDuration(320)?.setInterpolator(ease)?.start()
            view.animate().alpha(0f).setStartDelay(40).setDuration(280).setInterpolator(ease)
                .withEndAction { view.remove() }.start()
            view.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); readIntent(intent) }

    private fun readIntent(i: Intent?) {
        startNoteId = i?.getStringExtra(EXTRA_NOTE_ID)
        startAutoFocus = i?.getBooleanExtra(EXTRA_AUTO_FOCUS, false) ?: false
        if (i?.getBooleanExtra(company.kunj.orangenotes.features.reminders.ReminderAlarms.EXTRA_OPEN_REMINDERS, false) == true) {
            openReminders++ // a new value each time, so the same request can open Reminders again
            i.removeExtra(company.kunj.orangenotes.features.reminders.ReminderAlarms.EXTRA_OPEN_REMINDERS)
        }
        NoteLauncher.postPendingAttachmentAction(startNoteId.orEmpty(), i?.getStringExtra(EXTRA_ATTACHMENT_ACTION))
        i?.removeExtra(EXTRA_ATTACHMENT_ACTION) // one-shot: do not replay after a configuration change
    }

    companion object {
        /** Open this note on launch (widgets, shortcuts, share target, quick note tile). */
        const val EXTRA_NOTE_ID = "company.kunj.orangenotes.NOTE_ID"
        const val EXTRA_AUTO_FOCUS = "company.kunj.orangenotes.AUTO_FOCUS"
        /** Optional: "photo" / "scan" — a capture to start in the opened note (see NoteLauncher.pendingAttachmentAction). */
        const val EXTRA_ATTACHMENT_ACTION = "company.kunj.orangenotes.ATTACHMENT_ACTION"
    }
}
