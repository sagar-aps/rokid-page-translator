package com.sagar.pagetranslator

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class PageTextTest {
    private fun block(text: String, left: Int, top: Int, right: Int) =
        OcrBlock(text.split("\n"), left, top, right, top + 50)

    @Test fun joinsHyphenatedLines() {
        assertEquals("une maison", PageText.joinLines(listOf("une mai-", "son")))
        assertEquals("Jean-Pierre", PageText.joinLines(listOf("Jean-", "Pierre")))
        assertEquals("你好世界", PageText.joinLines(listOf("你好", "世界"), spaced = false))
    }

    @Test fun readsLeftPageBeforeRight() {
        val blocks = listOf(
            block("Right top.", 1100, 100, 2000), block("Left bottom.", 100, 500, 980),
            block("Left top.", 110, 100, 1000), block("Right bottom.", 1110, 500, 1990),
            block("Heading", 400, 20, 700),
        )
        assertEquals(
            listOf("Heading", "Left top.", "Left bottom.", "Right top.", "Right bottom."),
            PageText.paragraphs(blocks),
        )
    }

    @Test fun mergesParagraphCutByPageBreakAndDropsPageNumber() {
        val blocks = listOf(
            block("Il marchait vers la", 100, 500, 900), block("42", 450, 900, 500),
            block("mer. Puis il dort.", 1100, 100, 1900),
        )
        assertEquals(listOf("Il marchait vers la mer. Puis il dort."), PageText.paragraphs(blocks))
    }

    @Test fun splitsSentences() =
        assertEquals(listOf("Il dort.", "Elle lit !"), PageText.sentences("Il dort. Elle lit !", Locale.FRENCH))

    @Test fun turnsSidewaysTextUpright() {
        assertEquals(0, PageText.uprightTurn(emptyList()))
        assertEquals(0, PageText.uprightTurn(listOf(2.5f, -3f, 90f)))
        assertEquals(270, PageText.uprightTurn(listOf(88f, 91f, 90f)))
        assertEquals(90, PageText.uprightTurn(listOf(-90f)))
        assertEquals(180, PageText.uprightTurn(listOf(-179f, -178f)))
    }
}
