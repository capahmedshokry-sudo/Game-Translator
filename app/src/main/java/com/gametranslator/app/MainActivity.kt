package com.gametranslator.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.RadioButton
import android.widget.RadioGroup
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }
        status = TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            text = "نزّل اللغة مرة واحدة بالنت، وبعدها شغّل المترجم"
        }
        root.addView(status)
        fun button(t: String, f: () -> Unit) = root.addView(Button(this).apply {
            text = t
            setOnClickListener { f() }
        })
        val prefs = getSharedPreferences("gt", MODE_PRIVATE)
        val modes = listOf("عام", "GTA 5: الحوار", "GTA 5: القوائم والمهام")
        root.addView(RadioGroup(this).apply {
            modes.forEachIndexed { i, name ->
                addView(RadioButton(this@MainActivity).apply {
                    id = 100 + i
                    text = name
                    textSize = 17f
                })
            }
            check(100 + prefs.getInt("mode", 0))
            setOnCheckedChangeListener { _, id -> prefs.edit().putInt("mode", id - 100).apply() }
        })
        root.addView(android.widget.CheckBox(this).apply {
            text = "ترجمة بالعامية المصرية"
            textSize = 17f
            isChecked = prefs.getBoolean("egyptian", true)
            setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean("egyptian", v).apply() }
        })
        button("1. تنزيل العربية") { download() }
        button("2. تشغيل المترجم") { start() }
        button("إيقاف") {
            stopService(Intent(this, CaptureService::class.java))
            status.text = "المترجم متوقف"
        }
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
        val m = getSystemService(MediaProjectionManager::class.java)
        startActivityForResult(m.createScreenCaptureIntent(), 1)
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (req == 1 && res == RESULT_OK && data != null) {
            startForegroundService(Intent(this, CaptureService::class.java)
                .putExtra("code", res).putExtra("data", data))
            status.text = "المترجم شغال، افتح اللعبة (اختار: الشاشة كاملة)"
        }
    }
}
