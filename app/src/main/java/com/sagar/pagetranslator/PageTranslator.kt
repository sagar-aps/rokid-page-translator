package com.sagar.pagetranslator

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** A problem the reader can act on; the message is shown on the glasses as is. */
class PageException(message: String) : Exception(message)

/** Photo -> text -> translation, all on the device. */
class PageTranslator(private val context: Context) {

    suspend fun translate(
        photo: Bitmap,
        rotation: Int,
        book: String,
        target: String,
        onStatus: (String) -> Unit,
        record: (String) -> Unit = {},
        onParagraph: (original: String, translated: String) -> Unit,
    ) {
        onStatus("Reading the page…")
        val started = SystemClock.elapsedRealtime()
        val text = recognize(photo, rotation, book)
        record("photo ${photo.width}x${photo.height}, read in ${SystemClock.elapsedRealtime() - started} ms")
        text.textBlocks.flatMap { it.lines }.forEach {
            record("line %.2f %s %s".format(Locale.ROOT, it.confidence, it.boundingBox?.toShortString(), it.text))
        }
        val paragraphs = paragraphs(text, book)
        if (paragraphs.isEmpty()) {
            throw PageException("No text found.\n\nLook straight at the page, in good light, and tap again.")
        }

        val source = if (book == Languages.AUTO) identify(paragraphs) else book
        val route = "${Languages.name(source)} → ${Languages.name(target)}"
        if (source == target) {
            onStatus("Already in ${Languages.name(target)}")
            paragraphs.forEach { onParagraph(it, it) }
            return
        }

        ensureModels(listOf(source, target), onStatus)
        onStatus("$route …")
        val options = TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build()
        Translation.getClient(options).use { translator ->
            for (paragraph in paragraphs) {
                val translated = PageText.sentences(paragraph, Locale.forLanguageTag(source))
                    .map { translator.translate(it).await() }
                onParagraph(paragraph, PageText.joinLines(translated, Languages.spaced(target)))
            }
        }
        val quality = PageText.median(text.textBlocks.flatMap { it.lines }.map { it.confidence })
        val percent = (quality * 100).toInt()
        onStatus(if (quality < CLEAR) "Blurry, read $percent% · tap to retake" else "$route · read $percent%")
    }

    private fun paragraphs(text: Text, book: String): List<String> {
        val blocks = text.textBlocks.mapNotNull { b ->
            b.boundingBox?.let { r -> OcrBlock(b.lines.map { l -> l.text }, r.left, r.top, r.right, r.bottom) }
        }
        return PageText.paragraphs(blocks, Languages.spaced(book))
    }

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

    private suspend fun ensureModels(languages: List<String>, onStatus: (String) -> Unit) {
        val manager = RemoteModelManager.getInstance()
        for (language in languages.filter { it != TranslateLanguage.ENGLISH }) { // English is built in
            val model = TranslateRemoteModel.Builder(language).build()
            if (manager.isModelDownloaded(model).await()) continue
            val name = Languages.name(language)
            if (!online()) {
                throw PageException("$name needs a one-time download (about 30 MB).\n\nConnect the glasses to Wi-Fi in the Hi Rokid app, then tap again.")
            }
            onStatus("Downloading $name, first time only…")
            withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) {
                manager.download(model, DownloadConditions.Builder().build()).await()
                true
            } ?: throw PageException("The $name download is taking too long.\n\nCheck the Wi-Fi, then tap again.")
        }
    }

    private fun online(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    private companion object {
        /** Median OCR confidence: 0.87 on a sharp test page, 0.77 slightly blurred, 0.55 when the
         *  translation turned to gibberish (ReplayTest, 2026-12-25). To be tuned on real photos. */
        const val CLEAR = 0.7f
        const val DOWNLOAD_TIMEOUT_MS = 180_000L
    }
}
