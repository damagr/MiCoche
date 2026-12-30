package com.micoche

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer

private const val CATALOG_URL = "https://raw.githubusercontent.com/damagr/MiCoche/main/modelos/"
private const val CATALOG_AGE_MS = 24 * 60 * 60 * 1000L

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
    @SerialName("ejes") val axes: List<Double>,
    val sha256: String,
    @SerialName("titulo") val title: String,
    @SerialName("autor") val author: String,
)

private val VALID_ID = Regex("[a-z0-9-]+")
private val ACCENTS = Regex("\\p{Mn}+")

fun parseCatalog(text: String): List<CatalogModel> =
    json.decodeFromString<List<CatalogModel>>(text).filter { VALID_ID.matches(it.id) && it.axes.size == 5 }

/** El modelo de la generación del coche. Sin año no se sabe cuál es: se toma la más reciente. */
fun List<CatalogModel>.match(vehicle: Vehicle): CatalogModel? {
    if (vehicle.type == VehicleType.MOTORCYCLE) return null
    val name = Normalizer.normalize("${vehicle.make} ${vehicle.model}".lowercase(), Normalizer.Form.NFD).replace(ACCENTS, "")
    return filter {
        (it.type == null || it.type == vehicle.type.name) &&
            (vehicle.year == null || vehicle.year in it.from..it.to) && Regex(it.pattern).containsMatchIn(name)
    }.maxByOrNull { it.from }
}

/** Los modelos se bajan una vez de GitHub y se quedan en el móvil. Sin conexión se usa lo que haya. */
class Catalog(context: Context) {
    val dir = File(context.noBackupFilesDir, "modelos").apply { mkdirs() }
    private val index = File(dir, "catalogo.json")

    fun saved(): List<CatalogModel> = runCatching { parseCatalog(index.readText()) }.getOrDefault(emptyList())

    private fun file(model: CatalogModel) = File(dir, "${model.id}.glb")

    private fun isSaved(model: CatalogModel) = file(model).let { it.exists() && sha256(it.readBytes()) == model.sha256 }

    /** El modelo del coche si ya está en el móvil. */
    suspend fun local(vehicle: Vehicle) = withContext(Dispatchers.IO) { saved().match(vehicle)?.takeIf(::isSaved) }

    /** El modelo del coche, bajándolo si hace falta. Null si no está en el catálogo o no se ha podido bajar. */
    suspend fun fetch(vehicle: Vehicle): CatalogModel? = withContext(Dispatchers.IO) {
        if (System.currentTimeMillis() - index.lastModified() > CATALOG_AGE_MS) runCatching {
            val text = download("catalogo.json")
            parseCatalog(text.decodeToString()) // si no se entiende, se conserva el anterior
            save(index, text)
        }
        saved().match(vehicle)?.takeIf { model ->
            isSaved(model) || runCatching {
                val bytes = download("${model.id}.glb")
                check(sha256(bytes) == model.sha256)
                save(file(model), bytes)
            }.isSuccess
        }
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
