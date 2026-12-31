@file:UseSerializers(DateSerializer::class, TimeSerializer::class, DateTimeSerializer::class)

package com.micoche

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Subir si cambia el formato, y convertir las versiones anteriores al leer.
 * 2: color del vehículo. 3: tipo. 4: km iniciales, última vez de cada intervalo y pagos. 5: imágenes del historial.
 * 6: modelo 3D elegido. 7: lo que va en la misma factura. 8: eléctricos e híbridos enchufables.
 * Las copias anteriores no los traen y se quedan con los valores por defecto.
 */
private const val BACKUP_VERSION = 8

@Serializable
private data class Version(val app: String, val version: Int)

@Serializable
private data class Backup(val app: String, val version: Int, val garage: Garage)

private val json = Json {
    prettyPrint = true
    encodeDefaults = true
}
private val lenient = Json { ignoreUnknownKeys = true }

fun writeBackup(garage: Garage): String = json.encodeToString(Backup("MiCoche", BACKUP_VERSION, garage))

fun readBackup(text: String): Garage {
    try {
        val header = lenient.decodeFromString<Version>(text)
        if (header.app != "MiCoche") throw ImportException("El archivo no es una copia de MiCoche.")
        if (header.version > BACKUP_VERSION) {
            throw ImportException("La copia es de una versión más nueva de MiCoche. Actualiza la app.")
        }
        val garage = json.decodeFromString<Backup>(text).garage
        val ids = garage.vehicles.map { it.id }.toSet()
        val owners = garage.refuels.map { it.vehicleId } + garage.services.map { it.vehicleId } +
            garage.plans.map { it.vehicleId } + garage.deadlines.map { it.vehicleId } + garage.parkings.map { it.vehicleId }
        if (!ids.containsAll(owners)) throw ImportException("La copia está incompleta: hay datos sin vehículo.")
        // Los nombres se usan como rutas: no pueden salirse de la carpeta de fotos.
        if (!garage.services.all { service -> service.photos.all(PHOTO_NAME::matches) }) {
            throw ImportException("La copia tiene imágenes dañadas.")
        }
        return garage.copy(services = linkInvoices(garage.services))
    } catch (_: SerializationException) {
        throw ImportException("El archivo no es una copia de MiCoche o está dañado.")
    } catch (_: DateTimeException) {
        throw ImportException("La copia tiene fechas dañadas.")
    }
}

private val PHOTO_NAME = Regex("[0-9a-f-]{36}\\.jpg")
private const val DATA_ENTRY = "micoche.json"
private const val PHOTO_ENTRY = "fotos/"

/** Un zip con los datos y las imágenes. */
fun writeArchive(output: OutputStream, garage: Garage, photos: File) = ZipOutputStream(output).use { zip ->
    zip.putNextEntry(ZipEntry(DATA_ENTRY))
    zip.write(writeBackup(garage).toByteArray())
    garage.services.flatMap { it.photos }.distinct().map { File(photos, it) }.filter { it.exists() }.forEach { photo ->
        zip.putNextEntry(ZipEntry(PHOTO_ENTRY + photo.name))
        photo.inputStream().use { it.copyTo(zip) }
    }
}

/** Lee un zip o una copia antigua, que era solo el JSON. Las imágenes que falten en [photos] se añaden ya. */
fun readArchive(input: InputStream, photos: File): Garage {
    val data = input.buffered()
    data.mark(2)
    val isZip = data.read() == 'P'.code && data.read() == 'K'.code
    data.reset()
    if (!isZip) return readBackup(data.reader().readText())
    var garage: Garage? = null
    try {
        val zip = ZipInputStream(data)
        generateSequence { zip.nextEntry }.forEach { entry ->
            val name = entry.name.removePrefix(PHOTO_ENTRY)
            when {
                entry.name == DATA_ENTRY -> garage = readBackup(zip.readBytes().decodeToString())
                PHOTO_NAME.matches(name) && !File(photos, name).exists() -> {
                    val partial = File(photos, "$name.tmp")
                    partial.outputStream().use { zip.copyTo(it) }
                    partial.renameTo(File(photos, name))
                }
            }
        }
    } catch (_: ZipException) {
        throw ImportException("La copia está dañada.")
    } catch (_: EOFException) {
        throw ImportException("La copia está incompleta.")
    }
    val found = garage ?: throw ImportException("El archivo no es una copia de MiCoche.")
    return found.copy(
        services = found.services.map { service -> service.copy(photos = service.photos.filter { File(photos, it).exists() }) },
    )
}

abstract class TextSerializer<T>(name: String, private val parse: (String) -> T) : KSerializer<T> {
    override val descriptor = PrimitiveSerialDescriptor("com.micoche.$name", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: T) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): T = parse(decoder.decodeString())
}

object DateSerializer : TextSerializer<LocalDate>("Date", LocalDate::parse)
object TimeSerializer : TextSerializer<LocalTime>("Time", LocalTime::parse)
object DateTimeSerializer : TextSerializer<LocalDateTime>("DateTime", LocalDateTime::parse)
