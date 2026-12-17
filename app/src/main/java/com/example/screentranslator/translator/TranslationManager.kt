package com.example.screentranslator.translator

import android.graphics.Bitmap
import android.util.LruCache
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

class TranslationManager : AutoCloseable {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val translator = Translation.getClient(
        TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.HINDI)
            .build()
    )
    private val cache = LruCache<String, String>(100)

    suspend fun downloadModel() {
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
    }

    suspend fun recognize(bitmap: Bitmap) =
        recognizer.process(InputImage.fromBitmap(bitmap, 0)).await().textBlocks

    suspend fun translate(text: String): String {
        cache.get(text)?.let { return it }
        downloadModel()
        return translator.translate(text).await().also { cache.put(text, it) }
    }

    override fun close() {
        recognizer.close()
        translator.close()
    }
}
