package com.sagar.pagetranslator

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class PageTextTest {
    /** A line of print 60 px high whose box grows with its slope, as the reader reports it. */
    private fun line(text: String, left: Int, centerY: Int, right: Int, angle: Float = 0f): OcrLine {
        val half = 30 + ((right - left) * Math.tan(Math.toRadians(Math.abs(angle.toDouble()))) / 2).toInt()
        return OcrLine(text, left, centerY - half, right, centerY + half, angle)
    }

    @Test fun joinsHyphenatedLines() {
        assertEquals("une maison", PageText.joinLines(listOf("une mai-", "son")))
        assertEquals("Jean-Pierre", PageText.joinLines(listOf("Jean-", "Pierre")))
        assertEquals("你好世界", PageText.joinLines(listOf("你好", "世界"), spaced = false))
    }

    @Test fun keepsOnlyTheMainPage() {
        val page = listOf(
            line("Le vieil homme regardait longuement la mer", 300, 700, 1770),
            line("et les bateaux qui rentraient lentement au", 300, 780, 1770),
            line("port. Il pensait à sa jeunesse et aux jours", 300, 860, 1770),
            line("de grand vent.", 300, 940, 800),
        )
        val clutter = listOf(
            line("New message received", 1600, 300, 1790), // on a screen above the page
            line("Settings", 1950, 500, 2200), // on a screen beside it
            line("nent sur la page voisine", 1900, 780, 2500), // the facing page
            line("42", 1000, 1100, 1050),
        )
        assertEquals(
            listOf("Le vieil homme regardait longuement la mer et les bateaux qui rentraient lentement au port. " +
                "Il pensait à sa jeunesse et aux jours de grand vent."),
            PageText.paragraphs(clutter + page),
        )
    }

    @Test fun putsBrokenSlopingLinesBackTogether() {
        // 5 degrees: 1470 px of width drop 128 px, more than the 80 px between lines.
        val lines = listOf(
            line("au port. Il pensait souvent", 300, 760, 1200, 5f),
            line("à la mer.", 1215, 818, 1770, 5f),
            line("Le vieil homme voyait les bateaux rentrer", 300, 700, 1770, 5f),
            line("Puis il dormait jusque tard dans la matinée", 300, 860, 1770, 5f),
        )
        assertEquals(
            listOf("Le vieil homme voyait les bateaux rentrer au port. Il pensait souvent à la mer. " +
                "Puis il dormait jusque tard dans la matinée"),
            PageText.paragraphs(lines),
        )
    }

    @Test fun startsParagraphsAtIndentsAndAfterShortLines() {
        val lines = listOf(
            line("CHAPITRE PREMIER", 850, 500, 1220),
            line("Il dormait. La nuit était tombée sur le port.", 300, 700, 1770),
            line("Le lendemain il partit de très bonne heure.", 360, 780, 1770),
            line("Personne ne le vit sortir de sa petite maison", 300, 860, 1770),
            line("bleue.", 300, 940, 500),
            line("Elle attendit longtemps devant la fenêtre", 300, 1020, 1770),
        )
        assertEquals(
            listOf(
                "CHAPITRE PREMIER",
                "Il dormait. La nuit était tombée sur le port.",
                "Le lendemain il partit de très bonne heure. Personne ne le vit sortir de sa petite maison bleue.",
                "Elle attendit longtemps devant la fenêtre",
            ),
            PageText.paragraphs(lines),
        )
    }

    @Test fun measuresLinePitch() {
        val lines = (0..9).map { line("Une ligne entière de texte", 300, 700 + 28 * it, 1770, 3f) }
        assertEquals(28f, PageText.linePitch(lines), 1f)
        assertEquals(0f, PageText.linePitch(lines.take(2)))
        assertEquals(0f, PageText.linePitch(emptyList()))
    }

    @Test fun turnsSidewaysTextUpright() {
        assertEquals(0, PageText.uprightTurn(emptyList()))
        assertEquals(0, PageText.uprightTurn(listOf(2.5f, -3f, 90f)))
        assertEquals(270, PageText.uprightTurn(listOf(88f, 91f, 90f)))
        assertEquals(90, PageText.uprightTurn(listOf(-90f)))
        assertEquals(180, PageText.uprightTurn(listOf(-179f, -178f)))
    }

    @Test fun splitsSentences() =
        assertEquals(listOf("Il dort.", "Elle lit !"), PageText.sentences("Il dort. Elle lit !", Locale.FRENCH))
}
