package com.sagar.pagetranslator

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Debug
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Opens on Aim. Home: swipe picks a row, tap opens it. Aim: fit the page in the frame, swipe zooms, tap takes the
 * photo. Page: swipe scrolls, tap aims at the next page. Double tap goes home; twice there, exits.
 */
@SuppressLint("SetTextI18n") // English-only interface
class MainActivity : ComponentActivity() {

    private enum class Screen { HOME, AIM, PAGE, PICK_BOOK, PICK_TARGET }

    private lateinit var status: TextView
    private lateinit var scroll: ScrollView
    private lateinit var body: TextView
    private lateinit var pairs: LinearLayout
    private lateinit var viewfinder: View
    private lateinit var preview: PreviewView
    private val camera by lazy { PageCamera(this) }

    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private var book: String
        get() = prefs.getString("book", null) ?: Languages.AUTO
        set(value) = prefs.edit { putString("book", value) }
    private var target: String
        get() = prefs.getString("target", null) ?: "en"
        set(value) = prefs.edit { putString("target", value) }

    private var showOriginal: Boolean
        get() = prefs.getBoolean("showOriginal", false)
        set(value) = prefs.edit { putBoolean("showOriginal", value) }
    private var savePhotos: Boolean
        get() = prefs.getBoolean("savePhotos", false)
        set(value) = prefs.edit { putBoolean("savePhotos", value) }

    private var zoom: Float
        get() = prefs.getFloat("zoom", 1f)
        set(value) = prefs.edit { putFloat("zoom", value) }

    private var screen = Screen.HOME
    private var selected = 0
    private var job: Job? = null
    private var lastTap = 0L
    private var leaveAsked = 0L

