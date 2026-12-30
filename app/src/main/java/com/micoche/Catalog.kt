package com.micoche

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer

private const val CATALOG_URL = "https://raw.githubusercontent.com/damagr/MiCoche/main/modelos/"
// Es un archivo pequeño: se mira a menudo para que un coche recién añadido salga enseguida.
private const val CATALOG_AGE_MS = 5 * 60 * 1000L

private val json = Json { ignoreUnknownKeys = true }

/** Un coche del catálogo de GitHub (carpeta modelos). El formato se explica en modelos/README.md. */
@Serializable
data class CatalogModel(
    val id: String,
    @SerialName("coche") val car: String,
    @SerialName("coincide") val pattern: String,
    @SerialName("desde") val from: Int,
    @SerialName("hasta") val to: Int = Int.MAX_VALUE,
    @SerialName("tipo") val type: String? = null,
    /** Nombre de [VehicleType]; solo para la galería. */
    @SerialName("carroceria") val body: String? = null,
    @SerialName("ejes") val axes: List<Double>,
    val sha256: String,
    @SerialName("titulo") val title: String,
    @SerialName("autor") val author: String,
)

private val VALID_ID = Regex("[a-z0-9-]+")
private val ACCENTS = Regex("\\p{Mn}+")

fun parseCatalog(text: String): List<CatalogModel> =
    json.decodeFromString<List<CatalogModel>>(text).filter { VALID_ID.matches(it.id) && it.axes.size == 5 }

private fun plain(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(ACCENTS, "")

/** El modelo de la generación del coche. Sin año no se sabe cuál es: se toma la más reciente. */
fun List<CatalogModel>.match(vehicle: Vehicle): CatalogModel? {
    if (vehicle.type == VehicleType.MOTORCYCLE) return null
    val name = plain("${vehicle.make} ${vehicle.model}")
    return filter {
        (it.type == null || it.type == vehicle.type.name) &&
            (vehicle.year == null || vehicle.year in it.from..it.to) && Regex(it.pattern).containsMatchIn(name)
    }.maxByOrNull { it.from }
}

/** El modelo que se enseña: el elegido a mano o, si no hay, el que corresponde. Null si es uno genérico. */
fun List<CatalogModel>.shownFor(vehicle: Vehicle): CatalogModel? = when {
    vehicle.look == null -> match(vehicle)
    vehicle.look == vehicle.generic() -> null
    else -> find { it.id == vehicle.look } ?: match(vehicle)
}

/** Modelo sin marca: el elegido a mano o el del tipo de vehículo. */
fun Vehicle.generic() = VehicleType.entries.find { it.file == look }?.file ?: type.file

/** Para elegir: los de la misma marca o, si no hay, los del mismo tipo. El que corresponde va primero. */
fun List<CatalogModel>.gallery(vehicle: Vehicle): List<CatalogModel> {
    if (vehicle.type == VehicleType.MOTORCYCLE) return emptyList()
    val words = plain("${vehicle.make} ${vehicle.model}").split(' ').map { if (it == "vw") "volkswagen" else it }
    val sameMake = filter { plain(it.car).substringBefore(' ') in words }
    return (listOfNotNull(match(vehicle)) + sameMake.ifEmpty { filter { it.body == vehicle.type.name } }).distinct()
}

/** Los modelos se bajan una vez de GitHub y se quedan en el móvil. Sin conexión se usa lo que haya. */
class Catalog(context: Context) {
    val dir = File(context.noBackupFilesDir, "modelos").apply { mkdirs() }
    private val index = File(dir, "catalogo.json")
    private val appUpdated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime

    fun saved(): List<CatalogModel> = runCatching { parseCatalog(index.readText()) }.getOrDefault(emptyList())

    private fun file(model: CatalogModel) = File(dir, "${model.id}.glb")

    private fun isSaved(model: CatalogModel) = file(model).let { it.exists() && sha256(it.readBytes()) == model.sha256 }

    /** El modelo del coche si ya está en el móvil. */
    suspend fun local(vehicle: Vehicle) = withContext(Dispatchers.IO) { saved().shownFor(vehicle)?.takeIf(::isSaved) }

    /** El modelo del coche, bajándolo si hace falta. Null si no está en el catálogo o no se ha podido bajar. */
    suspend fun fetch(vehicle: Vehicle): CatalogModel? = withContext(Dispatchers.IO) {
        models().shownFor(vehicle)?.takeIf { model ->
            isSaved(model) || runCatching {
                val bytes = download("${model.id}.glb")
                check(sha256(bytes) == model.sha256)
                save(file(model), bytes)
            }.isSuccess
        }
    }

    /** Todos los del catálogo, actualizado si toca. */
    suspend fun models(): List<CatalogModel> = withContext(Dispatchers.IO) {
        val read = index.lastModified()
        if (read < appUpdated || System.currentTimeMillis() - read > CATALOG_AGE_MS) runCatching {
            val text = download("catalogo.json")
            parseCatalog(text.decodeToString()) // si no se entiende, se conserva el anterior
            save(index, text)
        }
        saved()
    }

    /** Imagen pequeña del modelo, que también se baja una vez. */
    suspend fun thumbnail(model: CatalogModel): Bitmap? = withContext(Dispatchers.IO) {
        val file = File(dir, "${model.id}-${model.sha256.take(8)}.webp")
        if (!file.exists()) runCatching { save(file, download("miniaturas/${model.id}.webp")) }
        BitmapFactory.decodeFile(file.path)
    }

    private fun download(name: String) = openUrl(CATALOG_URL + name).inputStream.use { it.readBytes() }

    /** Primero a otro archivo, para que un corte no deje uno a medias. */
    private fun save(file: File, bytes: ByteArray) {
        val part = File.createTempFile("bajando", null, dir)
        part.writeBytes(bytes)
        check(part.renameTo(file))
    }
}

fun sha256(bytes: ByteArray) =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
