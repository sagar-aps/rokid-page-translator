package com.sagar.pagetranslator

import java.text.BreakIterator
import java.util.Locale

/** One OCR text block: its lines plus its bounding box in the photo. */
data class OcrBlock(val lines: List<String>, val left: Int, val top: Int, val right: Int, val bottom: Int)

/** Turns raw OCR blocks into paragraphs in reading order. No Android types: unit-tested on the JVM. */
object PageText {

    fun paragraphs(blocks: List<OcrBlock>, spaced: Boolean = true): List<String> {
        val texts = readingOrder(blocks)
            .map { joinLines(it.lines, spaced) }
            .filter { t -> t.count(Char::isLetter) >= 2 } // drops page numbers and specks
        val out = mutableListOf<String>()
        for (text in texts) {
            val previous = out.lastOrNull()
            // A paragraph cut by a page or column break continues in lower case.
            if (previous != null && previous.last() !in SENTENCE_END && text.first().isLowerCase()) {
                out[out.lastIndex] = joinLines(listOf(previous, text), spaced)
            } else {
                out += text
            }
        }
        return out
    }

    fun median(values: List<Float>): Float = values.sorted()[values.size / 2]

    /** Clockwise quarter turn (0, 90, 180, 270) that makes lines at these clockwise angles upright. */
    fun uprightTurn(lineAngles: List<Float>): Int {
        if (lineAngles.isEmpty()) return 0
        return Math.floorMod(-Math.round(median(lineAngles) / 90f) * 90, 360)
    }

    /** Left page (or column) top to bottom, then the right one. */
    fun readingOrder(blocks: List<OcrBlock>): List<OcrBlock> {
        class Column(var left: Int, var right: Int, val blocks: MutableList<OcrBlock>)

        val columns = mutableListOf<Column>()
        // Widest first, so that short lines and headings join the column they sit in.
        for (b in blocks.sortedByDescending { it.right - it.left }) {
            val home = columns.firstOrNull { c ->
                val overlap = minOf(c.right, b.right) - maxOf(c.left, b.left)
                overlap * 2 > b.right - b.left
            }
            if (home == null) {
                columns += Column(b.left, b.right, mutableListOf(b))
            } else {
                home.left = minOf(home.left, b.left)
                home.right = maxOf(home.right, b.right)
                home.blocks += b
            }
        }
        return columns.sortedBy { it.left }.flatMap { c -> c.blocks.sortedBy { it.top } }
    }

    /** Undoes line wrapping, including words hyphenated across lines. */
    fun joinLines(lines: List<String>, spaced: Boolean = true): String {
        val sb = StringBuilder()
        for (line in lines.map(String::trim).filter(String::isNotEmpty)) {
            val hyphenated = sb.length >= 2 && sb.last() in HYPHENS && sb[sb.length - 2].isLetter()
            when {
                hyphenated && line.first().isLowerCase() -> sb.setLength(sb.length - 1)
                hyphenated || sb.isEmpty() || !spaced -> Unit
                else -> sb.append(' ')
            }
            sb.append(line)
        }
        return sb.toString()
    }

    /** The translation model works best one sentence at a time. */
    fun sentences(paragraph: String, locale: Locale): List<String> {
        val it = BreakIterator.getSentenceInstance(locale).apply { setText(paragraph) }
        val out = mutableListOf<String>()
        var start = it.first()
        var end = it.next()
        while (end != BreakIterator.DONE) {
            paragraph.substring(start, end).trim().takeIf(String::isNotEmpty)?.let(out::add)
            start = end
            end = it.next()
        }
        return out
    }

    private const val SENTENCE_END = ".!?:;…。！？।\"»”"
    private const val HYPHENS = "-\u00AD\u2010"
}
