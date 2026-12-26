package com.sagar.pagetranslator

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import io.github.yinvoker.foxlet.Foxlet
import io.github.yinvoker.foxlet.InstalledModel
import io.github.yinvoker.foxlet.LanguagePair
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** Translates sentences from one language to another, on the device. */
interface SentenceEngine {
    val name: String
    suspend fun translate(sentence: String): String
}

/**
 * The engine and models of Firefox's offline translation: clearly better than ML Kit on real pages
 * (2026-12-26). arm64 only, and it needs a few hundred MB of memory, so ML Kit remains the fallback.
 */
class FirefoxEngine private constructor(private val client: Foxlet, private val route: List<InstalledModel>) : SentenceEngine {
    override val name = "Firefox"

    override suspend fun translate(sentence: String): String =
        if (route.size == 1) client.translator.translate(sentence, route[0])
        else client.translator.translatePivot(sentence, route[0], route[1])

    companion object {
        private val lock = Mutex()
        private var client: Foxlet? = null // one per process, by the library's contract

        /** Null when this device or language pair is not supported. */
        suspend fun open(context: Context, source: String, target: String, onDownload: (String) -> Unit): FirefoxEngine? {
            if ("arm64-v8a" !in Build.SUPPORTED_ABIS) return null
            val foxlet = lock.withLock { client ?: Foxlet.create(context.applicationContext).also { client = it } }
            val direct = LanguagePair(code(source), code(target))
            val pairs = if (foxlet.models.findBundled(direct) != null) listOf(direct)
            else listOf(LanguagePair(code(source), "en"), LanguagePair("en", code(target)))
            if (pairs.any { foxlet.models.findBundled(it) == null }) return null
            return FirefoxEngine(
                foxlet,
                pairs.map { pair ->
                    foxlet.models.findUsable(pair) ?: run {
                        requireOnline(context, "${Languages.name(source)} → ${Languages.name(target)}")
                        onDownload("Downloading better ${Languages.name(source)}, first time only…")
                        foxlet.models.prepare(pair)
                    }
                },
            )
        }

        /** Frees the few hundred MB a loaded model takes; the next page loads it again. */
        suspend fun unload() {
            lock.withLock { client }?.translator?.unloadModels()
        }

        private fun code(language: String) = if (language == "zh") "zh-Hans" else language
    }
}

class MlKitEngine private constructor(source: String, target: String) : SentenceEngine {
    override val name = "ML Kit"
    private val translator = Translation.getClient(
        TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build(),
    )

    override suspend fun translate(sentence: String): String = translator.translate(sentence).await()

    companion object {
        suspend fun open(context: Context, source: String, target: String, onDownload: (String) -> Unit): MlKitEngine {
            val manager = RemoteModelManager.getInstance()
            for (language in listOf(source, target).filter { it != TranslateLanguage.ENGLISH }) { // English is built in
                val model = TranslateRemoteModel.Builder(language).build()
                if (manager.isModelDownloaded(model).await()) continue
                val name = Languages.name(language)
                requireOnline(context, name)
                onDownload("Downloading $name, first time only…")
                withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) {
                    manager.download(model, DownloadConditions.Builder().build()).await()
                    true
                } ?: throw PageException("The $name download is taking too long.\n\nCheck the Wi-Fi, then tap again.")
            }
            return MlKitEngine(source, target)
        }

        private const val DOWNLOAD_TIMEOUT_MS = 180_000L
    }
}

/** Picks the Firefox engine, or ML Kit where that cannot run. */
class Engines(private val context: Context) {
    private val prefs = context.getSharedPreferences("engine", Context.MODE_PRIVATE)

    /** Translates all [sentences] in order with one engine and says which one it was. */
    suspend fun translateAll(
        sentences: List<String>,
        source: String,
        target: String,
        onDownload: (String) -> Unit,
        record: (String) -> Unit,
        onTranslated: (index: Int, translation: String) -> Unit,
    ): String {
        var done = 0
        if (prefs.getInt(CRASHES, 0) < MAX_CRASHES) {
            try {
                FirefoxEngine.open(context, source, target, onDownload)?.let { engine ->
                    // Running out of memory in native code kills the app without an exception. The mark
                    // left behind then makes the next start count it, and after two we stop trying.
                    prefs.edit(commit = true) { putInt(CRASHES, prefs.getInt(CRASHES, 0) + 1) }
                    try {
                        while (done < sentences.size) onTranslated(done, engine.translate(sentences[done])).also { done++ }
                    } finally {
                        prefs.edit(commit = true) { putInt(CRASHES, 0) }
                    }
                    return engine.name
                }
                record("engine Firefox not available for $source to $target here")
            } catch (e: CancellationException) {
                throw e
            } catch (e: PageException) {
                throw e
            } catch (e: Exception) {
                failed(e, record)
            } catch (e: LinkageError) {
                failed(e, record)
            }
        } else {
            record("engine Firefox disabled after $MAX_CRASHES crashes")
        }
        val engine = MlKitEngine.open(context, source, target, onDownload)
        while (done < sentences.size) onTranslated(done, engine.translate(sentences[done])).also { done++ }
        return engine.name
    }

    private fun failed(e: Throwable, record: (String) -> Unit) {
        Log.e("PageTranslator", "Firefox engine failed", e)
        record("engine Firefox failed: $e")
    }

    private companion object {
        const val CRASHES = "firefoxCrashes${BuildConfig.VERSION_CODE}" // a new version gets a new chance
        const val MAX_CRASHES = 2
    }
}
