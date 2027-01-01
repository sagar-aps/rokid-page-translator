package com.sagar.pagetranslator

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Date
import kotlin.concurrent.thread

/**
 * "Hi Rokid" opens AIUI apps by name but refuses installed apps like this one. So a tiny AIUI app
 * (folder aiui/) is opened by voice and asks this service, over the glasses' own loopback address, to
 * bring up the capture screen. Runs in its own small process, without the text reader's memory.
 */
class VoiceStart : Service() {
    private var server: ServerSocket? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION, notification())
        if (server == null) listen()
        return START_STICKY
    }

    override fun onDestroy() {
        server?.close()
        server = null
    }

    private fun listen() {
        val socket = try {
            // IPv4 loopback only: reachable from the glasses themselves, never from the network.
            ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT)) }
        } catch (e: java.io.IOException) {
            return log("cannot listen: $e")
        }
        server = socket
        log("listening")
        thread(name = "voice-start", isDaemon = true) {
            while (!socket.isClosed) {
                try {
                    socket.accept().use(::answer)
                } catch (e: java.io.IOException) {
                    if (!socket.isClosed) log("request failed: $e")
                }
            }
        }
    }

    private fun answer(client: Socket) {
        client.soTimeout = 3000
        val reader = client.getInputStream().bufferedReader()
        val lines = generateSequence(reader::readLine).takeWhile(String::isNotEmpty).take(50).toList()
        val status = VoiceRequest.status(lines)
        val allowed = Settings.canDrawOverlays(this) // without it Android silently ignores startActivity from here
        if (status == 200) {
            log("open asked, overlay permission=$allowed")
            startActivity(MainActivity.captureIntent(this))
        }
        val body = """{"ok":${status == 200},"allowed":$allowed}"""
        client.getOutputStream().write(
            ("HTTP/1.1 $status ${if (status == 200) "OK" else "Refused"}\r\nContent-Type: application/json\r\n" +
                "Content-Length: ${body.length}\r\nConnection: close\r\n\r\n$body").toByteArray(),
        )
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Voice start", NotificationManager.IMPORTANCE_MIN),
        )
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("Page Translator can be started by voice").build()
    }

    /** One small file, next to the page records, to see from a computer what happened. */
    private fun log(message: String) {
        Log.i("PageTranslator", "voice start: $message")
        val file = File(getExternalFilesDir("pages"), "page_voice.txt")
        if (file.length() > 50_000) file.delete()
        file.appendText("${Date()} $message\n")
    }

    /** The firmware may not deliver this; opening the app starts the service as well. */
    class AtBoot : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BOOT_COMPLETED && wanted(context)) start(context)
        }
    }

    companion object {
        const val PORT = 38471
        private const val NOTIFICATION = 1
        private const val CHANNEL = "voice"

        private fun prefs(context: Context) = context.getSharedPreferences("settings", MODE_PRIVATE)
        fun wanted(context: Context) = prefs(context).getBoolean("voiceStart", false)
        fun want(context: Context, on: Boolean) {
            prefs(context).edit().putBoolean("voiceStart", on).apply()
            if (on) start(context) else context.stopService(Intent(context, VoiceStart::class.java))
        }

        fun start(context: Context) {
            context.startForegroundService(Intent(context, VoiceStart::class.java))
        }
    }
}

/** Free of Android types, so that it is tested on the JVM. */
object VoiceRequest {
    /**
     * 200 when the request asks to open the capture screen. The extra header keeps web pages out: a
     * browser on the glasses cannot send it to another origin without permission.
     */
    fun status(lines: List<String>): Int = when {
        lines.firstOrNull()?.startsWith("GET /open ") != true -> 404
        lines.none { it.replace(" ", "").equals("x-page-translator:open", ignoreCase = true) } -> 403
        else -> 200
    }
}
