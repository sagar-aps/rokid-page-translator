package com.sagar.pagetranslator

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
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
 * bring up the capture screen.
 *
 * It is an accessibility service only because Android lets those open a screen from the background. The
 * other way, "display over other apps", is switched off on devices with little memory, such as the
 * glasses. It asks for no events and no screen content. Android starts it again after a restart. It has
 * its own small process, without the text reader's memory.
 */
class VoiceStart : AccessibilityService() {
    private var server: ServerSocket? = null

    override fun onServiceConnected() {
        if (server == null) listen()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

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
        if (status == 200) {
            log("open asked")
            startActivity(MainActivity.captureIntent(this))
        }
        val body = """{"ok":${status == 200}}"""
        client.getOutputStream().write(
            ("HTTP/1.1 $status ${if (status == 200) "OK" else "Refused"}\r\nContent-Type: application/json\r\n" +
                "Content-Length: ${body.length}\r\nConnection: close\r\n\r\n$body").toByteArray(),
        )
    }

    /** One small file, next to the page records, to see from a computer what happened. */
    private fun log(message: String) {
        Log.i("PageTranslator", "voice start: $message")
        val file = File(getExternalFilesDir("pages"), "page_voice.txt")
        if (file.length() > 50_000) file.delete()
        file.appendText("${Date()} $message\n")
    }

    companion object {
        const val PORT = 38471

        /** Turned on by the user in Android's accessibility settings. */
        fun isOn(context: Context): Boolean {
            val me = ComponentName(context, VoiceStart::class.java)
            return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                .split(':').any { ComponentName.unflattenFromString(it) == me }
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
