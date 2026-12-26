package com.sagar.pagetranslator

import java.text.BreakIterator
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tan

/** One line as the reader found it: text, bounding box and clockwise angle in degrees. */
data class OcrLine(
    val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int, val angle: Float = 0f,
) {
    val width get() = right - left
    val centerX get() = (left + right) / 2.0
    val centerY get() = (top + bottom) / 2.0
}

/** Turns raw OCR lines into the page's paragraphs. No Android types: unit-tested on the JVM. */
object PageText {

    /** The text of the one page in the photo, without the facing page or whatever else is in view. */
    fun paragraphs(lines: List<OcrLine>, spaced: Boolean = true): List<String> =
        toParagraphs(rows(mainColumn(lines)), spaced).filter { t -> t.count(Char::isLetter) >= 2 }

    /** The column of text with the most letters, minus stray text that merely overlaps it. */
    fun mainColumn(lines: List<OcrLine>): List<OcrLine> {
        class Column(var left: Int, var right: Int, val lines: MutableList<OcrLine>)

        val columns = mutableListOf<Column>()
        // Widest first, so that short lines and headings join the column they sit in.
        for (line in lines.filter { it.width > 0 }.sortedByDescending { it.width }) {
            val home = columns.firstOrNull { c -> overlap(c.left, c.right, line) * 2 > line.width }
            if (home == null) columns += Column(line.left, line.right, mutableListOf(line)) else home.lines += line
        }
        val main = columns.maxByOrNull { c -> c.lines.sumOf { l -> l.text.count(Char::isLetter) } }?.lines ?: return emptyList()

        val body = main.filter { it.width >= main.maxOf(OcrLine::width) * FULL_LINE }
        val left = median(body.map { it.left.toFloat() })
        val right = median(body.map { it.right.toFloat() })
        val width = right - left
        return main.filter { line ->
            line in body ||
                abs(line.left - left) < width * 0.2 || // ends or starts a paragraph
                abs(line.centerX - (left + right) / 2) < width * 0.1 || // a heading
                main.any { it !== line && continues(it, line, width) } // rest of a line read in two pieces
        }
    }

    private fun overlap(left: Int, right: Int, line: OcrLine) = minOf(right, line.right) - maxOf(left, line.left)

    private fun continues(first: OcrLine, second: OcrLine, columnWidth: Float): Boolean {
        val gap = second.left - first.right
        return abs(gap) < columnWidth * 0.06 && abs(heightAt(first, first.right) - heightAt(second, second.left)) < pitchOf(first, second) / 2
    }

    /** Height of a sloping line at [x]. */
    private fun heightAt(line: OcrLine, x: Int) = line.centerY + (x - line.centerX) * tan(Math.toRadians(line.angle.toDouble()))

    /** Print height of the lines without the part of the box that is only slope. */
    private fun pitchOf(vararg lines: OcrLine) = lines.minOf {
        (it.bottom - it.top - it.width * abs(tan(Math.toRadians(it.angle.toDouble())))).coerceAtLeast(10.0)
    } * 1.5

    /** Top to bottom; pieces of one printed line are put back together, left to right. */
    private fun rows(lines: List<OcrLine>): List<OcrLine> {
        val width = lines.maxOfOrNull(OcrLine::width)?.toFloat() ?: return emptyList()
        val pieces = lines.toMutableList()
        while (true) {
            val (a, b) = pieces.firstNotNullOfOrNull { a ->
                pieces.firstOrNull { b -> a !== b && b.left > a.left && continues(a, b, width) }?.let { a to it }
            } ?: break
            pieces -= listOf(a, b)
            pieces += OcrLine(
                "${a.text} ${b.text}", a.left, minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom),
                (a.angle * a.width + b.angle * b.width) / (a.width + b.width),
            )
        }
        val middle = median(pieces.map { it.centerX.toFloat() }).roundToInt()
        return pieces.sortedBy { heightAt(it, middle) }
    }

    private fun toParagraphs(rows: List<OcrLine>, spaced: Boolean): List<String> {
        val paragraphs = mutableListOf<MutableList<String>>()
        rows.forEachIndexed { i, row ->
            val previous = rows.getOrNull(i - 1)
            val near = rows.subList(maxOf(0, i - 2), minOf(rows.size, i + 3))
            val indent = row.left - median(near.map { it.left.toFloat() })
            val starts = previous == null ||
                (previous.text.trimEnd().last() in SENTENCE_END && indent > pitchOf(row) * 0.3) ||
                previous.width < near.maxOf(OcrLine::width) * FULL_LINE && !row.text.first().isLowerCase()
            if (starts) paragraphs += mutableListOf(row.text) else paragraphs.last() += row.text
        }
        return paragraphs.map { joinLines(it, spaced) }
    }

    /** Typical distance between printed lines, in photo pixels: how much detail each letter got. */
    fun linePitch(lines: List<OcrLine>): Float {
        val body = lines.filter { it.width >= (lines.maxOfOrNull(OcrLine::width) ?: 0) * FULL_LINE }
        if (body.size < 4) return 0f
        val middle = median(body.map { it.centerX.toFloat() }).roundToInt()
        return median(body.map { heightAt(it, middle).toFloat() }.sorted().zipWithNext { a, b -> b - a })
    }

    fun median(values: List<Float>): Float = values.sorted()[values.size / 2]

    /** Clockwise quarter turn (0, 90, 180, 270) that makes lines at these clockwise angles upright. */
    fun uprightTurn(lineAngles: List<Float>): Int {
        if (lineAngles.isEmpty()) return 0
        return Math.floorMod(-Math.round(median(lineAngles) / 90f) * 90, 360)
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

    /** Lines at least this share of the widest one count as full lines of the page. */
    private const val FULL_LINE = 0.7
    private const val SENTENCE_END = ".!?:;…。！？।\"»”"
    private const val HYPHENS = "-\u00AD\u2010"
}
