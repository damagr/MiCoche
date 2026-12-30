package com.micoche

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.UUID

private const val PHOTO_SIZE = 2_000
private const val THUMBNAIL_SIZE = 300
private const val MAX_PICKED = 10
private const val DAY = 24 * 60 * 60 * 1000L

/** La cámara deja aquí su foto; los números bajos son de los repostajes. */
private const val CAMERA_INDEX = 10

/** Fuera de la copia automática de Android: tiene un límite de 25 MB y, si se pasa, no se guardaría nada. */
fun photoFolder(context: Context) = File(context.noBackupFilesDir, "fotos").apply { mkdirs() }

/** Guarda una copia derecha y reducida, que se conserva aunque se borre la de la galería. Devuelve su nombre. */
fun savePhoto(context: Context, image: Uri): String {
    try {
        return savePhoto(context, loadPhoto(context, image, 2 * PHOTO_SIZE))
    } catch (e: SecurityException) {
        throw IOException(e)
    }
}

fun savePhoto(context: Context, photo: Photo): String {
    val bitmap = photo.bitmap
    val scale = minOf(1f, PHOTO_SIZE.toFloat() / maxOf(bitmap.width, bitmap.height))
    val matrix = Matrix().apply {
        postScale(scale, scale)
        postRotate(photo.rotation.toFloat())
    }
    val name = "${UUID.randomUUID()}.jpg"
    File(photoFolder(context), name).outputStream().use {
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).compress(Bitmap.CompressFormat.JPEG, 85, it)
    }
    return name
}

/** Borra las que ya no usa nadie. Las recientes no: pueden ser de un formulario o una copia a medias. */
fun deleteUnusedPhotos(folder: File, garage: Garage, now: Long = System.currentTimeMillis()) {
    val used = garage.services.flatMap { it.photos }.toSet()
    folder.listFiles()?.filter { it.name !in used && now - it.lastModified() > DAY }?.forEach { it.delete() }
}

private fun decode(file: File, size: Int): ImageBitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, options)
    options.inSampleSize = 1
    while (minOf(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= size) options.inSampleSize *= 2
    options.inJustDecodeBounds = false
    return BitmapFactory.decodeFile(file.path, options)?.asImageBitmap()
}

@Composable
private fun rememberPhoto(name: String, size: Int): ImageBitmap? {
    val context = LocalContext.current
    return produceState<ImageBitmap?>(null, name, size) {
        value = withContext(Dispatchers.IO) { decode(File(photoFolder(context), name), size) }
    }.value
}

/** Miniaturas; al tocar una se ve entera. */
@Composable
fun PhotoStrip(photos: List<String>, size: Dp, onRemove: ((String) -> Unit)? = null) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        photos.forEachIndexed { i, name ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(size).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable(onClickLabel = "Ver la imagen ${i + 1}") { open = name },
                ) {
                    rememberPhoto(name, THUMBNAIL_SIZE)?.let {
                        Image(it, "Imagen ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                }
                if (onRemove != null) IconButton({ onRemove(name) }) { AppIcon(R.drawable.ic_delete, "Quitar la imagen ${i + 1}") }
            }
        }
    }
    open?.let { PhotoViewer(it) { open = null } }
}

@Composable
private fun PhotoViewer(name: String, onClose: () -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
                detectTransformGestures { _, pan, change, _ ->
                    zoom = (zoom * change).coerceIn(1f, 6f)
                    val x = size.width * (zoom - 1) / 2
                    val y = size.height * (zoom - 1) / 2
                    offset = Offset((offset.x + pan.x).coerceIn(-x, x), (offset.y + pan.y).coerceIn(-y, y))
                }
            },
        ) {
            rememberPhoto(name, PHOTO_SIZE)?.let {
                Image(
                    it, "Imagen ampliada",
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = offset.x
                        translationY = offset.y
                    },
                )
            }
            TextButton(onClose, Modifier.align(Alignment.TopEnd).safeDrawingPadding()) { Text("Cerrar") }
        }
    }
}

