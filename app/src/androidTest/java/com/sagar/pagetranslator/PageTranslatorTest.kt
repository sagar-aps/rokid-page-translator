package com.sagar.pagetranslator

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.text.StaticLayout
import android.text.TextPaint
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real OCR and real translation on a drawn page. The first run needs the network. */
@RunWith(AndroidJUnit4::class)
class PageTranslatorTest {
    private val page = Bitmap.createBitmap(1500, 1100, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap).apply { drawColor(Color.WHITE); translate(100f, 100f) }
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { textSize = 44f; color = Color.BLACK }
        val text = "Le vieux pêcheur regardait la mer. Il n'avait pas pris un seul poisson depuis trois mois. " +
            "Chaque matin, un jeune garçon lui apportait du café et du pain."
        StaticLayout.Builder.obtain(text, 0, text.length, paint, 1300).build().draw(canvas)
    }

    private fun translate(photo: Bitmap, rotation: Int): String = runBlocking {
        val out = mutableListOf<String>()
        PageTranslator(ApplicationProvider.getApplicationContext())
            .translate(photo, rotation, Languages.AUTO, "en", onStatus = {}, onSentence = { _, translated, _ -> out += translated })
        out.joinToString(" ").lowercase()
    }

    private fun check(result: String) {
        println(result)
        val at = listOf("sea", "three months", "coffee", "bread").map(result::indexOf)
        assertTrue("missing or out of order: $result", -1 !in at && at == at.sorted())
    }

    @Test fun translatesFrenchPage() = check(translate(page, 0))

    private fun turned(degrees: Float) = Matrix().apply { postRotate(degrees) }
        .let { Bitmap.createBitmap(page, 0, 0, page.width, page.height, it, true) }

    @Test fun honoursCameraRotation() = check(translate(turned(270f), 90))
    @Test fun readsPageTurnedRight() = check(translate(turned(90f), 0))
    @Test fun readsPageTurnedLeft() = check(translate(turned(270f), 0))
    @Test fun readsPageUpsideDown() = check(translate(turned(180f), 0))
}
