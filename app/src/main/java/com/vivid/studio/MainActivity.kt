package com.vivid.studio

import android.content.ContentValues
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.*
import androidx.media3.effect.*
import androidx.media3.transformer.*
import java.io.File
import kotlin.math.max
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {
    private var bn = false
    private var uri: Uri? = null
    private lateinit var title: TextView
    private lateinit var guide: TextView
    private lateinit var status: TextView
    private lateinit var pick: Button
    private lateinit var go: Button
    private lateinit var lang: Button

    private val EN = mapOf("t" to "RAKIB FX", "pick" to "Choose video", "go" to "Auto enhance + TikTok export",
        "guide" to "1. Choose a video\n2. Tap Auto enhance. Brightness, contrast and color are matched automatically\n3. Find the result in Movies/VividStudio in your gallery",
        "ready" to "Video ready. Tap Auto enhance.", "an" to "Analyzing video…", "ex" to "Exporting… keep the app open", "ok" to "Done. Saved to Movies/VividStudio", "err" to "Export failed: ", "lg" to "বাংলা")
    private val BN = mapOf("t" to "RAKIB FX", "pick" to "ভিডিও বাছাই করো", "go" to "অটো এনহ্যান্স + টিকটক এক্সপোর্ট",
        "guide" to "১. একটা ভিডিও বাছাই করো\n২. অটো এনহ্যান্স চাপো। উজ্জ্বলতা, কন্ট্রাস্ট আর রঙ নিজে ঠিক হবে\n৩. শেষ হলে গ্যালারির Movies/VividStudio-তে পাবে",
        "ready" to "ভিডিও তৈরি। অটো এনহ্যান্স চাপো।", "an" to "ভিডিও বিশ্লেষণ চলছে…", "ex" to "এক্সপোর্ট চলছে… অ্যাপ খোলা রাখো", "ok" to "শেষ। Movies/VividStudio-তে সেভ হয়েছে", "err" to "এক্সপোর্ট হয়নি: ", "lg" to "English")
    private fun t(k: String) = (if (bn) BN else EN)[k] ?: k

    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) { uri = u; go.isEnabled = true; status.text = t("ready") }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val p = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(p, p * 2, p, p); setBackgroundColor(Color.parseColor("#120F24")) }
        fun tv(sz: Float, c: String = "#F1EDFF") = TextView(this).apply { textSize = sz; setTextColor(Color.parseColor(c)); setPadding(0, p / 2, 0, p / 2) }
        fun bt() = Button(this).apply { isAllCaps = false; textSize = 17f; setBackgroundColor(Color.parseColor("#F4B82E")); setTextColor(Color.parseColor("#1A1630")) }
        title = tv(28f); guide = tv(16f, "#A49DC4"); status = tv(16f, "#3DD6C3")
        pick = bt(); go = bt(); lang = bt()
        lang.layoutParams = LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END }
        go.isEnabled = false
        listOf(lang, title, guide, pick, go, status).forEach { root.addView(it) }
        setContentView(ScrollView(this).apply { addView(root) })
        lang.setOnClickListener { bn = !bn; refresh() }
        pick.setOnClickListener { picker.launch("video/*") }
        go.setOnClickListener { start() }
        refresh()
    }

    private fun refresh() { title.text = t("t"); guide.text = t("guide"); pick.text = t("pick"); go.text = t("go"); lang.text = t("lg") }

    private fun start() {
        val u = uri ?: return
        go.isEnabled = false; status.text = t("an")
        Thread {
            try {
                val r = MediaMetadataRetriever(); r.setDataSource(this, u)
                val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 1000L) * 1000
                val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: 1080
                val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: 1920
                val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0
                var n = 0; var s1 = 0.0; var s2 = 0.0; var sat = 0.0
                val hsv = FloatArray(3)
                for (i in 0 until 8) {
                    val bmp = r.getScaledFrameAtTime(dur * i / 8 + 1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 96, 96) ?: continue
                    val px = IntArray(bmp.width * bmp.height); bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                    for (c in px) {
                        val l = 0.2126 * Color.red(c) + 0.7152 * Color.green(c) + 0.0722 * Color.blue(c)
                        s1 += l; s2 += l * l; Color.colorToHSV(c, hsv); sat += hsv[1]; n++
                    }
                }
                r.release()
                val mean = if (n > 0) s1 / n else 111.0
                val std = if (n > 0) sqrt(max(1.0, s2 / n - mean * mean)) else 58.0
                val sm = if (n > 0) max(0.05, sat / n) else 0.43
                val br = ((111 - mean) / 255 * 0.8).coerceIn(-0.12, 0.12).toFloat()
                val ct = ((58 / std - 1) * 0.6).coerceIn(-0.2, 0.35).toFloat()
                val sa = ((0.43 / sm - 1) * 100).coerceIn(0.0, 55.0).toFloat()
                val portrait = if (rot % 180 == 0) h > w else w > h
                val th = if (portrait) 1920 else 1080
                runOnUiThread { export(u, br, ct, sa, th) }
            } catch (e: Exception) { runOnUiThread { fail(e) } }
        }.start()
    }

    private fun export(u: Uri, br: Float, ct: Float, sa: Float, th: Int) {
        status.text = t("ex")
        val out = File(cacheDir, "vivid_${System.currentTimeMillis()}.mp4")
        val fx = listOf<Effect>(Brightness(br), Contrast(ct), HslAdjustment.Builder().adjustSaturation(sa).build(), Presentation.createForHeight(th))
        val item = EditedMediaItem.Builder(MediaItem.fromUri(u)).setEffects(Effects(listOf(), fx)).build()
        val enc = DefaultEncoderFactory.Builder(this)
            .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(25_000_000).build()).build()
        val tr = Transformer.Builder(this).setVideoMimeType(MimeTypes.VIDEO_H264).setEncoderFactory(enc)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) { save(out) }
                override fun onError(composition: Composition, exportResult: ExportResult, e: ExportException) { fail(e) }
            }).build()
        tr.start(item, out.absolutePath)
    }

    private fun save(f: File) {
        try {
            val v = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, f.name); put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/VividStudio")
            }
            val dst = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v)!!
            contentResolver.openOutputStream(dst)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
            f.delete(); status.text = t("ok"); go.isEnabled = true
        } catch (e: Exception) { fail(e) }
    }

    private fun fail(e: Exception) { status.text = t("err") + (e.message ?: e.javaClass.simpleName); go.isEnabled = true }
}
