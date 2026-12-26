package com.sagar.pagetranslator

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Diagnosis, not a check: logs what every photo in files/replay reads as (tag REPLAY). */
@RunWith(AndroidJUnit4::class)
class ReplayTest {
    @Test fun replay() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val photos = File(context.filesDir, "replay").listFiles().orEmpty().sorted()
        assumeTrue("no photos in files/replay", photos.isNotEmpty())
        val translator = PageTranslator(context)
        for (file in photos) {
            val exif = ExifInterface(file)
            // Photos the app saved are whole; it reads only the framed part. Up to 0.3 they were already
            // zoomed; from 0.4 on, name them page_..._z<zoom>.jpg (the zoom is in the page record).
            val zoom = Regex("_z([0-9.]+)\\.jpg$").find(file.name)?.groupValues?.get(1)?.toFloat() ?: 1f
            val photo = if (file.name.startsWith("page_")) Photo(file.readBytes(), exif.rotationDegrees).page(zoom)
            else BitmapFactory.decodeFile(file.path).turned(exif.rotationDegrees)
            fun tag(name: String) = exif.getAttribute(name)
            val lines = translator.lines(translator.recognize(photo, 0, Languages.AUTO))
            val page = PageText.mainColumn(lines.map { it.first })
            log("== ${file.name} ${photo.width}x${photo.height} exposure=${tag(ExifInterface.TAG_EXPOSURE_TIME)} " +
                "iso=${tag(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)}")
            if (page.isEmpty()) continue
            val confidence = PageText.median(lines.filter { it.first in page }.map { it.second })
            log("lines=${page.size}/${lines.size} medianConfidence=$confidence pitch=${PageText.linePitch(page)}")
            for ((l, c) in lines) {
                log("LINE $c [${l.left},${l.top}][${l.right},${l.bottom}] ${l.angle} ${if (l in page) "page" else "other"} ${l.text}")
            }
            PageText.paragraphs(page).forEach { log("READ $it") }
        }
    }

    private fun log(message: String) { Log.i("REPLAY", message) }
}
