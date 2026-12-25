package com.sagar.pagetranslator

import com.google.mlkit.nl.translate.TranslateLanguage
import java.util.Locale

enum class Script { LATIN, CHINESE, JAPANESE, KOREAN, DEVANAGARI }

object Languages {
    /** Book language "auto": Latin-script OCR, then language identification. */
    const val AUTO = "auto"

    private val nonLatin = mapOf(
        "zh" to Script.CHINESE, "ja" to Script.JAPANESE, "ko" to Script.KOREAN,
        "hi" to Script.DEVANAGARI, "mr" to Script.DEVANAGARI,
    )

    /** Translatable, but ML Kit cannot read their script from a photo. */
    private val noOcr = setOf("ar", "be", "bg", "bn", "el", "fa", "gu", "he", "ka", "kn", "mk", "ru", "ta", "te", "th", "uk", "ur")

    fun script(book: String): Script = nonLatin[book] ?: Script.LATIN

    /** Chinese and Japanese lines are joined without spaces. */
    fun spaced(book: String) = book != "zh" && book != "ja"

    fun targets(): List<String> = TranslateLanguage.getAllLanguages().sortedBy(::name)

    fun books(): List<String> = listOf(AUTO) + targets().filter { it !in noOcr }

    fun name(code: String): String =
        if (code == AUTO) "Auto-detect" else Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)
}
