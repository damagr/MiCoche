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
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Subir si cambia el formato, y convertir las versiones anteriores al leer.
 * 2: color del vehículo. 3: tipo. 4: km iniciales, última vez de cada intervalo y pagos.
 * Las copias anteriores no los traen y se quedan con los valores por defecto.
 */
private const val BACKUP_VERSION = 4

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
        return garage
    } catch (_: SerializationException) {
        throw ImportException("El archivo no es una copia de MiCoche o está dañado.")
    } catch (_: DateTimeException) {
        throw ImportException("La copia tiene fechas dañadas.")
    }
}

abstract class TextSerializer<T>(name: String, private val parse: (String) -> T) : KSerializer<T> {
    override val descriptor = PrimitiveSerialDescriptor("com.micoche.$name", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: T) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): T = parse(decoder.decodeString())
}

object DateSerializer : TextSerializer<LocalDate>("Date", LocalDate::parse)
object TimeSerializer : TextSerializer<LocalTime>("Time", LocalTime::parse)
object DateTimeSerializer : TextSerializer<LocalDateTime>("DateTime", LocalDateTime::parse)
