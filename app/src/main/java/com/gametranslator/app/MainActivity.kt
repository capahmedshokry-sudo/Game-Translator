package com.gametranslator.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val prefs = getSharedPreferences("gt", MODE_PRIVATE)
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(px(20), px(48), px(20), px(32))
        }
        fun label(t: String, size: Float) = TextView(this).apply {
            text = t
            textSize = size
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, px(14), 0, px(6))
            col.addView(this)
        }
        fun button(t: String, color: Int, f: () -> Unit) = col.addView(Button(this).apply {
            text = t
            textSize = 17f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(color); cornerRadius = 14 * dp }
            setOnClickListener { f() }
        }, LinearLayout.LayoutParams(-1, px(54)).apply { topMargin = px(10) })
        fun check(t: String, key: String, def: Boolean) = col.addView(Switch(this).apply {
            text = t
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(0, px(10), 0, px(10))
            isChecked = prefs.getBoolean(key, def)
            setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean(key, v).apply() }
        })
        fun slider(t: String, key: String, min: Float, max: Float, def: Float) {
            label(t, 15f)
            col.addView(SeekBar(this).apply {
                this.max = 100
                progress = ((prefs.getFloat(key, def) - min) / (max - min) * 100).toInt()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(b: SeekBar, p: Int, user: Boolean) {
                        if (user) prefs.edit().putFloat(key, min + (max - min) * p / 100).apply()
                    }
                    override fun onStartTrackingTouch(b: SeekBar) {}
                    override fun onStopTrackingTouch(b: SeekBar) {}
                })
            })
        }

        label("مترجم GTA 5", 30f)
        status = label("نزّل العربية مرة واحدة بالنت، وبعدها اضغط تشغيل", 15f)
        val modes = listOf("عام", "GTA 5: الحوار", "GTA 5: القوائم والمهام")
        col.addView(RadioGroup(this).apply {
            modes.forEachIndexed { i, name ->
                addView(RadioButton(this@MainActivity).apply {
                    id = 100 + i
                    text = name
                    textSize = 16f
                    setTextColor(Color.WHITE)
                })
            }
            check(100 + prefs.getInt("mode", 0))
            setOnCheckedChangeListener { _, id -> prefs.edit().putInt("mode", id - 100).apply() }
        })
        check("ترجمة بالعامية المصرية", "egyptian", true)
        check("ترجمة الصوت (تجريبي)", "audio", false)
        label("ترجمة احترافية بالذكاء الاصطناعي (اختياري، بالنت)", 15f)
        col.addView(EditText(this).apply {
            hint = "الصق مفتاح Gemini هنا"
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(0xAAFFFFFF.toInt())
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("gemini_key", ""))
            addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(e: android.text.Editable) {
                    prefs.edit().putString("gemini_key", e.toString().trim()).apply()
                }
                override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        })
        button("هات مفتاح مجاني من Google", 0xDD1565C0.toInt()) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
        }
        slider("حجم الكلام", "size", 10f, 36f, 16f)
        slider("المكان: فوق ← تحت", "py", 0f, 0.85f, 0f)
        slider("المكان: يمين وشمال", "px", -0.125f, 0.125f, 0f)
        button("1. تنزيل العربية", 0xDD37474F.toInt()) { download() }
        button("2. تشغيل المترجم", 0xEE2E7D32.toInt()) { start() }
        button("إيقاف", 0xDDB71C1C.toInt()) {
            stopService(Intent(this, CaptureService::class.java))
            status.text = "المترجم متوقف"
        }
        button("السماح بالعمل في الخلفية (البطارية)", 0xDD37474F.toInt()) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }

        val root = FrameLayout(this)
        root.addView(ImageView(this).apply {
            setImageResource(R.drawable.gta_bg)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(this).apply { setBackgroundColor(0x99000000.toInt()) },
            FrameLayout.LayoutParams(-1, -1))
        root.addView(ScrollView(this).apply { addView(col) }, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
    }

    private fun download() {
        status.text = "جاري التنزيل..."
        val t = Translation.getClient(TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.ARABIC).build())
        t.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener { status.text = "اللغة جاهزة" }
            .addOnFailureListener { status.text = "فشل التنزيل: ${it.message}" }
            .addOnCompleteListener { t.close() }
    }

    private fun start() {
        if (!Settings.canDrawOverlays(this)) {
            status.text = "فعّل الظهور فوق التطبيقات وارجع اضغط تشغيل"
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")))
            return
        }
        if (getSharedPreferences("gt", MODE_PRIVATE).getBoolean("audio", false) &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status.text = "وافق على إذن الصوت، واضغط تشغيل تاني"
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3)
            return
        }
        val m = getSystemService(MediaProjectionManager::class.java)
        startActivityForResult(m.createScreenCaptureIntent(), 1)
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (req == 1 && res == RESULT_OK && data != null) {
            startForegroundService(Intent(this, CaptureService::class.java)
                .putExtra("code", res).putExtra("data", data))
            status.text = "المترجم شغال، افتح اللعبة"
        }
    }
}
