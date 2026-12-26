package com.sagar.pagetranslator

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import java.util.Locale
import kotlin.math.roundToInt

/** A problem the reader can act on; the message is shown on the glasses as is. */
class PageException(message: String) : Exception(message)

/** Photo -> text -> translation, all on the device. */
class PageTranslator(private val context: Context) {

    /** Recycles [photo] once it is read, to leave the memory to the translator. */
    suspend fun translate(
        photo: Bitmap,
        rotation: Int,
        book: String,
        target: String,
        onStatus: (String) -> Unit,
        record: (String) -> Unit = {},
        onSentence: (original: String, translated: String, newParagraph: Boolean) -> Unit,
    ) {
        onStatus("Reading the page…")
        val started = SystemClock.elapsedRealtime()
        val lines = lines(recognize(photo, rotation, book))
        val size = "${photo.width}x${photo.height}"
        photo.recycle()
        record("photo $size, read in ${SystemClock.elapsedRealtime() - started} ms")
        val page = PageText.mainColumn(lines.map { it.first })
        lines.forEach { (line, confidence) ->
            record(
                "line %.2f [%d,%d][%d,%d] %.1f %s %s".format(
                    Locale.ROOT, confidence, line.left, line.top, line.right, line.bottom, line.angle,
                    if (line in page) "page" else "other", line.text,
                ),
            )
        }
        val paragraphs = PageText.paragraphs(page, Languages.spaced(book))
        if (paragraphs.isEmpty()) {
            throw PageException("No text found.\n\nLook straight at the page, in good light, and tap again.")
        }
        val advice = advice(PageText.median(lines.filter { it.first in page }.map { it.second }), PageText.linePitch(page), record)

        val source = if (book == Languages.AUTO) identify(paragraphs) else book
        val route = "${Languages.name(source)} → ${Languages.name(target)}"
        if (source == target) {
            onStatus("Already in ${Languages.name(target)}")
            paragraphs.forEach { onSentence(it, it, true) }
            return
        }

        onStatus("$route …")
        val sentences = paragraphs.flatMap { paragraph ->
            PageText.sentences(paragraph, Locale.forLanguageTag(source)).mapIndexed { i, sentence -> sentence to (i == 0) }
        }
        val translating = SystemClock.elapsedRealtime()
        val engine = Engines(context).translateAll(
            sentences.map { it.first }, source, target,
            onDownload = onStatus,
            record = record,
        ) { i, translation -> onSentence(sentences[i].first, translation, sentences[i].second) }
        record("engine $engine took ${SystemClock.elapsedRealtime() - translating} ms")
        onStatus(advice ?: route)
    }

    /** What the reader could do better next time, or null when the page was read well. */
    private fun advice(quality: Float, pitch: Float, record: (String) -> Unit): String? {
        val percent = (quality * 100).toInt()
        record("quality $percent% pitch ${pitch.roundToInt()} px")
        return when {
            quality >= CLEAR -> null
            pitch > 0 && pitch < ENOUGH_PITCH -> "Read $percent% · hold the book closer"
            else -> "Read $percent% · more light or hold still"
        }
    }

    internal fun lines(text: Text): List<Pair<OcrLine, Float>> = text.textBlocks.flatMap { it.lines }.mapNotNull { l ->
        l.boundingBox?.let { r -> OcrLine(l.text, r.left, r.top, r.right, r.bottom, l.angle) to l.confidence }
    }.filter { it.first.text.isNotBlank() }

    /** OCR of the upright page. Also used by ReplayTest to diagnose saved photos. */
    internal suspend fun recognize(photo: Bitmap, rotation: Int, book: String): Text {
        val recognizer = TextRecognition.getClient(
            when (Languages.script(book)) {
                Script.LATIN -> TextRecognizerOptions.DEFAULT_OPTIONS
                Script.CHINESE -> ChineseTextRecognizerOptions.Builder().build()
                Script.JAPANESE -> JapaneseTextRecognizerOptions.Builder().build()
                Script.KOREAN -> KoreanTextRecognizerOptions.Builder().build()
                Script.DEVANAGARI -> DevanagariTextRecognizerOptions.Builder().build()
            },
        )
        recognizer.use {
            // Turn the pixels ourselves: given a rotation instead, ML Kit returns lines out of order.
            var upright = photo.turned(rotation)
            var text = it.process(InputImage.fromBitmap(upright, 0)).await()
            // It also reads a sideways page, again out of order: measure the text angle and redo.
            val turn = PageText.uprightTurn(text.textBlocks.flatMap { b -> b.lines }.map { l -> l.angle })
            if (turn != 0) {
                upright = upright.turned(turn)
                text = it.process(InputImage.fromBitmap(upright, 0)).await()
            }
            return text
        }
    }

    private suspend fun identify(paragraphs: List<String>): String {
        val tag = LanguageIdentification.getClient().use { it.identifyLanguage(paragraphs.joinToString(" ")).await() }
        return TranslateLanguage.fromLanguageTag(tag)
            ?: throw PageException("Could not tell which language this is.\n\nDouble tap, then set the book language.")
    }

    private companion object {
        /** Median OCR confidence. Real pages at 0.75 and more translated well. */
        const val CLEAR = 0.75f

        /** Photo pixels between printed lines. Real pages: 27 to 32 read at 75 to 81 %, 22 at 70 %, 16 at 46 %. */
        const val ENOUGH_PITCH = 27f
    }
}

/** Fails with advice when a first-time download is needed without a network. */
internal fun requireOnline(context: Context, what: String) {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val online = cm.getNetworkCapabilities(cm.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    if (!online) {
        throw PageException("$what needs a one-time download.\n\nConnect the glasses to Wi-Fi in the Hi Rokid app, then tap again.")
    }
}
