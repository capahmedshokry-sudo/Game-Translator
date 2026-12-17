package com.gametranslator.app

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.*
import android.widget.TextView
import com.google.mlkit.nl.translate.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.math.abs

class CaptureService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var latest: Bitmap? = null
    private lateinit var wm: WindowManager
    private var panel: TextView? = null
    private var toggle: TextView? = null
    private var controls: android.widget.LinearLayout? = null
    private var editing = false
    private val prefs by lazy { getSharedPreferences("gt", MODE_PRIVATE) }
    private var on = true
    private var busy = false
    private var alive = true
    private var last = ""
    private var audio: AudioTranscriber? = null
    private var lastSubtitleAt = 0L
    private val ai by lazy { AiTranslator(prefs) }
    private val cache = object : android.util.LruCache<String, String>(500) {}
    private val ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val tr = Translation.getClient(TranslatorOptions.Builder()
        .setSourceLanguage(TranslateLanguage.ENGLISH)
        .setTargetLanguage(TranslateLanguage.ARABIC).build())

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (projection != null) return START_NOT_STICKY
        if (i == null) { stopSelf(); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("tr", "Translator",
            NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "tr")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("مترجم الألعاب شغال").build()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(1, n)

        @Suppress("DEPRECATION")
        val data = i.getParcelableExtra<Intent>("data") ?: run { stopSelf(); return START_NOT_STICKY }
        val p = getSystemService(MediaProjectionManager::class.java)
            .getMediaProjection(i.getIntExtra("code", 0), data)
            ?: run { stopSelf(); return START_NOT_STICKY }
        projection = p
        p.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, main)
        wm = getSystemService(WindowManager::class.java)
        val (w, h) = size()
        reader = newReader(w, h)
        display = p.createVirtualDisplay("gt", w, h, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader!!.surface, null, main)
        addViews()
        main.post(loop)
        if (Build.VERSION.SDK_INT >= 29 && prefs.getBoolean("audio", false)) {
            audio = AudioTranscriber(this, p,
                { heard -> main.post { showSpeech(heard) } },
                { main.post { android.widget.Toast.makeText(this, "ترجمة الصوت مش متاحة هنا", android.widget.Toast.LENGTH_LONG).show() } }
            ).also { it.start() }
        }
        return START_NOT_STICKY
    }

    private fun showSpeech(heard: String) {
        // on-screen subtitles are more accurate than speech recognition, so they win
        fun blocked() = !alive || !on || editing ||
            SystemClock.elapsedRealtime() - lastSubtitleAt < 4000
        if (blocked()) return
        fun show(t: String) {
            if (blocked()) return
            panel?.text = t
            panel?.visibility = View.VISIBLE
        }
        ai.translate(heard) { r ->
            if (r != null) show(r)
            else if (alive) tr.translate(Slang.normalize(heard)).addOnSuccessListener {
                show(if (prefs.getBoolean("egyptian", true)) Egyptian.convert(it) else it)
            }
        }
    }

    private fun size(): Pair<Int, Int> {
        val m = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(m)
        return m.widthPixels to m.heightPixels
    }

    private fun newReader(w: Int, h: Int) =
        ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        val d = display ?: return
        val (w, h) = size()
        val old = reader
        reader = newReader(w, h)
        d.resize(w, h, resources.displayMetrics.densityDpi)
        d.surface = reader!!.surface
        old?.close()
        latest = null
        panel?.let { wm.updateViewLayout(it, panelParams()) }
    }

    private fun params(touch: Boolean, g: Int) = WindowManager.LayoutParams(
        if (touch) -2 else -1, -2,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            (if (touch) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = g
        if (!touch) alpha = 0.8f
    }

    private fun panelParams() = params(false, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
        val (w, h) = size()
        width = w * 3 / 4
        x = (prefs.getFloat("px", 0f).coerceIn(-0.125f, 0.125f) * w).toInt()
        y = (prefs.getFloat("py", 0f).coerceIn(0f, 0.85f) * h).toInt()
    }

    private fun applyStyle() {
        panel?.textSize = prefs.getFloat("size", 16f)
    }

    private fun adjust(dx: Float = 0f, dy: Float = 0f, ds: Float = 0f) {
        prefs.edit()
            .putFloat("px", (prefs.getFloat("px", 0f) + dx).coerceIn(-0.125f, 0.125f))
            .putFloat("py", (prefs.getFloat("py", 0f) + dy).coerceIn(0f, 0.85f))
            .putFloat("size", (prefs.getFloat("size", 16f) + ds).coerceIn(10f, 36f))
            .apply()
        applyStyle()
        panel?.let { wm.updateViewLayout(it, panelParams()) }
    }

    private fun closeControls() {
        controls?.let { wm.removeView(it) }
        controls = null
        editing = false
        last = ""
        panel?.visibility = View.GONE
    }

    private fun openControls() {
        if (controls != null) { closeControls(); return }
        editing = true
        panel?.text = "هنا هتظهر الترجمة"
        panel?.visibility = View.VISIBLE
        val row = android.widget.LinearLayout(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(0xCC000000.toInt())
        }
        fun key(label: String, f: () -> Unit) = row.addView(TextView(this).apply {
            text = label
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(34, 24, 34, 24)
            setOnClickListener { f() }
        })
        key("▲") { adjust(dy = -0.04f) }
        key("▼") { adjust(dy = 0.04f) }
        key("◀") { adjust(dx = -0.025f) }
        key("▶") { adjust(dx = 0.025f) }
        key("أ+") { adjust(ds = 2f) }
        key("أ-") { adjust(ds = -2f) }
        key("✓") { closeControls() }
        controls = row
        wm.addView(row, params(true, Gravity.CENTER))
    }

    private fun addViews() {
        panel = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            setShadowLayer(8f, 0f, 0f, Color.BLACK)
            textSize = 16f
            maxLines = 7
            textDirection = View.TEXT_DIRECTION_RTL
            setPadding(24, 12, 24, 12)
            visibility = View.GONE
        }
        applyStyle()
        wm.addView(panel, panelParams())
        val lp = params(true, Gravity.TOP or Gravity.LEFT).apply { x = 20; y = 300 }
        toggle = TextView(this).apply {
            text = "ع"
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(0xCC2E7D32.toInt())
            setPadding(32, 16, 32, 16)
        }
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false
        var held = false
        val hold = Runnable { held = true; openControls() }
        toggle!!.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; moved = false
                    held = false
                    main.postDelayed(hold, 600)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - dx) + abs(e.rawY - dy) > 20) { moved = true; main.removeCallbacks(hold) }
                    if (moved) {
                        lp.x = sx + (e.rawX - dx).toInt()
                        lp.y = sy + (e.rawY - dy).toInt()
                        wm.updateViewLayout(v, lp)
                    }
                }
                MotionEvent.ACTION_CANCEL -> main.removeCallbacks(hold)
                MotionEvent.ACTION_UP -> if (main.removeCallbacks(hold).let { !moved && !held && !editing }) {
                    on = !on
                    last = ""
                    v.setBackgroundColor(if (on) 0xCC2E7D32.toInt() else 0xCC777777.toInt())
                    if (!on) panel?.visibility = View.GONE
                }
            }
            true
        }
        wm.addView(toggle, lp)
    }

    private val loop = object : Runnable {
        override fun run() {
            if (!alive) return
            if (on && !busy && !editing) scan()
            main.postDelayed(this, 900)
        }
    }

    private fun grab(): Bitmap? {
        val img = reader?.acquireLatestImage() ?: return latest
        img.use {
            val pl = it.planes[0]
            val full = Bitmap.createBitmap(pl.rowStride / pl.pixelStride, it.height,
                Bitmap.Config.ARGB_8888)
            full.copyPixelsFromBuffer(pl.buffer)
            latest = Bitmap.createBitmap(full, 0, 0, it.width, it.height)
        }
        return latest
    }

    private fun scan() {
        val b = grab() ?: return
        busy = true
        // skip our own panel so it is not re-read
        val mode = getSharedPreferences("gt", MODE_PRIVATE).getInt("mode", 0)
        // GTA subtitles sit in the bottom third
        val top = if (mode == 1) b.height * 65 / 100 else 0
        var clean = b
        val pv = panel
        if (pv != null && pv.visibility == View.VISIBLE && pv.height > 0) {
            clean = b.copy(Bitmap.Config.ARGB_8888, true)
            val at = IntArray(2)
            pv.getLocationOnScreen(at)
            android.graphics.Canvas(clean).drawRect(at[0].toFloat(), at[1].toFloat(),
                (at[0] + pv.width).toFloat(), (at[1] + pv.height).toFloat(),
                android.graphics.Paint().apply { color = Color.BLACK })
        }
        val src = if (top > 0) Bitmap.createBitmap(clean, 0, top, b.width, b.height - top) else clean
        // smaller frames make OCR noticeably cheaper; subtitles stay readable at 1280px
        val input = if (src.width > 1280)
            Bitmap.createScaledBitmap(src, 1280, src.height * 1280 / src.width, true) else src
        ocr.process(InputImage.fromBitmap(input, 0))
            .addOnSuccessListener { r ->
                val lines = r.textBlocks
                    .map { it.text.replace('\n', ' ').trim() }
                    .filter { t -> t.count { c -> c in 'A'..'Z' || c in 'a'..'z' } >= 3 }
                    .take(7)
                val key = lines.joinToString("\n")
                if (key.isNotEmpty()) lastSubtitleAt = SystemClock.elapsedRealtime()
                if (key.isEmpty() || key == last) { busy = false }
                else {
                    last = key
                    ai.translate(key) { r ->
                        if (!alive) return@translate
                        if (r == null) { translate(lines); return@translate }
                        busy = false
                        if (on && !editing) {
                            panel?.text = r
                            panel?.visibility = View.VISIBLE
                        }
                    }
                }
            }
            .addOnFailureListener { busy = false }
    }

    private fun translate(lines: List<String>) {
        val out = arrayOfNulls<String>(lines.size)
        var left = lines.size
        fun done() {
            if (--left > 0) return
            busy = false
            if (!alive || !on || editing) return
            panel?.text = out.filterNotNull().joinToString("\n")
                .let { if (prefs.getBoolean("egyptian", true)) Egyptian.convert(it) else it }
            panel?.visibility = View.VISIBLE
        }
        lines.forEachIndexed { n, s ->
            val mode = getSharedPreferences("gt", MODE_PRIVATE).getInt("mode", 0)
            val hit = (if (mode != 0) GameDictionary.lookup(s) else null) ?: cache.get(s)
            if (hit != null) { out[n] = hit; done() }
            else tr.translate(Slang.normalize(s))
                .addOnSuccessListener { out[n] = it; cache.put(s, it) }
                .addOnFailureListener { out[n] = "نزّل اللغة العربية من التطبيق أولاً" }
                .addOnCompleteListener { done() }
        }
    }

    override fun onDestroy() {
        alive = false
        audio?.stop()
        main.removeCallbacksAndMessages(null)
        panel?.let { wm.removeView(it) }
        toggle?.let { wm.removeView(it) }
        controls?.let { wm.removeView(it) }
        display?.release()
        reader?.close()
        projection?.stop()
        ocr.close()
        ai.close()
        tr.close()
        super.onDestroy()
    }
}
