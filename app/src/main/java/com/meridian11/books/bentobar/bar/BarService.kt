package com.meridian11.books.bentobar.bar

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.meridian11.books.bentobar.data.ColorMode
import com.meridian11.books.bentobar.data.HiddenMode
import com.meridian11.books.bentobar.data.shows
import com.meridian11.books.bentobar.data.behindChevron
import com.meridian11.books.bentobar.data.moved
import com.meridian11.books.bentobar.data.ItemConfig
import com.meridian11.books.bentobar.data.Pill
import com.meridian11.books.bentobar.data.Position
import com.meridian11.books.bentobar.data.Section
import com.meridian11.books.bentobar.data.Store
import com.meridian11.books.bentobar.data.TextSize
import com.meridian11.books.bentobar.items.Caffeine
import com.meridian11.books.bentobar.items.Chips
import com.meridian11.books.bentobar.items.DisplaysItem
import com.meridian11.books.bentobar.items.Env
import com.meridian11.books.bentobar.items.Items
import com.meridian11.books.bentobar.items.MenuHost
import com.meridian11.books.bentobar.items.Ticker
import com.meridian11.books.bentobar.ui.MainActivity
import com.meridian11.books.bentobar.ui.MenuRoom
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * BentoBar's accessibility service. It reads only SystemUI's status bar window (layout and text
 * colour), draws BentoBar's items in overlay windows on top of it, and performs the global
 * actions of the Tools menu when asked. It doesn't observe keys, touches or other apps' windows.
 */
class BarService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private var bar: BarController? = null
    private var connected = false
    private var waitingUnlock = false
    private val unlockCheck: Runnable = object : Runnable {
        override fun run() {
            if (!connected || bar != null) return
            if (!startWhenUnlocked()) {
                // Keep retrying periodically while waiting for user unlock / storage so we never
                // give up after a fixed 10 s window if the user unlocks later.
                main.removeCallbacks(this)
                main.postDelayed(this, 2_000L)
            }
        }
    }
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_UNLOCKED) startWhenUnlocked()
            else main.postDelayed(unlockCheck, 250)
            scheduleUnlockChecks()
        }
    }

    override fun onServiceConnected() {
        try {
            active = this
            connected = true
            bar?.stop() // connected again without an unbind: the old strip's windows mustn't stay up
            bar = null
            if (!startWhenUnlocked()) {
                watchUnlock()
                scheduleUnlockChecks()
                Log.i(TAG, "service connected before unlock; waiting for user storage")
            }
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            Log.e(TAG, "onServiceConnected failed: ${t.javaClass.simpleName}", t)
            scheduleUnlockChecks()
        }
    }

    /**
     * Starts the bar once credential-encrypted storage is unlocked. During Direct Boot (the lock
     * screen right after a restart), touching SharedPreferences or no-backup storage would throw
     * and cause Android to mark the service crashed until toggled off and on again.
     */
    private fun startWhenUnlocked(): Boolean {
        if (!connected) return false
        if (bar != null) return true
        if (!Env.tryInit(this)) return false
        unwatchUnlock()
        main.removeCallbacks(unlockCheck)
        Env.service = this
        val next = BarController(this)
        try {
            next.start()
            bar = next
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            Log.w(TAG, "bar start deferred: ${t.javaClass.simpleName}", t)
            runCatching { next.stop() }
            if (Env.service === this) Env.service = null
            scheduleUnlockChecks()
            return false
        }
        runCatching { Chips.update(this) }
        runCatching { com.meridian11.books.bentobar.ui.Setup.refresh(this) }
        Log.i(TAG, "service connected")
        return true
    }

    private fun watchUnlock() {
        if (waitingUnlock) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_UNLOCKED)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        waitingUnlock = runCatching {
            registerReceiver(unlockReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        }.onFailure { Log.w(TAG, "unlock receiver registration failed: ${it.javaClass.simpleName}") }.isSuccess
    }

    private fun unwatchUnlock() {
        if (!waitingUnlock) return
        waitingUnlock = false
        runCatching { unregisterReceiver(unlockReceiver) }
    }

    private fun scheduleUnlockChecks() {
        main.removeCallbacks(unlockCheck)
        for (delay in longArrayOf(500L, 1_500L, 4_000L, 10_000L)) {
            main.postDelayed(unlockCheck, delay)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        try {
            val b = bar
            if (b != null) b.onEvent(event)
            else if (connected && Env.isUnlocked(this)) main.postDelayed(unlockCheck, 250)
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            Log.w(TAG, "accessibility event failed: ${t.javaClass.simpleName}")
        }
    }

    override fun onInterrupt() {}

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        runCatching { bar?.onConfigChanged() }
    }

    override fun onUnbind(intent: Intent?): Boolean { shutdown(); return super.onUnbind(intent) }
    override fun onDestroy() { shutdown(); super.onDestroy() }

    /**
     * Runs on unbind and again on destroy; a rebind makes a new controller in [onServiceConnected].
     * (UiAutomation, e.g. `uiautomator dump`, unbinds every accessibility service while it runs.)
     */
    private fun shutdown() {
        try {
            if (active === this) active = null
            connected = false
            unwatchUnlock()
            main.removeCallbacksAndMessages(null)
            val stopping = bar
            bar = null // first: whatever stop() does, it runs once per controller
            stopping?.stop()
            if (Env.service === this) Env.service = null
            if (Env.ready) {
                runCatching { Chips.update(this) }
                runCatching { com.meridian11.books.bentobar.ui.Setup.refresh(this) }
            }
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            Log.w(TAG, "shutdown failed: ${t.javaClass.simpleName}")
        }
    }

    fun wake() {
        val b = bar
        if (b != null) b.nudge() else if (connected) startWhenUnlocked()
    }

    fun controller(): BarController? = bar

    companion object {
        const val TAG = "BentoBar"
        @Volatile var active: BarService? = null
            private set
    }
}

/** Item types still shown while presenting (when active): a running timer, a meeting about to start. */
private val PRESENTING_TYPES = setOf("timer", "countdown", "event")

class BarController(private val service: AccessibilityService) {
    private val tag = BarService.TAG
    private val main = Handler(Looper.getMainLooper())
    private val scope = MainScope()
    private val wm = service.getSystemService(WindowManager::class.java)
    private val pm = service.getSystemService(PowerManager::class.java)
    private val km = service.getSystemService(KeyguardManager::class.java)
    private val io = Executors.newSingleThreadExecutor()
    /** [io] for screenshot results; one arriving after stop() shut it down is dropped, not thrown. */
    private val callbacks = java.util.concurrent.Executor { r -> runCatching { io.execute(r) } }
    private val density get() = service.resources.displayMetrics.density

    // Read by the strip's composition.
    private val expanded = object {
        private val state = mutableStateOf(false)
        var value: Boolean
            get() = state.value
            set(v) {
                state.value = v; Ticker.revealHidden = v || menuKey == "bentobar"; if (v) Ticker.refresh()
                // Out: a click anywhere else folds them away again (see [outsideClick]).
                strip.watchOutside(v)
            }
    }
    private val look = mutableStateOf(StripLook(Color.White, true, TextSize.DEFAULT, 10.dp, Pill.NONE))
    private val maxWidth = mutableIntStateOf(0)
    private val heightDp = mutableStateOf(36.dp)