    private val swipes = SwipeDetector(::onSwipe)
    private val flushSwipe = Runnable { swipes.flush() }

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) aim() else showPage("Camera access is needed to read the page.\n\nTap to try again.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) ExitLog.save(applicationContext)
        setContentView(R.layout.main)
        status = findViewById(R.id.status)
        scroll = findViewById(R.id.scroll)
        body = findViewById(R.id.body)
        pairs = findViewById(R.id.pairs)
        viewfinder = findViewById(R.id.viewfinder)
        preview = findViewById(R.id.preview)
        preview.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        preview.scaleType = PreviewView.ScaleType.FIT_CENTER
        show(Screen.HOME)
        if (savedInstanceState == null) aim() // the reader is holding a book: no menu in between
    }

    /** Opened again while still running: back to the capture screen, unless a page is being read. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(CAPTURE, false) && screen != Screen.AIM) show(Screen.HOME) // drops the page on screen
        if (screen == Screen.HOME) aim()
    }

    override fun onResume() {
        super.onResume()
        if (VoiceStart.wanted(this)) VoiceStart.start(this)
        if (screen == Screen.HOME) render() // back from the permission screen
    }

    /** Voice start needs "display over other apps": Android lets no other app open a screen from the background. */
    private fun toggleVoiceStart() {
        val on = !VoiceStart.wanted(this)
        VoiceStart.want(this, on)
        render()
        if (on && !Settings.canDrawOverlays(this)) {
            openSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
    }

    private fun voiceState() = when {
        !VoiceStart.wanted(this) -> "off"
        Settings.canDrawOverlays(this) -> "on"
        else -> "needs permission"
    }

    @Suppress("RestrictedApi") // lint false positive: this is Activity's public method
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        if (event.keyCode in SwipeDetector.TAP_KEYS) {
            // On release, so that a long press (system assistant) is not also a tap.
            if (!down && !event.isCanceled) {
                lastTap = event.eventTime
                onTap()
            }
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (!down && !event.isCanceled) onDoubleTap(event.eventTime)
            return true
        }
        if (event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (down) {
                body.removeCallbacks(flushSwipe)
                swipes.onKeyDown(event.keyCode)
                if (swipes.waiting) body.postDelayed(flushSwipe, SwipeDetector.PAIR_WINDOW_MS)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * Two quick taps reach the app as "back". Someone tapping again while the photo is being taken must
     * not lose the page, let alone the app, so that is ignored, and leaving takes two double taps.
     */
    private fun onDoubleTap(time: Long) {
        val takingPhoto = screen == Screen.AIM && job?.isActive == true
        when {
            takingPhoto || time - lastTap < IMPATIENT_MS -> Unit
            screen != Screen.HOME -> show(Screen.HOME)
            time - leaveAsked < LEAVE_MS -> finish()
            else -> {
                leaveAsked = time
                status.text = "Double tap again to leave"
            }
        }
    }

    private fun onTap() {
        when (screen) {
            Screen.PAGE -> aim()
            Screen.AIM -> translatePage()
            Screen.HOME -> when (selected) {
                0 -> aim()
                1 -> show(Screen.PICK_BOOK, Languages.books().indexOf(book))
                2 -> show(Screen.PICK_TARGET, Languages.targets().indexOf(target))
                3 -> { showOriginal = !showOriginal; render() }
                4 -> { savePhotos = !savePhotos; render() }
                5 -> toggleVoiceStart()
                6 -> openDebuggingSettings()
                else -> startActivity(Intent().setClassName(this, "com.sagar.pagetranslator.SpeedTestActivity"))
            }
            Screen.PICK_BOOK -> { book = Languages.books()[selected]; show(Screen.HOME) }
            Screen.PICK_TARGET -> { target = Languages.targets()[selected]; show(Screen.HOME) }
        }
    }

    private fun onSwipe(direction: Int) {
        if (screen == Screen.AIM) {
            zoom = (zoom * if (direction > 0) ZOOM_STEP else 1 / ZOOM_STEP).coerceIn(1f, MAX_ZOOM)
            magnifyPreview()
        } else if (screen == Screen.PAGE) {
            // Keep a little overlap so the eye finds its place.
            scroll.smoothScrollBy(0, direction * scroll.height * 3 / 4)
        } else {
            selected = Math.floorMod(selected + direction, rows().size)
            render()
        }
    }

    private fun show(next: Screen, row: Int = 0) {
        job?.cancel()
        keepScreenOn(false)
        closeViewfinder()
        screen = next
        selected = row.coerceAtLeast(0)
        render()
    }

    private fun rows(): List<String> = when (screen) {
        Screen.HOME -> listOf(
            "Translate page",
            "From: ${Languages.name(book)}",
            "To: ${Languages.name(target)}",
            "Show original: ${if (showOriginal) "on" else "off"}",
            "Save photos: ${if (savePhotos) "on" else "off"}",
            "Voice start: ${voiceState()}",
            "Connect to a PC",
        ) + if (BuildConfig.SPEED_TEST) listOf("Speed test") else emptyList()
        Screen.PICK_BOOK -> Languages.books().map(Languages::name)
        Screen.PICK_TARGET -> Languages.targets().map(Languages::name)
        Screen.AIM, Screen.PAGE -> emptyList()
    }

    private fun render() {
        val rows = rows()
        clearPairs()
        status.text = when (screen) {
            Screen.PICK_BOOK -> "Translate from · swipe, tap to choose"
            Screen.PICK_TARGET -> "Translate to · swipe, tap to choose"
            else -> "Page Translator ${BuildConfig.VERSION_NAME} · swipe, tap"
        }
        // A window of rows around the selection, so long lists need no scrolling.
        val first = (selected - VISIBLE_ROWS / 2).coerceIn(0, maxOf(0, rows.size - VISIBLE_ROWS))
        body.text = rows.withIndex().drop(first).take(VISIBLE_ROWS)
            .joinToString("\n") { (i, row) -> (if (i == selected) "▶ " else "    ") + row }
        scroll.scrollTo(0, 0)
    }

    /** Original and translation in two boxes side by side, level with each other sentence by sentence. */
    private fun addPair(original: String, translated: String) {
        body.visibility = View.GONE
        pairs.visibility = View.VISIBLE
        val row = layoutInflater.inflate(R.layout.sentence_pair, pairs, false)
        row.findViewById<TextView>(R.id.original).text = original
        row.findViewById<TextView>(R.id.translated).text = translated
        pairs.addView(row)
    }

    private fun showPage(text: String) {
        screen = Screen.PAGE
        clearPairs()
        body.text = text
        scroll.scrollTo(0, 0)
    }

    private fun clearPairs() {
        pairs.removeAllViews()
        pairs.visibility = View.GONE
        body.visibility = View.VISIBLE
    }

    private fun closeViewfinder() {
        camera.close()
        viewfinder.visibility = View.GONE
        scroll.visibility = View.VISIBLE
    }

    /** Zoom only magnifies the picture on screen; see [PageCamera.shoot]. */
    private fun magnifyPreview() {
        preview.scaleX = zoom
        preview.scaleY = zoom
    }

    private fun aim() {
        if (job?.isActive == true) return // a tap while a page is being translated must not drop it
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            askCamera.launch(Manifest.permission.CAMERA)
            return
        }
        keepScreenOn(true)
        screen = Screen.AIM
        status.text = "Starting the camera…"
        scroll.visibility = View.GONE
        viewfinder.visibility = View.VISIBLE
        lifecycleScope.launch { FirefoxEngine.unload() } // make room for the camera
        magnifyPreview()
        work {
            camera.open(preview, findViewById(R.id.frame))
            status.text = "Tap: photo · swipe: zoom · 2 taps: menu"
        }
    }

    private fun translatePage() {
        if (job?.isActive == true) return
        work {
            status.text = "Hold still…"
            val name = "page_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
            val log = StringBuilder("app ${BuildConfig.VERSION_NAME} book=$book target=$target zoom=$zoom\n")
            fun record(line: String) { log.append(line).append('\n') }
            record(camera.limits())
            record(awaitStill(this))
            val test = testPage()
            val shot = if (test == null) camera.shoot(name.takeIf { savePhotos }) else null
            closeViewfinder() // before unpacking the photo: the camera holds a lot of memory
            showPage("")
            record("memory after the photo: ${memory()}")
            val photo = test ?: shot!!.page(zoom)
            try {
                PageTranslator(applicationContext).translate(
                    photo, 0, book, target,
                    onStatus = { status.text = it; record("status $it") },
                    record = ::record,
                    onSentence = { original, translated, newParagraph ->
                        record("read $original")
                        record("translated $translated")
                        if (showOriginal) {
                            addPair(original, translated)
                        } else {
                            val gap = if (body.length() == 0) "" else if (newParagraph) "\n\n" else if (Languages.spaced(target)) " " else ""
                            body.append(gap + translated)
                        }
                    },
                )
            } finally {
                record("memory at the end: ${memory()}")
                // Next to the photo of the same name, for scripts/pull-pages.sh.
                if (savePhotos) File(getExternalFilesDir("pages"), "$name.txt").writeText(log.toString())
            }
        }
    }

    /** Runs one step at a time; any failure is shown on the page. */
    private fun work(step: suspend () -> Unit) {
        job = lifecycleScope.launch {
            try {
                step()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PageTranslator", "page failed", e)
                closeViewfinder()
                status.text = "Tap to try again"
                showPage((e as? PageException)?.message ?: "Something went wrong:\n${e.message}")
            }
        }
    }

    private fun memory(): String {
        val info = ActivityManager.MemoryInfo().also(getSystemService(ActivityManager::class.java)::getMemoryInfo)
        return "app ${Debug.getPss() / 1024} MB, free ${info.availMem / MB} MB, killing below ${info.threshold / MB} MB"
    }

    /** Debug builds read files/test-page.jpg instead of the camera when it exists. */
    private fun testPage(): Bitmap? =
        File(filesDir, "test-page.jpg").takeIf { BuildConfig.DEBUG && it.exists() }
            ?.let { BitmapFactory.decodeFile(it.path) }

    /** Wireless debugging lives in developer options; those stay hidden until Build number is tapped 7 times. */
    private fun openDebuggingSettings() {
        val developer = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
        // Until the seven taps, this resolves to a "...DisabledActivity" that closes at once. The global
        // "developer options enabled" flag is no proof: it can be set without unlocking the screen.
        val handler = developer.resolveActivity(packageManager)
        val unlocked = handler != null && "Disabled" !in handler.className
        openSettings(if (unlocked) developer else Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
    }

    private fun openSettings(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.e("PageTranslator", "no settings screen", e)
            status.text = "Not available"
            showPage("These glasses do not offer that settings screen.")
        }
    }

    private fun keepScreenOn(on: Boolean) {
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (on) window.addFlags(flag) else window.clearFlags(flag)
    }

    companion object {
        private const val CAPTURE = "capture"

        /** Opens the capture screen, whatever the app was showing. */
        fun captureIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(CAPTURE, true)

        private const val VISIBLE_ROWS = 9
        private const val ZOOM_STEP = 1.25f
        private const val MAX_ZOOM = 4f
        private const val MB = 1024L * 1024
        private const val IMPATIENT_MS = 1500L
        private const val LEAVE_MS = 4000L
    }
}
