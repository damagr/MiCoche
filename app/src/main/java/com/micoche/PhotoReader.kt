package com.micoche

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.io.IOException
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.ExecutionException
import kotlin.math.roundToInt

private const val TEXT_SIZE = 5_000
private const val INVOICE_SIZE = 3_000
private const val MAX_PAGES = 5
private const val SEGMENTS_SIZE = 2_000f

private fun folder(context: Context) = File(context.cacheDir, "receipts")

/** Donde la cámara deja la foto número [index]. */
fun cameraPhoto(context: Context, index: Int): Uri {
    val folder = folder(context)
    folder.mkdirs()
    return FileProvider.getUriForFile(context, "${context.packageName}.files", File(folder, "$index.jpg"))
}

/** Las fotos hechas desde la app no se conservan. */
fun deleteCameraPhotos(context: Context) {
    folder(context).listFiles()?.forEach { it.delete() }
}

/**
 * Lee en el propio móvil, sin conexión, fotos del surtidor, del tique o del cuadro, en cualquier orden.
 * [lastKm] da los km del último repostaje hasta una fecha.
 */
fun readPhotos(context: Context, images: List<Uri>, lastKm: (LocalDate) -> Int?): PhotoData {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        return images.fold(PhotoData()) { data, image ->
            val photo = loadPhoto(context, image, TEXT_SIZE)
            val lines = recognizer.read(photo)
            val date = data.date ?: photo.date
            if (isPump(lines)) {
                val receipt = readPump(photo, lines)
                data.copy(receipt = data.receipt?.takeIf { it.isSure } ?: receipt, date = receipt.date ?: date)
            } else {
                data.copy(km = data.km ?: parseDashboard(toRows(lines), lastKm(date ?: LocalDate.now())), date = date)
            }
        }
    } catch (e: ExecutionException) {
        throw IOException(e)
    } catch (e: SecurityException) {
        throw IOException(e)
    } finally {
        recognizer.close()
    }
}

/** Lee la factura de un taller, en foto o PDF, y guarda sus páginas como imágenes. Devuelve también sus nombres. */
fun readInvoice(context: Context, file: Uri, today: LocalDate): Pair<Invoice, List<String>> {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        val pages = if (context.contentResolver.getType(file) == "application/pdf") pdfPages(context, file)
        else sequenceOf(loadPhoto(context, file, TEXT_SIZE))
        val rows = mutableListOf<String>()
        val names = pages.map { page ->
            val name = savePhoto(context, page)
            // Si no se puede leer, al menos queda adjunta.
            rows += try {
                toRows(recognizer.read(page))
            } catch (_: ExecutionException) {
                emptyList()
            } catch (_: OutOfMemoryError) {
                emptyList()
            }
            name
        }.toList()
        return parseInvoice(rows, today) to names
    } catch (e: SecurityException) { // también los PDF con contraseña
        throw IOException(e)
    } finally {
        recognizer.close()
    }
}

/** De una en una, para no tener todas en memoria. */
private fun pdfPages(context: Context, file: Uri) = sequence {
    // El lector de PDF necesita un archivo de verdad, y los de la nube no lo son.
    val copy = File.createTempFile("factura", ".pdf", context.cacheDir)
    try {
        val input = context.contentResolver.openInputStream(file) ?: throw IOException("No se puede abrir el PDF")
        input.use { from -> copy.outputStream().use { from.copyTo(it) } }
        ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { pdf ->
                for (i in 0 until minOf(pdf.pageCount, MAX_PAGES)) {
                    val bitmap = pdf.openPage(i).use { page ->
                        val scale = INVOICE_SIZE.toFloat() / maxOf(page.width, page.height)
                        createBitmap((page.width * scale).roundToInt(), (page.height * scale).roundToInt()).also {
                            it.eraseColor(Color.WHITE)
                            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        }
                    }
                    yield(Photo(bitmap, 0, null))
                }
            }
        }
    } finally {
        copy.delete()
    }
}

/** [rotation]: grados que hay que girar [bitmap] para verlo derecho. */
class Photo(val bitmap: Bitmap, val rotation: Int, val date: LocalDate?)

/** Los lados no pasan de [maxSize]. */
fun loadPhoto(context: Context, image: Uri, maxSize: Int): Photo {
    fun open() = context.contentResolver.openInputStream(image) ?: throw IOException("No se puede abrir la foto")
    val exif = open().use { ExifInterface(it) }
    val rotation = when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }
    val date = exif.date() ?: galleryDate(context, image)
    // Las fotos de 50 megapíxeles no caben en memoria.
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, options) }
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > maxSize) options.inSampleSize *= 2
    options.inJustDecodeBounds = false
    while (true) {
        try {
            val bitmap = open().use { BitmapFactory.decodeStream(it, null, options) } ?: throw IOException("No es una imagen")
            return Photo(bitmap, rotation, date)
        } catch (e: OutOfMemoryError) {
            if (options.inSampleSize >= 16) throw IOException(e)
            options.inSampleSize *= 2 // más pequeña, a ver si cabe
        }
    }
}

private fun ExifInterface.date() = try {
    getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.let { LocalDate.parse(it.take(10), DateTimeFormatter.ofPattern("uuuu:MM:dd")) }
} catch (_: DateTimeException) {
    null
}

/** La fecha que da la galería, para las fotos que han perdido la suya al enviarlas. */
private fun galleryDate(context: Context, image: Uri): LocalDate? = try {
    context.contentResolver.query(image, arrayOf(MediaStore.MediaColumns.DATE_TAKEN), null, null, null)?.use {
        // La foto recién hecha con la cámara no está en la galería y viene sin esa columna.
        val column = it.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
        if (column >= 0 && it.moveToFirst() && !it.isNull(column) && it.getLong(column) > 0) {
            Instant.ofEpochMilli(it.getLong(column)).atZone(ZoneId.systemDefault()).toLocalDate()
        } else {
            null
        }
    }
} catch (_: RuntimeException) {
    null // Cada aplicación de fotos responde a su manera, y sin la fecha se puede seguir.
}

private fun TextRecognizer.read(photo: Photo) =
    Tasks.await(process(InputImage.fromBitmap(photo.bitmap, photo.rotation))).textBlocks.flatMap { it.lines }
        .mapNotNull { line -> line.boundingBox?.let { OcrLine(line.text, it.left, it.top, it.bottom, it.right, line.angle) } }

private fun readPump(photo: Photo, lines: List<OcrLine>): Receipt {
    val text = parseReceipt(toRows(lines))
    if (text.isSure) return text
    val bitmap = photo.bitmap
    val scale = minOf(1f, SEGMENTS_SIZE / maxOf(bitmap.width, bitmap.height))
    val matrix = Matrix().apply {
        postScale(scale, scale)
        postRotate(photo.rotation.toFloat())
    }
    val numbers = readSegments(gray(Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)))
    val pump = parsePump(
        numbers, lines.map { OcrLine(it.text, (it.left * scale).roundToInt(), (it.top * scale).roundToInt(), (it.bottom * scale).roundToInt()) },
    )
    return if (pump.isEmpty) text else pump.copy(date = text.date)
}

private fun gray(bitmap: Bitmap): Gray {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    for (i in pixels.indices) {
        val color = pixels[i]
        pixels[i] = ((color shr 16 and 255) * 299 + (color shr 8 and 255) * 587 + (color and 255) * 114) / 1000
    }
    return Gray(bitmap.width, bitmap.height, pixels)
}