    private val strip = Overlay(service, "BentoBar", onOutside = { outsideClick() }, onDetached = {
        if (started) main.post { scheduleWakeScans() }
    }).apply { params.width = 1; watchOutside(false) }

    /** A click outside the strip while hidden items are out folds them away, unless a menu is open (it closes itself). */
    private fun outsideClick() {
        if (menuKey != null || !expanded.value) return
        expanded.value = false; pinned = false
        if (Store.config.value.pinnedOpen) Store.update { it.copy(pinnedOpen = false) }
    }
    private var menu: MenuWindow? = null
    // Observable, so the strip's highlight can stay on the item whose popup is open (StripHost).
    private var menuKey: String? by mutableStateOf(null)
    /**
     * The popup a press on its own item just closed: that press's click, which reaches the strip after the
     * popup heard of the press, is spent (it would open the popup again). Only that one click, and only for a
     * moment: a second click turns the popup round while it is still folding away.
     */
    private var spentKey: String? = null
    private var spentAt = 0L
    /** A popup still folding away, and its key: clicked again meanwhile, it turns round. */
    private var leaving: MenuWindow? = null
    private var leavingKey: String? = null
    /** It is folding away so that something can run once it is off the screen (a screenshot): it doesn't turn round. */
    private var leavingThen = false
    private var snap: BarSnapshot? = null
    private var sampled: BarColors? = null
    private var overlayIds = emptySet<Int>()
    private var hovering = false
    private var pinned = false
    private var started = false
    /** Where each item was last drawn (window coordinates), for anchoring menus from tests. */
    val placed = HashMap<String, Rect>()

