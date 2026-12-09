package app.focusgate.service

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.focusgate.Diagnostics
import app.focusgate.ui.FocusGateTheme
import app.focusgate.ui.GateScreen

/**
 * Hosts the gate as an overlay window (TYPE_APPLICATION_OVERLAY, the documented "Display over other apps" window),
 * so it covers the limited app at once without having to start an activity from the background.
 * All methods must be called on the main thread.
 */
class GateOverlay(
    private val context: Context,
    private val onBackToHome: (pkg: String) -> Unit,
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private var root: GateRoot? = null
    private var owner: OverlayLifecycleOwner? = null
    private var showingPkg: String? = null
    private var closing = false

    val isShowing: Boolean get() = root != null

    fun show(pkg: String, label: String, limitMs: Long) {
        if (showingPkg == pkg && !closing) return
        removeNow()

        val lifecycleOwner = OverlayLifecycleOwner().also { it.start() }
        val gateRoot = GateRoot(context) { onBackToHome(pkg) }.apply {
            isFocusable = true
            isFocusableInTouchMode = true
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            addView(
                ComposeView(context).apply {
                    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                    setContent {
                        FocusGateTheme {
                            GateScreen(label, pkg, limitMs) { onBackToHome(pkg) }
                        }
                    }
                },
            )
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // The window title is what accessibility services and the window switcher announce, so it is user-facing
            // text. (Find the window from adb with: dumpsys window windows | grep "time's up")
            title = context.getString(app.focusgate.R.string.gate_pane_title)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }

        windowManager.addView(gateRoot, params)
        gateRoot.requestFocus()
        root = gateRoot
        owner = lifecycleOwner
        showingPkg = pkg
        Diagnostics.log("GATE shown pkg=$pkg")
    }

    /** Removes the gate unless it is already closing after "Back to home". */
    fun hide() {
        if (closing) return
        if (root != null) Diagnostics.log("GATE hidden")
        removeNow()
    }

    /**
     * After "Back to home": keep the gate up until the launcher has had time to draw, then remove it, so the limited
     * app is never visible in between.
     */
    fun hideAfterHome(delayMs: Long) {
        if (root == null) return
        closing = true
        handler.postDelayed({
            Diagnostics.log("GATE removed after home")
            removeNow()
        }, delayMs)
    }

    private fun removeNow() {
        handler.removeCallbacksAndMessages(null)
        root?.let { runCatching { windowManager.removeViewImmediate(it) } }
        owner?.stop()
        root = null
        owner = null
        showingPkg = null
        closing = false
    }
}

/** Swallows Back so the only way out of the gate is its button (or the home gesture, which always works). */
private class GateRoot(context: Context, private val onBack: () -> Unit) : FrameLayout(context) {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) onBack()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}

/** Compose needs lifecycle, saved-state and view-model owners; an overlay window has no activity to supply them. */
private class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val viewModelStore = ViewModelStore()
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    fun start() {
        savedState.performAttach()
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun stop() {
        registry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}
