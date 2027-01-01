package com.sagar.pagetranslator

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.app.ActivityManager
import android.os.Bundle
import android.os.Debug
import android.os.SystemClock
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Times PaddleOCR's two models on the glasses: one search for lines, in three image sizes (on real pages
 * the smallest finds them as well as the largest), then reading 32 lines. The networks take the same time whatever the picture shows.
 */
class SpeedTestActivity : ComponentActivity() {
    private val report = StringBuilder("app ${BuildConfig.VERSION_NAME} speed test\n")
    private lateinit var view: TextView
    private val file by lazy { File(getExternalFilesDir("pages"), "page_speed_${System.currentTimeMillis()}.txt") }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        view = TextView(this).apply { textSize = 15f; setTextColor(0xFF40FF5E.toInt()); setPadding(24, 24, 24, 24) }
        setContentView(ScrollView(this).apply { addView(view) })
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        say("Speed test, about a minute. Please wait.")
        lifecycleScope.launch {
            try {
                for (threads in listOf(4, 2)) withContext(Dispatchers.Default) { run(threads) }
                say("Done. Double tap to go back.")
            } catch (e: Exception) {
                say("Failed: $e")
            }
        }
    }

    private suspend fun run(threads: Int) {
        val env = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(threads) }
        suspend fun model(name: String): OrtSession {
            val bytes = assets.open(name).use { it.readBytes() }
            val (session, ms) = timed { env.createSession(bytes, options) }
            tell("$threads threads: load $name $ms ms")
            return session
        }
        model("det.onnx").use { det ->
            for ((height, width) in listOf(736 to 544, 960 to 704, 1280 to 928)) {
                repeat(2) { tell("$threads threads: find lines at $height px ${timed { feed(env, det, height, width) }.second} ms") }
                tell("memory ${memory()}")
            }
        }
        model("rec.onnx").use { rec ->
            repeat(2) { tell("$threads threads: read 32 lines ${timed { repeat(32) { feed(env, rec, 48, 1000) } }.second} ms") }
            tell("memory ${memory()}")
        }
    }

    private fun feed(env: OrtEnvironment, session: OrtSession, height: Int, width: Int) {
        val data = ByteBuffer.allocateDirect(3 * height * width * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (i in 0 until data.capacity()) data.put(i, (i % 97) / 97f)
        OnnxTensor.createTensor(env, data, longArrayOf(1, 3, height.toLong(), width.toLong())).use { input ->
            session.run(mapOf(session.inputNames.first() to input)).close()
        }
    }

    private inline fun <T> timed(block: () -> T): Pair<T, Long> {
        val start = SystemClock.elapsedRealtime()
        return block() to SystemClock.elapsedRealtime() - start
    }

    private fun memory(): String {
        val info = ActivityManager.MemoryInfo().also(getSystemService(ActivityManager::class.java)::getMemoryInfo)
        return "app ${Debug.getPss() / 1024} MB, free ${info.availMem / 1048576} MB"
    }

    private suspend fun tell(line: String) = withContext(Dispatchers.Main) { say(line) }

    private fun say(line: String) {
        report.append(line).append('\n')
        view.text = report
        file.writeText(report.toString()) // after every line: the system may kill the app for its memory
    }
}
