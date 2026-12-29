package com.micoche

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.io.IOException
import java.util.concurrent.ExecutionException

private fun photo(context: Context) = File(context.cacheDir, "receipts/tique.jpg")

/** Donde la cámara deja la foto. */
fun receiptPhoto(context: Context): Uri {
    val file = photo(context)
    file.parentFile!!.mkdirs()
    return FileProvider.getUriForFile(context, "${context.packageName}.files", file)
}

/** Lee el tique en el propio móvil, sin conexión, y no conserva la foto hecha con la cámara. */
fun readReceipt(context: Context, image: Uri): Receipt {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        val lines = Tasks.await(recognizer.process(InputImage.fromFilePath(context, image))).textBlocks
            .flatMap { it.lines }
            .mapNotNull { line -> line.boundingBox?.let { OcrLine(line.text, it.left, it.top, it.bottom) } }
        return parseReceipt(toRows(lines))
    } catch (e: ExecutionException) {
        throw IOException(e)
    } catch (e: SecurityException) {
        throw IOException(e)
    } finally {
        recognizer.close()
        photo(context).delete()
    }
}
