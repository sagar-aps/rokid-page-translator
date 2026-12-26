package com.sagar.pagetranslator

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.mlkit.nl.languageid.LanguageIdentification
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Diagnosis, not a check: logs what every photo in files/replay reads and translates as (tag REPLAY). */
@RunWith(AndroidJUnit4::class)
class ReplayTest {
    @Test fun replay() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val photos = File(context.filesDir, "replay").listFiles().orEmpty().sorted()
        assumeTrue("no photos in files/replay", photos.isNotEmpty())
        val translator = PageTranslator(context)
        for (file in photos) {
            val exif = ExifInterface(file)
            val whole = BitmapFactory.decodeFile(file.path).turned(exif.rotationDegrees)
            // Photos the app saved are whole; it reads only the framed part.
            val photo = if (file.name.startsWith("page_")) whole.croppedToPage() else whole
            fun tag(name: String) = exif.getAttribute(name)
            val lines = translator.recognize(photo, 0, Languages.AUTO).textBlocks.flatMap { it.lines }
            val confidence = lines.map { it.confidence }.sorted()
            val guesses = LanguageIdentification.getClient().use {
                it.identifyPossibleLanguages(lines.joinToString(" ") { l -> l.text }).await()
            }
            log("== ${file.name} ${photo.width}x${photo.height} rot=${exif.rotationDegrees} " +
                "exposure=${tag(ExifInterface.TAG_EXPOSURE_TIME)} iso=${tag(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)}")
            log("lines=${lines.size} medianConfidence=${confidence.getOrNull(confidence.size / 2)} " +
                "medianLineHeight=${lines.map { minOf(it.boundingBox!!.height(), it.boundingBox!!.width()) }.sorted().getOrNull(lines.size / 2)}px " +
                "languages=${guesses.take(3).map { "${it.languageTag}:${it.confidence}" }}")
            try {
                translator.translate(photo, 0, Languages.AUTO, "en", { log("STATUS $it") }, { log("RECORD $it") }) { original, translated ->
                    log("READ  $original"); log("TRANS $translated")
                }
            } catch (e: Exception) { log("FAILED ${e.message?.replace("\n", " ")}") }
        }
    }

    private fun log(message: String) { Log.i("REPLAY", message) }
}