    private val scanNow = Runnable { scan() }
    private val quickCheck = Runnable { check(full = false) }
    /**
     * Status bar icons come and go without window changes. Every 2 s while shown, refresh just the
     * spacer node (one call) and read the whole bar again only if it moved, or every 30 s.
     */
    private val dm = service.getSystemService(DisplayManager::class.java)
    private var pollScheduled = false
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) { if (started) scheduleWakeScans() }
        override fun onDisplayRemoved(displayId: Int) { if (started) scheduleWakeScans() }
        override fun onDisplayChanged(displayId: Int) { if (started) scheduleWakeScans() }
    }
    private val poll = object : Runnable {
        override fun run() {
            pollScheduled = false
            if (!started || !pm.isInteractive) return // screen off: nothing to show; SCREEN_ON / USER_PRESENT / window events restart this
            if (strip.shown && !strip.stale) lightCheck()
            else check(full = snap == null || strip.stale || SystemClock.uptimeMillis() - lastFullScan > 10_000)
            pollScheduled = true
            main.postDelayed(this, if (strip.shown && !strip.stale) 2_000 else 3_000)
        }
    }

    private fun ensurePoll(delayMs: Long = 2_000L) {
        if (!started || pollScheduled) return
        pollScheduled = true
        main.postDelayed(poll, delayMs)
    }
    private var lastFullScan = 0L
    /** The app windows against the bar's lower edge and under the bar, as [check] last saw them. */
    private var neighbours = BarNeighbours()

    private fun lightCheck() {
        val s = snap ?: return scan()
        val node = s.spacerNode
        // A bar without the DesktopStatusBarSpacer node has nothing cheap to re-check: a full scan
        // (with clearCache) every 2 s is costly, so between full scans only the window list is read.
        if (node == null) return if (SystemClock.uptimeMillis() - lastFullScan > 10_000) scan() else check(full = false)
        if (SystemClock.uptimeMillis() - lastFullScan > 30_000 || !node.refresh()) return scan()
        // Against the spacer's own last bounds: with the spacer squeezed to nothing, the free area is
        // the widest gap instead, and comparing with that would run a full scan every time.
        val r = Rect().also { node.getBoundsInScreen(it) }
        if (r != s.spacer) scan()
    }
    private val expandOnHover = Runnable { if (hovering) expanded.value = true }
    private val collapse: Runnable = object : Runnable {
        override fun run() {
            // A slider held by a pointer that has wandered off the strip: its item stays where it is until it lets go.
            if (sliding) { main.postDelayed(this, 300); return }
            if (!hovering && menuKey == null && expanded.value) {
                Log.i(tag, "collapse (pinned=$pinned autoCollapse=${Store.config.value.autoCollapseSec}s)")
                expanded.value = false; pinned = false
                if (Store.config.value.pinnedOpen) Store.update { it.copy(pinnedOpen = false) }
            }
        }
    }
    /** A pointer holds an item's slider: between its first report and the one that says `done`. */
    private var sliding = false
    private val awakeExpiry = Runnable { Caffeine.check() }
    private val sample = Runnable { sampleColor() }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) {
                closeMenu(now = true)
                updateAwake()
                main.post(scanNow)
                return
            }
            updateAwake()
            scheduleWakeScans()
            // The chip's next change is timed on a clock that stops while the device sleeps: catch up.
            Chips.update(service)
        }
    }
    // A live wallpaper can report new colours every second: a quick cause, two readings.
    private val wallpaper = WallpaperManager.OnColorsChangedListener { _, _ -> readSoon(ColorWatch.Cause.QUICK, 300) }

    /**
     * Scans across the moments SystemUI takes to settle its desktop status bar after waking or
     * signing in, and makes sure [poll] is running even if the screen was already on before unlock.
     */
    private fun scheduleWakeScans() {
        main.removeCallbacks(scanNow)
        for (delay in longArrayOf(0L, 350L, 1_000L, 2_500L)) main.postDelayed(scanNow, delay)
        main.removeCallbacks(poll)
        pollScheduled = true
        main.postDelayed(poll, 2_000)
    }

    fun nudge() {
        if (!started) return
        ensurePoll()
        if (!strip.shown || strip.stale) {
            if (strip.shown) strip.hide()
            scheduleWakeScans()
        } else {
            scan()
        }
    }

    fun start() {
        started = true
        // Pinned open with ‹ before a restart: open again.
        Store.config.value.let { if (it.pinnedOpen && it.hiddenMode != HiddenMode.SHOW_ALL) { expanded.value = true; pinned = true } }
        service.registerReceiver(screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT)
        }, Context.RECEIVER_NOT_EXPORTED)
        runCatching { dm?.registerDisplayListener(displayListener, main) }
        runCatching { WallpaperManager.getInstance(service).addOnColorsChangedListener(wallpaper, main) }
        scope.launch { Store.config.collect { onConfig() } }
        scope.launch {
            Caffeine.until.collect { until ->
                updateAwake()
                main.removeCallbacks(awakeExpiry)
                if (until != 0L && until != Caffeine.FOREVER) main.postDelayed(awakeExpiry, (until - System.currentTimeMillis()).coerceAtLeast(0) + 200)
            }
        }
        scope.launch { DisplaysItem.keepingAwake.collect { updateAwake() } }
        scan()
        for (delay in longArrayOf(500L, 1_500L, 4_000L)) main.postDelayed(scanNow, delay)
        pollScheduled = true
        main.postDelayed(poll, 2_000)
    }

    fun stop() {
        if (!started) return // stopped already: the status and the ticker may be a newer controller's by now
        started = false
        pollScheduled = false
        BarLook.current.value = null
        BarStatus.current.value = BarStatus.STOPPED
        BarOverflow.ids.value = emptySet()
        runCatching { service.unregisterReceiver(screen) }
        runCatching { dm?.unregisterDisplayListener(displayListener) }
        runCatching { WallpaperManager.getInstance(service).removeOnColorsChangedListener(wallpaper) }
        closeMenu(now = true)
        hideTip()
        main.removeCallbacksAndMessages(null) // after closeMenu, which posts a collapse
        strip.destroy()
        if (screenLock.isHeld) screenLock.release()
        Ticker.stop("bar")
        scope.cancel()
        io.shutdown()
    }

    /** Window events, logged only where asked for: `adb shell setprop log.tag.BentoBarEvents DEBUG`. */
    private val EVENTS_TAG = "BentoBarEvents"

    fun onEvent(e: AccessibilityEvent) {
        if (tracing) trace("event windows id=${e.windowId} changes=0x${Integer.toHexString(e.windowChanges)} ours=${e.windowId in overlayIds}")
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                if (Log.isLoggable(EVENTS_TAG, Log.DEBUG)) Log.d(EVENTS_TAG, "windows changed id=${e.windowId} changes=0x${Integer.toHexString(e.windowChanges)} ours=${e.windowId in overlayIds}")
                if (e.windowId in overlayIds) return // our own windows resizing
                // If poll stopped while the screen was off and SCREEN_ON was missed, any window event revives it.
                if (pm.isInteractive) ensurePoll()
                // Only windows appearing, going or moving can hide or cover the bar; titles, focus
                // and stacking changes (every page load, every terminal command) can't.
                if (e.windowChanges and RELEVANT == 0) return
                // The status bar animates in and out: look again as the animation settles.
                main.removeCallbacks(quickCheck)
                for (delay in longArrayOf(100, 450, 900)) main.postDelayed(quickCheck, delay)
            }
        }
    }

    /** Rotation, density or resolution: a menu or tooltip placed for the old display would be off, so close them. */
    fun onConfigChanged() {
        closeMenu(now = true); hideTip()
        scheduleWakeScans(); readSoon(ColorWatch.Cause.SLOW, 500)
    }

    private var lastColor: ColorMode? = null

    private fun onConfig() {
        if (!started) return
        // Colour back to "Match the status bar": read the bar again (nothing else would until it changes).
        Store.config.value.color.let { if (it != lastColor) { if (it == ColorMode.AUTO && lastColor != null) readSoon(ColorWatch.Cause.QUICK, 100); lastColor = it } }
        // Switched to Show everything (or presenting) with hidden items out: nothing can fold them back.
        Store.config.value.let { if ((it.hiddenMode == HiddenMode.SHOW_ALL || it.presenting) && expanded.value) { expanded.value = false; pinned = false } }
        applyLook()
        if (Ticker.running) Ticker.refresh()
        scan()
        Chips.update(service)
    }

    // ---- where the status bar is -------------------------------------------------------------

    private fun scan() = check(full = true)

    /**
     * Where the status bar is and whether to show the strip. A cheap pass reads just the window list;
     * the status bar's node tree is read only when [full] or the bar window itself changed.
     */
    private fun check(full: Boolean) {
        if (!started) return
        try {
            checkNow(full)
        } catch (e: RuntimeException) {
            Log.w(tag, "status bar check failed: ${e.javaClass.simpleName}")
        }
    }

    private fun checkNow(full: Boolean) {
        val locked = km.isKeyguardLocked
        val interactive = pm.isInteractive
        val metrics = wm.currentWindowMetrics
        val screenW = metrics.bounds.width()
        val inset = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
        val maxH = (if (inset > 0) inset else (48 * density).toInt()) + 4
        val windows = if (!interactive || locked) emptyList() else runCatching { service.windows }.getOrDefault(emptyList())
        overlayIds = windows.filter { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }.map { it.id }.toSet()
        val barWindow = if (!interactive || locked) null else StatusBarScan.findWindow(windows, screenW, maxH)
        val barBounds = barWindow?.let { Rect().also { r -> it.getBoundsInScreen(r) } }
        val prev = snap
        val s = when {
            barWindow == null -> null
            !full && prev != null && prev.windowId == barWindow.id && prev.bar == barBounds -> prev
            else -> {
                lastFullScan = SystemClock.uptimeMillis()
                // Without content-change events the node cache can go stale: read the status bar fresh.
                service.clearCache()
                runCatching { StatusBarScan.scan(barWindow) }.onFailure { Log.w(tag, "scan failed", it) }.getOrNull()
                    // No node tree (SystemUI mid-change): the whole bar would cover its icons. Keep the last
                    // reading of this same bar (without its cached node); with none, stay hidden until a scan can read it.
                    ?.let { if (it.summary != StatusBarScan.NO_TREE) it else prev?.takeIf { p -> p.windowId == it.windowId && p.bar == it.bar }?.copy(spacerNode = null) }
            }
        }
        val newWindow = s?.windowId != snap?.windowId
        snap = s
        val maxGap = (32 * density).toInt()
        val tray = if (s == null) null else windows.firstOrNull { w ->
            val r = Rect().also { w.getBoundsInScreen(it) }
            PopupRules.isSystemTray(
                isSystemWindow = w.type == AccessibilityWindowInfo.TYPE_SYSTEM,
                windowId = w.id,
                barWindowId = s.windowId,
                top = r.top,
                bottom = r.bottom,
                barBottom = s.bar.bottom,
                barHeight = s.bar.height(),
                maxTopGapPx = maxGap,
                title = w.title?.toString(),
            )
        }
        openTrayOnRight = tray?.let { w -> Rect().also { w.getBoundsInScreen(it) }.centerX() > screenW / 2 }
        val cfg = Store.config.value
        // On tablets the shade and Quick Settings slide over the status bar; our overlay would sit
        // on top of them. Only a big system window counts: on the desktop bar the panels open as
        // popups below the bar, and small system UI near the top shouldn't blink BentoBar away.
        // The screenshot UI is a big, mostly see-through system window too ("Screenshot preview",
        // full screen while it animates), but it doesn't cover the bar: hiding for it made the strip
        // vanish for the seconds the preview shows.
        val cover = if (s == null) null else windows.firstOrNull { w ->
            val r = Rect().also { w.getBoundsInScreen(it) }
            w.type == AccessibilityWindowInfo.TYPE_SYSTEM && w.id != s.windowId && Rect.intersects(r, s.free) &&
                r.height() >= s.bar.height() * 4 && w.title?.contains("Screenshot", ignoreCase = true) != true
        }
        val covered = cover != null
        val show = s != null && !covered && cfg.enabled && interactive && !locked
        if (!show) BarStatus.current.value = when {
            !interactive || locked -> BarStatus.ASLEEP
            !cfg.enabled -> BarStatus.HIDDEN_BY_USER
            s == null -> BarStatus.NO_BAR
            else -> BarStatus.COVERED
        }
        // An app window settled against the bar's lower edge (maximized, or snapped to a side), or a
        // full-screen one lies under the bar: SystemUI then gives the bar a background of its own, or that
        // app's light or dark icons, and takes them away when the window leaves, without an event of the
        // bar's own. Only the windows' ids and bounds are looked at, from the list at hand.
        val moved = s != null && neighbours.next(s.bar.bottom, s.bar.width(),
            windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .map { w -> Rect().also { w.getBoundsInScreen(it) }.let { AppWindow(w.id, it.left, it.top, it.right, it.bottom) } })
            .let { (seen, moved) -> neighbours = seen; moved }
        if (show) {
            // If SystemUI recreated its status bar window (new windowId) or our overlay lost attachment,
            // re-add the strip window so it sits cleanly on top of the new status bar instead of behind it.
            if (strip.shown && ((newWindow && prev != null) || strip.stale)) {
                strip.hide()
            }
            place(s!!, screenW)
            // A new status bar window can look different (see readSoon for the other causes).
            if (newWindow) readSoon(ColorWatch.Cause.QUICK, 250)
            else if (moved) { watch.windows(SystemClock.uptimeMillis()); arm() }
        } else {
            if (strip.shown) Log.i(tag, "bar hidden (statusBar=${s != null} covered=${cover?.let { "${it.title} " + Rect().also { r -> it.getBoundsInScreen(r) }.toShortString() }} " +
                "enabled=${cfg.enabled} interactive=${pm.isInteractive} locked=${km.isKeyguardLocked})")
            closeMenu(now = true)
            hideTip()
            cancelDrag() // the strip's window goes, and with it the release that would end a drag
            strip.hide()
            // Readings still to come were for a strip that is gone: its return asks again.
            watch.clear(); main.removeCallbacks(sample)
            updateAwake()
            Ticker.stop("bar")
        }
    }

    /** adb `debug trace on|off`: logs every move and resize with its cause, to chase jitter. */
    private var tracing = false
    private var lastPlace = ""
    private fun trace(what: String) { if (tracing) Log.i(tag, "trace ${SystemClock.uptimeMillis() % 100_000} $what") }

    private fun place(s: BarSnapshot, screenW: Int) {
        val cfg = Store.config.value
        val gap = (6 * density).toInt()
        val p = strip.params
        p.height = s.bar.height()
        p.y = s.bar.top
        // Without a pill the strip's ends are only room for the highlight's round ends: the window reaches that much
        // further out, into the gap, so the items stay 6 dp from the free area's edges as they always were.
        val ends = (STRIP_PILL_PADDING.value * density).toInt()
        val out = if (cfg.pill == Pill.NONE) ends else 0
        when (cfg.position) {
            Position.RIGHT -> { p.gravity = Gravity.TOP or Gravity.RIGHT; p.x = screenW - s.free.right + gap - out }
            Position.LEFT -> { p.gravity = Gravity.TOP or Gravity.LEFT; p.x = s.free.left + gap - out }
            Position.CENTER -> { p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; p.x = s.free.centerX() - screenW / 2 }
        }
        // The whole strip fits the free area: items, the pill's own padding and (decided by the strip,
        // from what fits) room for ‹.
        val pillPad = if (cfg.pill == Pill.NONE) 0 else 2 * ends
        maxWidth.intValue = (s.free.width() - 2 * gap - pillPad).coerceAtLeast(0)
        heightDp.value = (s.bar.height() / density).dp
        val where = "free=${s.free.toShortString()} x=${p.x} maxW=${maxWidth.intValue} [${s.summary}]"
        if (where != lastPlace) { trace("place $where"); lastPlace = where }
        BarStatus.current.value = if (maxWidth.intValue == 0) BarStatus.NO_ROOM else BarStatus.SHOWN
        if (!strip.shown) {
            stripEmpty = false // a new window starts visible; its first measure says whether it has content
            strip.show { StripHost() }
            // Android refused the window (the service is going): nothing is on screen, so nothing may run or go online.
            // The next look at the bar tries again.
            if (!strip.shown) { BarStatus.current.value = BarStatus.STOPPED; return }
            updateAwake()
            // Back on screen (after a full-screen app, the lock screen, a covering panel): the bar may
            // look different now, or only in a while (after an unlock it kept the lock screen's look for
            // seconds), and a reading owed while hidden is taken here.
            readSoon(ColorWatch.Cause.SLOW, 250)
            Ticker.start("bar")
            Log.i(tag, "bar shown: bar=${s.bar.toShortString()} free=${s.free.toShortString()} [${s.summary}]")
        } else strip.relayout()
    }

    // ---- colour ------------------------------------------------------------------------------

    /**
     * Asks for colour readings after something that can change the bar's look. A reading is a
     * screenshot of SystemUI's status bar WINDOW only (its own surface, no app content), read at the
     * clock ([BarPixels]). On some devices that surface is glyphs on transparent; on others it's opaque
     * while an app is maximized (white glyphs on black) and see-through over the wallpaper otherwise.
     *
     * The bar gives no sign when it changes, and it changes late, so one cause is followed by a few
     * readings spread over the time the bar may take ([ColorWatch]): two within a second and a half
     * after a change of windows or of the wallpaper, six over ten seconds when the strip comes back on
     * screen or the theme or the display changed. Causes that keep coming are held to a budget there.
     *
     * Readings are taken only while the strip is on screen; a cause while it's hidden waits until the
     * strip shows ([place] asks then). The causes are the moments the bar can change: a new status bar
     * window, the strip coming back on screen, a window settling against the bar's lower edge or under
     * it, or leaving ([check]), a theme, display or wallpaper change, and switching back to "Match the
     * status bar". Never on a timer: an accessibility service taking screenshots every 30 s looks like
     * screen capture to Android's threat detection.
     */
    private fun readSoon(cause: ColorWatch.Cause, firstMs: Long) {
        if (!started || !strip.shown) return
        // Not while the strip has nothing to draw: the reading waits until it has ([ColorWatch.pause]).
        if (stripEmpty) return watch.owe(cause)
        watch.cause(cause, SystemClock.uptimeMillis(), firstMs)
        arm()
    }

    /** Times the next reading [watch] has to come, if any. */
    private fun arm() {
        main.removeCallbacks(sample)
        watch.due(SystemClock.uptimeMillis())?.let { main.postDelayed(sample, it) }
    }

    private val watch = ColorWatch()

    private fun sampleColor() {
        if (!started || !strip.shown || !pm.isInteractive) return watch.clear()
        if (stripEmpty) return watch.pause()
        val s = snap
        if (s == null || Store.config.value.color != ColorMode.AUTO) { watch.clear(); return applyLook() }
        watch.taken(SystemClock.uptimeMillis())
        service.takeScreenshotOfWindow(s.windowId, callbacks, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(r: AccessibilityService.ScreenshotResult) {
                val c = runCatching { barColors(r, s) }.getOrNull()
                // A result can arrive after stop(): it mustn't paint a strip that's gone.
                main.post { if (started) onSample(c) }
            }
            override fun onFailure(code: Int) {
                main.post { if (started) { Log.i(tag, "status bar colour sample failed ($code)"); onSample(null) } }
            }
        })
    }

    /**
     * A reading, or null for none (the screenshot failed, or the bar was caught fading and had nothing
     * opaque to read). No reading keeps the colours the strip has; after three in a row the strip uses
     * the theme and wallpaper hints rather than a reading of how the bar looked before. [watch] says
     * whether another reading follows.
     */
    private fun onSample(c: BarColors?) {
        val result = ColorWatch.result(sampled, c)
        if (result == ColorWatch.Result.CHANGED) { sampled = c; applyLook() }
        // The strip left the screen while the screenshot was on its way: its return asks again.
        if (!strip.shown) return
        if (watch.read(SystemClock.uptimeMillis(), result)) {
            Log.i(tag, "no status bar colour reading, using theme and wallpaper hints"); sampled = null; applyLook()
        }
        arm()
        // Every reading is logged: a strip in the wrong colour can then be traced in a device's log.
        Log.i(tag, "read ${c?.let { "text=${it.text?.let(::hex)} bg=${it.background?.let(::hex)}" } ?: "nothing"} (${result.name.lowercase()}), " +
            (watch.due(SystemClock.uptimeMillis())?.let { "next in $it ms" } ?: "no more"))
    }

    /** The pixels around the clock (the whole bar when no clock was found), as [BarPixels] reads them. */
    private fun barColors(r: AccessibilityService.ScreenshotResult, s: BarSnapshot): BarColors? {
        val hb = r.hardwareBuffer
        val bmp = try {
            Bitmap.wrapHardwareBuffer(hb, r.colorSpace)?.let { wrapped -> wrapped.copy(Bitmap.Config.ARGB_8888, false).also { wrapped.recycle() } }
        } finally { hb.close() }
        bmp ?: return null
        try {
            val area = Rect(s.clock ?: s.bar).apply { offset(-s.bar.left, -s.bar.top) }
            // A clock box outside the picture (the bar changed size since the scan): read all of it.
            if (!area.intersect(0, 0, bmp.width, bmp.height)) area.set(0, 0, bmp.width, bmp.height)
            val px = IntArray(area.width() * area.height())
            bmp.getPixels(px, 0, area.width(), area.left, area.top, area.width(), area.height())
            return BarPixels.colors(px, area.width())
        } finally { bmp.recycle() }
    }

    /** No sample: a dark system theme means a dark bar on Googlebooks; otherwise the wallpaper decides. */
    private fun fallbackText(): Color {
        val night = (service.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        if (night) return Color.White
        val hints = runCatching { WallpaperManager.getInstance(service).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.colorHints }.getOrNull() ?: 0
        return if (hints and android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0) Contrast.DARK_TEXT else Color.White
    }

    private fun applyLook() {
        val cfg = Store.config.value
        val bg = if (cfg.color == ColorMode.AUTO) sampled?.background else null
        val text = when (cfg.color) {
            ColorMode.LIGHT -> Color.White
            ColorMode.DARK -> Contrast.DARK_TEXT
            ColorMode.AUTO -> sampled?.text ?: bg?.let { Contrast.readableOn(it) } ?: fallbackText()
        }
        val live = Contrast.resolve(text, bg)
        BarLook.current.value = live
        look.value = StripLook(live.fg, live.barDark, cfg.textSize, cfg.spacing.dp, cfg.pill, live.background)
        Log.i(tag, "look fg=${hex(live.fg)} bg=${bg?.let { hex(it) } ?: "transparent"} dark=${live.barDark} " +
            "contrast=${"%.1f".format(java.util.Locale.ROOT, Contrast.ratio(live.fg, live.background))}")
    }

    private fun hex(c: Color) = "#%06X".format(java.util.Locale.ROOT, c.toArgb() and 0xFFFFFF)

    // ---- the strip ---------------------------------------------------------------------------

    fun hiddenItems(): List<ItemConfig> {
        val states = Ticker.states.value
        return Store.config.value.behindChevron { states[it.id]?.active == true }
    }

    @Composable
    private fun StripHost() {
        val cfg by Store.config.collectAsState()
        val states by Ticker.states.collectAsState()
        val entries = { list: List<ItemConfig> ->
            list.map { StripEntry(it, states[it.id] ?: Ticker.placeholder(it)) }
                .filter { (item, s) -> item.type == "spacer" || s.icon != null || !s.text.isNullOrEmpty() || s.image != null || s.dayNumber != null || s.slider != null || s.route != null }
        }
        // Presenting (screen sharing): only what matters on stage, whatever its section.
        // While dragging, the bar shows the order the item would land in.
        val items = dragPreview.value?.let { (id, at) -> cfg.items.moved(id, Section.SHOWN, at) } ?: cfg.items
        val visible = (if (cfg.presenting) items.filter { it.section != Section.OFF && it.type in PRESENTING_TYPES && states[it.id]?.active == true }
        else items.filter { cfg.shows(it, states[it.id]?.active == true) })
            // Next meeting stays at the far left: its text changes width most, and there it moves nothing else.
            .sortedBy { if (it.type == Store.PINNED_LEFT) 0 else 1 }
        // Behind ‹ (click or hover modes): hidden items not out on their own. Show everything: none.
        val hidden = if (cfg.presenting) emptyList() else cfg.behindChevron { states[it.id]?.active == true }
        val overflow by BarOverflow.ids.collectAsState()
        // Without the ‹ button there's no way to fold hidden items back, so they stay folded.
        val open = expanded.value && cfg.hiddenMode != HiddenMode.SHOW_ALL && !cfg.presenting
        MeasuredStrip(bias = when (cfg.position) { Position.RIGHT -> 1f; Position.CENTER -> 0f; Position.LEFT -> -1f },
            onWidth = { w -> if (w != strip.params.width || (w <= 0) != stripEmpty) main.post { applyWidth(w) } }) {
            Strip(
                visible = entries(visible),
                revealed = if (open) entries(hidden) else emptyList(),
                // Items that don't fit are offered in the ‹ menu, so ‹ shows for them too.
                showChevron = cfg.presenting || overflow.isNotEmpty() || hidden.isNotEmpty(),
                chevronAlways = cfg.presenting || hidden.isNotEmpty(),
                chevronReservePx = (30 * density).toInt(),
                expanded = open,
                chevronOnLeft = cfg.position != Position.LEFT,
                look = look.value,
                maxWidthPx = maxWidth.intValue,
                heightDp = heightDp.value,
                events = events,
                onOverflow = { ids -> main.post { if (BarOverflow.ids.value != ids) { BarOverflow.ids.value = ids; main.post(scanNow) } } },
                // The item a popup belongs to: "item:<id>" and "ctx:<id>" (its right-click menu) are the item's, "bentobar" is ‹'s.
                open = menuKey?.let { if (it == "bentobar") "chevron" else it.substringAfter(':', "").ifEmpty { null } },
            )
        }
    }

    /** Sizes the strip window to its content (an exact width, never WRAP_CONTENT). */
    /**
     * Nothing to draw (every item off, or only rule items that don't apply now): the strip's window
     * is made invisible rather than left up empty and a pixel wide, which is what Android's threat
     * detection looks for ("imperceptible content" from an accessibility service). Its content keeps
     * being measured, so it shows again as soon as there's something to draw.
     */
    private var stripEmpty = false

    private fun applyWidth(w: Int) {
        val empty = w <= 0
        if (empty != stripEmpty) {
            stripEmpty = empty; strip.setContentVisible(!empty); trace("strip ${if (empty) "empty" else "has content"}"); updateAwake()
            // Nothing to draw: no readings; something again: the readings owed meanwhile, or two quick ones.
            if (started && strip.shown) {
                if (empty) watch.pause() else watch.resume(SystemClock.uptimeMillis(), 250)
                arm()
            }
        }
        val width = w.coerceAtLeast(1)
        if (strip.params.width == width) return
        trace("width ${strip.params.width} -> $width")
        strip.params.width = width
        strip.relayout()
    }

    private var dragFrom: Pair<String, Rect>? = null
    private var dragCenters: Map<String, Float> = emptyMap()
    /** While an item is dragged: its id and the index it would land at, for the strip's live order. */
    private val dragPreview = mutableStateOf<Pair<String, Int>?>(null)

    /** Ends a drag without moving anything: the order drawn is the saved one again. */
    private fun cancelDrag() { dragPreview.value = null; dragFrom = null; dragCenters = emptyMap() }

    private val events = object : StripEvents {
        override fun placed(id: String, at: Rect) { placed[id] = at }

        override fun click(item: ItemConfig, at: Rect) {
            placed[item.id] = at
            // A click ends the hover's tooltip, whatever it does next (a screenshot must not catch it).
            hideTip()
            val type = Items.of(item.type) ?: return
            if (type.onClick(item)) { Ticker.refresh(); return }
            if (type.menu == null) return
            toggleMenu("item:${item.id}", at, type.menuWidthDp) { host -> ItemMenu(item.id, host) }
        }

        override fun context(item: ItemConfig, at: Rect) {
            placed[item.id] = at
            toggleMenu("ctx:${item.id}", at, 280) { host ->
                ItemContextMenu(item.id, host) {
                    val type = Items.of(item.type)
                    if (type?.menu != null) { closeMenu(dissolve = true); toggleMenu("item:${item.id}", at, type.menuWidthDp) { h -> ItemMenu(item.id, h) } }
                }
            }
        }

        override fun scroll(item: ItemConfig, steps: Int) {
            Items.of(item.type)?.onScroll(item, steps)
            Ticker.refresh()
        }

        /** The slider in the bar: the item sets what it stands for, and only that item is drawn again (no sampler runs for a drag). */
        override fun slide(item: ItemConfig, level: Float, done: Boolean) {
            sliding = !done
            hideTip()
            Items.of(item.type)?.onSlide(item, level, done)
            Ticker.refresh(item)
        }

        override fun chevron(at: Rect) {
            // While presenting, or with nothing behind it (show everything, or ‹ only for items that
            // don't fit), ‹ opens the menu.
            Store.config.value.let { if (it.presenting || it.hiddenMode == HiddenMode.SHOW_ALL || (!expanded.value && hiddenItems().isEmpty())) return chevronContext(at) }
            val next = !expanded.value
            expanded.value = next
            pinned = next
            if (Store.config.value.pinnedOpen != next) Store.update { it.copy(pinnedOpen = next) }
            main.removeCallbacks(collapse)
            val secs = Store.config.value.autoCollapseSec
            if (next && secs > 0) main.postDelayed(collapse, secs * 1000L)
            if (next) snap?.let { dismissSystemTray(it) }
        }

        override fun chevronContext(at: Rect) = barMenu(at, everything = false)

        /**
         * A drag in the bar. While it moves, the strip previews the new order ([dragPreview]), so
         * the other items slide aside; on release that order is saved. The landing place is judged
         * against where the items were when the drag began (a snapshot), not their moving slots,
         * so it can't flip back and forth at a boundary. Only items in the bar move this way;
         * ones out on their own or revealed from ‹ keep their section.
         */
        override fun drag(item: ItemConfig, dx: Float, done: Boolean) {
            hideTip()
            if (dragFrom?.first != item.id) {
                val r = placed[item.id]
                dragFrom = r?.let { item.id to Rect(it) }
                dragCenters = placed.filterKeys { it != item.id }.mapValues { it.value.exactCenterX() }
            }
            val from = dragFrom?.second
            val cfg = Store.config.value
            val index = if (item.section != Section.SHOWN || from == null) null else {
                val center = from.exactCenterX() + dx
                val overflow = BarOverflow.ids.value
                val others = cfg.items.filter { it.section == Section.SHOWN && it.id != item.id }
                val drawn = others.filter { it.id !in overflow && dragCenters.containsKey(it.id) }
                val after = drawn.firstOrNull { dragCenters.getValue(it.id) > center }
                if (after == null) others.size else others.indexOfFirst { it.id == after.id }
            }
            if (!done) {
                if (index != null && dragPreview.value != (item.id to index)) dragPreview.value = item.id to index
                return
            }
            trace("drag ${item.type} dx=${dx.toInt()} -> index $index")
            if (index != null) Store.move(item.id, Section.SHOWN, index)
            cancelDrag()
        }

        override fun gapClick(key: String) {
            val at = placed[key] ?: return
            if (key == "chevron") { chevron(at); return }
            click(Store.config.value.items.firstOrNull { it.id == key } ?: return, at)
        }

        override fun wheel(up: Boolean) {
            val cfg = Store.config.value
            if (cfg.presenting || cfg.hiddenMode == HiddenMode.SHOW_ALL || hiddenItems().isEmpty()) return
            if (up != expanded.value) { expanded.value = up; pinned = false }
        }

        override fun itemHover(item: ItemConfig, at: Rect, inside: Boolean) {
            main.removeCallbacks(showTip)
            // "Switch popups on hover": with a popup open, the item pointed at opens its own, as in a menu bar.
            val type = Items.of(item.type)
            if (inside && !sliding && type != null &&
                PopupRules.hoverOpens(menuKey, item.id, hasPopup = type.menu != null, on = Store.config.value.hoverSwitchesPopups)) {
                placed[item.id] = at
                toggleMenu("item:${item.id}", at, type.menuWidthDp) { host -> ItemMenu(item.id, host) }
                return
            }
            if (inside && menu == null && !sliding) { tipFor = item to Rect(at); main.postDelayed(showTip, 600) } else hideTip()
        }

        override fun hover(inside: Boolean) {
            trace("hover $inside")
            hovering = inside
            main.removeCallbacks(expandOnHover); main.removeCallbacks(collapse)
            if (inside) {
                if (Store.config.value.hiddenMode == HiddenMode.HOVER && !expanded.value && hiddenItems().isNotEmpty()) main.postDelayed(expandOnHover, 350)
            } else if (!pinned) main.postDelayed(collapse, 900)
            else {
                val secs = Store.config.value.autoCollapseSec
                if (secs > 0) main.postDelayed(collapse, secs * 1000L)
            }
        }
    }

    private fun barMenu(at: Rect, everything: Boolean) = toggleMenu("bentobar", at, 290) { host ->
        BentoBarMenu(host, openItem = { item ->
            val type = Items.of(item.type)
            closeMenu(dissolve = true)
            // From the list of every item, an item's menu opens under the item itself.
            val anchor = placed[item.id]?.takeIf { everything } ?: at
            if (type != null && type.onClick(item)) Ticker.refresh()
            else if (type?.menu != null) toggleMenu("item:${item.id}", anchor, type.menuWidthDp) { h -> ItemMenu(item.id, h) }
        }, hideBar = { Store.update { it.copy(enabled = false) } }, everything = everything)
    }

    /**
     * The "BentoBar menu" entry (a keyboard shortcut the user binds in the system's shortcut
     * settings): BentoBar's menu listing every item, focused for arrows and Enter. Again closes it.
     * False when the strip isn't showing.
     */
    fun openBarMenu(): Boolean {
        if (!started || !strip.shown) return false
        // Under the strip's end next to the system icons (its start when the strip is on the left).
        val w = strip.params.width
        val h = strip.params.height
        val at = if (Store.config.value.position == Position.LEFT) Rect(0, 0, 1, h) else Rect(w - 1, 0, w, h)
        barMenu(at, everything = true)
        return true
    }

    // ---- menus -------------------------------------------------------------------------------

    private val host = object : MenuHost {
        override fun close() = closeMenu()
        override fun openItemSettings(id: String) { closeMenu(); MainActivity.open(service, id.ifEmpty { null }) }
        // Once the popup is gone from the screen (a screenshot must not show it): a frame after its window is removed.
        override fun afterClose(action: () -> Unit) { closeMenu(then = { main.postDelayed(action, 50) }) }
    }

    /**
     * Opens the popup [key] below [anchor] (strip window coordinates), or closes it if it's open. A popup
     * open for another item dissolves while this one unfolds; one still folding away turns round.
     */
    fun toggleMenu(key: String, anchor: Rect, widthDp: Int, content: @Composable (MenuHost) -> Unit) {
        val now = SystemClock.uptimeMillis()
        hideTip()
        if (menuKey == key) { closeMenu(); return }
        if (spentKey == key) { spentKey = null; if (now - spentAt < 1000) return }
        spentKey = null
        val s = snap ?: return
        val back = leaving
        if (menu == null && !leavingThen && leavingKey == key && back != null && back.reopen()) {
            leaving = null; leavingKey = null
            menu = back; menuKey = key
            focusMenu(key)
            dismissSystemTray(s)
            return
        }
        closeMenu(dissolve = true) // resets the sampling demand, so the new popup's is set after it
        val loc = strip.locationOnScreen()
        val a = Rect(anchor).apply { offset(loc[0], loc[1]) }
        val bounds = wm.currentWindowMetrics.bounds
        val w = (widthDp * density).toInt()
        val side = (MenuRoom.side.value * density).toInt()
        // Under an item in the right half the card's right edge lines up with the item's, in the left half its left edge.
        val left = if (a.centerX() > bounds.width() / 2) a.right - w else a.left
        val x = left.coerceIn(side, (bounds.width() - w - side).coerceAtLeast(side))
        val y = s.bar.bottom + (MenuRoom.top.value * density).toInt()
        val maxH = ((bounds.height() - s.bar.bottom) / density - 170).toInt().coerceAtLeast(200)
        val o = MenuWindow(service, "BentoBar menu", onOutside = { outside(it) }, onEscape = { closeMenu() })
        if (!o.show(x, y, w, shadow = { MenuShadow(widthDp.dp, o.glass) }) { MenuSurface(widthDp.dp, maxH.dp, o.glass) { content(host) } }) return
        menu = o
        menuKey = key
        focusMenu(key)
        dismissSystemTray(s)
    }

    @Volatile private var openTrayOnRight: Boolean? = null

    /**
     * Closes an open system tray (Quick Settings, Notifications, or a status-bar panel) immediately on [io] when a
     * BentoBar popup opens. Uses the status bar's cached toggle chip from [BarSnapshot] with zero timer delay when
     * [openTrayOnRight] is already known from [checkNow], or checks the current window list immediately on [io].
     */
    private fun dismissSystemTray(s: BarSnapshot) {
        val knownSide = openTrayOnRight
        openTrayOnRight = null
        val maxGap = (32 * density).toInt()
        val screenCenterX = wm.currentWindowMetrics.bounds.width() / 2
        if (knownSide != null) {
            val cached = if (knownSide) s.rightToggle else s.leftToggle
            val clicked = cached != null && runCatching { cached.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
            if (!clicked) {
                callbacks.execute {
                    if (!started) return@execute
                    val windows = runCatching { service.windows }.getOrDefault(emptyList())
                    clickBarToggle(windows, s, knownSide, screenCenterX)
                    runCatching { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) }
                }
            }
            return
        }
        callbacks.execute {
            if (!started) return@execute
            val windows = runCatching { service.windows }.getOrDefault(emptyList())
            val tray = windows.firstOrNull { w ->
                val r = Rect().also { w.getBoundsInScreen(it) }
                PopupRules.isSystemTray(
                    isSystemWindow = w.type == AccessibilityWindowInfo.TYPE_SYSTEM,
                    windowId = w.id,
                    barWindowId = s.windowId,
                    top = r.top,
                    bottom = r.bottom,
                    barBottom = s.bar.bottom,
                    barHeight = s.bar.height(),
                    maxTopGapPx = maxGap,
                    title = w.title?.toString(),
                )
            } ?: return@execute
            val trayBounds = Rect().also { tray.getBoundsInScreen(it) }
            val trayOnRight = trayBounds.centerX() > screenCenterX
            val cached = if (trayOnRight) s.rightToggle else s.leftToggle
            val clicked = cached != null && runCatching { cached.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
            if (!clicked) clickBarToggle(windows, s, trayOnRight, screenCenterX)
            runCatching { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) }
        }
    }

    private fun clickBarToggle(
        windows: List<AccessibilityWindowInfo>,
        s: BarSnapshot,
        trayOnRight: Boolean,
        screenCenterX: Int,
    ) {
        val barWin = windows.firstOrNull { it.id == s.windowId } ?: return
        val root = runCatching {
            barWin.getRoot(
                AccessibilityNodeInfo.FLAG_PREFETCH_DESCENDANTS_DEPTH_FIRST or
                    AccessibilityNodeInfo.FLAG_PREFETCH_UNINTERRUPTIBLE,
            )
        }.getOrNull() ?: return
        val nodes = ArrayList<AccessibilityNodeInfo>()
        val candidates = ArrayList<PopupRules.BarToggleCandidate>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0
        while (stack.isNotEmpty() && visited < 200) {
            val n = stack.removeLast()
            visited++
            val r = Rect().also { n.getBoundsInScreen(it) }
            if (n.isClickable && r.width() in 1 until s.bar.width() * 6 / 10 && r.height() > 0) {
                val idx = nodes.size
                nodes += n
                candidates += PopupRules.BarToggleCandidate(
                    index = idx,
                    left = r.left,
                    right = r.right,
                    active = n.isSelected || n.isChecked,
                )
            }
            for (i in n.childCount - 1 downTo 0) n.getChild(i)?.let { stack.add(it) }
        }
        val chosenIdx = PopupRules.pickBarToggle(candidates, trayOnRight, screenCenterX) ?: return
        runCatching { nodes[chosenIdx].performAction(AccessibilityNodeInfo.ACTION_CLICK) }
    }

    /**
     * A press outside the open popup. On the popup's own item it folds the popup away and that press's click is
     * spent; on another item the popup dissolves, and the click opens that item's popup as it unfolds; anywhere
     * else it folds. (A press on another app's window comes without coordinates: it is "anywhere else".)
     */
    private fun outside(ev: MotionEvent) {
        val key = menuKey ?: return
        val loc = strip.locationOnScreen()
        val x = ev.rawX - loc[0]
        val y = ev.rawY - loc[1]
        val onStrip = (ev.rawX != 0f || ev.rawY != 0f) && strip.shown &&
            x >= 0 && x < strip.params.width && y >= 0 && y < (snap?.bar?.height() ?: 0)
        // The same rule as the highlight's: a press in a gap belongs to the item on its side of the gap's middle.
        val hit = if (onStrip) StripHighlight.target(x, placed.map { (k, r) -> Span(k, r.left.toFloat(), r.right.toFloat()) }.sortedBy { it.left }, null)
            else null
        val own = if (key == "bentobar") "chevron" else key.substringAfter(':')
        when (hit) {
            null -> closeMenu()
            own -> { spentKey = key; spentAt = SystemClock.uptimeMillis(); closeMenu() }
            else -> closeMenu(dissolve = true)
        }
    }

    private fun focusMenu(key: String) {
        Ticker.focusItem = key.removePrefix("item:").takeIf { key.startsWith("item:") }
        Ticker.revealHidden = expanded.value || key == "bentobar"
        Ticker.start("menu")
    }

    // ---- tooltips ----------------------------------------------------------------------------

    private var tip: Overlay? = null
    private var tipFor: Pair<ItemConfig, Rect>? = null
    private val showTip = Runnable { tipFor?.let { (item, at) -> showTooltip(item, at) } }

    /**
     * The item's name below it, after a short hover: icon-only items otherwise give a mouse user
     * nothing to go on. An item whose state has a tooltip of its own (a track's whole title and
     * artist, which flight this is) shows that instead. A no-touch window, so it never takes a click.
     */
    private fun showTooltip(item: ItemConfig, anchor: Rect) {
        hideTip()
        val s = snap ?: return
        if (menu != null || !strip.shown) return
        val label = Ticker.states.value[item.id]?.tooltip?.takeIf { it.isNotBlank() } ?: Items.of(item.type)?.title ?: return
        val loc = strip.locationOnScreen()
        val a = Rect(anchor).apply { offset(loc[0], loc[1]) }
        val paint = android.text.TextPaint().apply { textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 13f, service.resources.displayMetrics) }
        // A long tip ends in an ellipsis: the window is never wider than this.
        val w = ((paint.measureText(label) + 2 * 10 * density).toInt() + 2).coerceAtMost((TOOLTIP_MAX_DP * density).toInt())
        val bounds = wm.currentWindowMetrics.bounds
        val o = Overlay(service, "BentoBar tooltip", touchable = false)
        o.params.gravity = Gravity.TOP or Gravity.LEFT
        o.params.width = w // exact, as for menus
        o.params.height = (28 * density).toInt()
        o.params.x = (a.centerX() - w / 2).coerceIn(0, (bounds.width() - w).coerceAtLeast(0))
        o.params.y = s.bar.bottom + (4 * density).toInt()
        tip = o
        o.show { Tooltip(label) }
    }

    private fun hideTip() {
        main.removeCallbacks(showTip)
        tip?.destroy(); tip = null
    }

    /**
     * Closes the open popup: it folds back into its item ([dissolve]: it dissolves in place, left for
     * another), or goes at once ([now]: the service stopping, the screen going off, the display
     * changing). [then] runs once it is off the screen.
     */
    fun closeMenu(now: Boolean = false, dissolve: Boolean = false, then: (() -> Unit)? = null) {
        val o = menu
        if (o == null) {
            if (now) { leaving?.close(now = true); leaving = null; leavingKey = null; leavingThen = false }
            then?.invoke()
            return
        }
        menu = null
        // An earlier one still leaving goes at once: only one popup is ever folding away.
        leaving?.close(now = true)
        leaving = o; leavingKey = menuKey; leavingThen = then != null
        menuKey = null
        o.close(dissolve = dissolve, now = now) {
            if (leaving === o) { leaving = null; leavingKey = null; leavingThen = false }
            then?.invoke()
        }
        Ticker.focusItem = null
        Ticker.revealHidden = expanded.value
        Ticker.stop("menu")
        if (!hovering && !pinned) { main.removeCallbacks(collapse); main.postDelayed(collapse, 600) }
    }

    // ---- keep awake --------------------------------------------------------------------------

    /**
     * Keep awake holds the screen on through the strip's own window (FLAG_KEEP_SCREEN_ON on a
     * window that's visible), not a window of its own. It used to be a separate 1×1 see-through
     * overlay: Play Protect's live threat detection flags an accessibility service that keeps
     * "imperceptible content" on screen ("App displays over other apps"). The catch: while the strip
     * is hidden (a full-screen app, the screen locked), keep awake waits; full-screen video players
     * keep the screen on themselves.
     */
    private fun updateAwake() {
        val on = Caffeine.active() || DisplaysItem.keepingAwake.value
        val f = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        val flags = if (on) strip.params.flags or f else strip.params.flags and f.inv()
        if (flags != strip.params.flags) {
            strip.params.flags = flags
            strip.relayout()
            Log.i(tag, if (on) "keep awake on" else "keep awake off")
        }
        // While the strip is hidden (a full-screen app, BentoBar hidden from its tile) or has nothing
        // to draw, no visible window of ours carries the flag: a screen wake lock holds it instead,
        // with no window. Released when the strip is back, keep awake ends, the screen goes off (the
        // power key or the lid) or the lock screen is up.
        val lock = on && (!strip.shown || stripEmpty) && pm.isInteractive && !km.isKeyguardLocked
        if (lock && !screenLock.isHeld) { screenLock.acquire(); Log.i(tag, "keep awake: wake lock while the bar is hidden") }
        else if (!lock && screenLock.isHeld) screenLock.release()
    }

    /** See [updateAwake]. Deprecated in favor of FLAG_KEEP_SCREEN_ON, which needs a visible window. */
    @Suppress("DEPRECATION")
    private val screenLock = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "BentoBar:keepAwake").apply { setReferenceCounted(false) }

    // ---- tests (adb only) --------------------------------------------------------------------

    fun debug(cmd: List<String>): String {
        fun first(type: String) = Store.config.value.items.firstOrNull { it.type == type || it.id == type }
        return when (cmd.firstOrNull()) {
            "dump" -> "snap=$snap look=${look.value} expanded=${expanded.value} menu=$menuKey shown=${strip.shown} placed=$placed"
            "open", "ctx" -> {
                val item = first(cmd.getOrElse(1) { "" }) ?: return "no such item"
                val at = placed[item.id] ?: return "item not drawn yet"
                if (cmd[0] == "open") events.click(item, at) else events.context(item, at); "ok"
            }
            "chevron" -> { events.chevron(Rect()); "expanded=${expanded.value}" }
            "scroll" -> {
                val item = first(cmd.getOrElse(1) { "" }) ?: return "no such item"
                events.scroll(item, cmd.getOrNull(2)?.toIntOrNull() ?: 1); "ok"
            }
            "barmenu" -> { events.chevronContext(placed["chevron"] ?: Rect(0, 0, 40, 40)); "ok" }
            "hover" -> { events.hover(cmd.getOrNull(1) == "on"); "ok" }
            "close" -> { closeMenu(); "ok" }
            "solid" -> { MenuWindow.solid = cmd.getOrNull(1) != "off"; "solid=${MenuWindow.solid}" }
            "scan" -> { scan(); "snap=$snap" }
            "windows" -> service.windows.joinToString(" | ") { w ->
                val r = Rect().also { w.getBoundsInScreen(it) }
                "${w.id}:t${w.type}:${w.title}:${r.toShortString()}"
            }
            "sample" -> { sampleColor(); "sampling" }
            "trace" -> { tracing = cmd.getOrNull(1) != "off"; "trace=$tracing" }
            else -> "unknown"
        }
    }

    companion object {
        private const val TOOLTIP_MAX_DP = 360
        private const val RELEVANT = AccessibilityEvent.WINDOWS_CHANGE_ADDED or AccessibilityEvent.WINDOWS_CHANGE_REMOVED or
            AccessibilityEvent.WINDOWS_CHANGE_BOUNDS
    }
}