/** Botones para rellenar un mantenimiento con su factura. [onBusy] avisa mientras se lee. */
@Composable
fun InvoicePicker(onBusy: (Boolean) -> Unit, onRead: (Invoice, List<String>) -> String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf("") }

    fun read(file: Uri) {
        busy = true
        onBusy(true)
        scope.launch {
            status = try {
                val (invoice, photos) = withContext(Dispatchers.IO) {
                    readInvoice(context, file, LocalDate.now()).also { deleteCameraPhotos(context) }
                }
                onRead(invoice, photos)
            } catch (_: IOException) {
                "No se ha podido abrir la factura."
            }
            busy = false
            onBusy(false)
        }
    }

    val document = rememberLauncherForActivityResult(OpenDocument()) { it?.let(::read) }
    val gallery = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let(::read) }
    val camera = rememberLauncherForActivityResult(TakePicture()) { if (it) read(cameraPhoto(context, CAMERA_INDEX)) }

    SectionTitle("Rellenar con la factura")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            {
                try {
                    camera.launch(cameraPhoto(context, CAMERA_INDEX))
                } catch (_: ActivityNotFoundException) {
                    status = "No hay ninguna aplicación de cámara."
                }
            },
            Modifier.weight(1f), enabled = !busy,
        ) {
            AppIcon(R.drawable.ic_camera, null)
            Text("Foto", Modifier.padding(start = 8.dp))
        }
        OutlinedButton(
            { gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, Modifier.weight(1f), enabled = !busy,
        ) { Text("Galería", maxLines = 1) }
        OutlinedButton({ document.launch(arrayOf("application/pdf")) }, Modifier.weight(1f), enabled = !busy) { Text("PDF") }
    }
    Text(
        if (busy) "Leyendo la factura…" else status.ifEmpty { "Se lee en el móvil, sin enviarla a ningún sitio. Quedará adjunta." },
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
    )
}

/** Imágenes de un formulario, de la cámara o de la galería. [onBusy] avisa mientras se copian. */
@Composable
fun PhotoPicker(photos: List<String>, onBusy: (Boolean) -> Unit, onChange: (List<String>) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    fun add(images: List<Uri>) {
        if (images.isEmpty()) return
        busy = true
        onBusy(true)
        error = ""
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                images.mapNotNull {
                    try {
                        savePhoto(context, it)
                    } catch (_: IOException) {
                        null
                    }
                }.also { deleteCameraPhotos(context) }
            }
            if (added.size < images.size) error = "Alguna imagen no se ha podido abrir."
            onChange(photos + added)
            busy = false
            onBusy(false)
        }
    }

    val gallery = rememberLauncherForActivityResult(PickMultipleVisualMedia(MAX_PICKED), ::add)
    val camera = rememberLauncherForActivityResult(TakePicture()) { if (it) add(listOf(cameraPhoto(context, CAMERA_INDEX))) }

    SectionTitle("Imágenes")
    if (photos.isNotEmpty()) PhotoStrip(photos, 96.dp) { onChange(photos - it) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            {
                try {
                    camera.launch(cameraPhoto(context, CAMERA_INDEX))
                } catch (_: ActivityNotFoundException) {
                    error = "No hay ninguna aplicación de cámara."
                }
            },
            Modifier.weight(1f), enabled = !busy,
        ) {
            AppIcon(R.drawable.ic_camera, null)
            Text("Hacer foto", Modifier.padding(start = 8.dp))
        }
        OutlinedButton(
            { gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, Modifier.weight(1f), enabled = !busy,
        ) { Text("Galería") }
    }
    Text(
        error.ifEmpty { if (busy) "Guardando…" else "La factura, la pieza cambiada… Se guardan en la app y en la copia de seguridad." },
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
    )
}
