package com.micoche

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime

/** Los repostajes llevan vehicleId = 0 hasta que se guardan. */
@Serializable
data class FuelioExport(val vehicle: Vehicle, val refuels: List<Refuel>)

/** El mensaje se enseña al usuario. */
class ImportException(message: String) : Exception(message)

/** Lee la copia CSV de un vehículo de Fuelio. El tipo de gasolina no se deduce de sus códigos internos. */
fun parseFuelio(text: String): FuelioExport {
    val sections = sections(parseCsv(text.removePrefix("\uFEFF")))
    val car = sections["Vehicle"]?.firstOrNull()
    val log = sections["Log"]
    if (car == null || log == null) throw ImportException("El archivo no es una copia CSV de Fuelio.")

    val name = car["Name"].orEmpty().ifEmpty { "Mi coche" }
    val carGuid = car["guid"].orEmpty().ifEmpty { "fuelio:$name" }
    val vehicle = Vehicle(
        name = name,
        make = car["Make"].orEmpty(),
        model = car["Model"].orEmpty(),
        year = car["Year"]?.toIntOrNull(),
        plate = car["Plate"].orEmpty(),
        tankMl = car["Tank1Capacity"]?.let { parseScaled(it, 3) }?.takeIf { it > 0 },
        guid = carGuid,
    )
    return FuelioExport(vehicle, log.mapIndexed { index, row -> refuel(row, index + 1, carGuid) })
}

private fun refuel(row: Map<String, String>, number: Int, carGuid: String): Refuel {
    if ("Odo (km)" !in row || "Fuel (litres)" !in row) {
        throw ImportException("Solo se pueden importar copias de Fuelio en kilómetros y litros.")
    }
    fun bad(field: String): Nothing = throw ImportException("El repostaje nº $number del archivo no tiene $field válido.")

    val data = row["Data"].orEmpty().trim().split(' ', limit = 2)
    val date: LocalDate
    val time: LocalTime?
    try {
        date = LocalDate.parse(data[0])
        time = data.getOrNull(1)?.let(LocalTime::parse)
    } catch (_: DateTimeException) {
        bad("fecha")
    }
    val km = parseScaled(row.getValue("Odo (km)"), 0) ?: bad("cuentakilómetros")
    val ml = parseScaled(row.getValue("Fuel (litres)"), 3) ?: bad("litros")
    val paid = row["Price (optional)"]?.let { parseScaled(it, 2) }?.takeIf { it > 0 }
    val price = row["VolumePrice"]?.let { parseScaled(it, 3) }?.takeIf { it > 0 }
        ?: if (paid != null && ml > 0) {
            BigDecimal(paid).multiply(BigDecimal(10_000)).divide(BigDecimal(ml), 0, RoundingMode.HALF_UP).toInt()
        } else 0
    return Refuel(
        vehicleId = 0, date = date, time = time, km = km, ml = ml, milliPrice = price,
        cents = paid ?: totalCents(ml, price),
        full = row["Full"] != "0",
        missed = row["Missed"] == "1",
        fuel = Fuel.G95,
        station = row["City (optional)"].orEmpty(),
        notes = row["Notes (optional)"].orEmpty(),
        guid = row["guid"].orEmpty().ifEmpty { "$carGuid:${row["UniqueId"] ?: number}" },
    )
}

/** "## Nombre", una fila de cabeceras y las filas de datos. */
private fun sections(rows: List<List<String>>): Map<String, List<Map<String, String>>> {
    val starts = rows.indices.filter { rows[it].first().startsWith("## ") } + rows.size
    return starts.zipWithNext().associate { (start, end) ->
        val header = rows.getOrNull(start + 1).orEmpty()
        rows[start].first().removePrefix("## ") to
            if (start + 2 <= end) rows.subList(start + 2, end).map { header.zip(it).toMap() } else emptyList()
    }
}

/** CSV con comillas: admite comas, saltos de línea y comillas dobles ("") dentro de un campo. */
fun parseCsv(text: String): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    fun endRow() {
        row += field.toString()
        field.clear()
        if (row.any { it.isNotEmpty() }) rows += row
        row = mutableListOf()
    }
    var i = 0
    while (i < text.length) {
        val c = text[i++]
        when {
            quoted && c == '"' && text.getOrNull(i) == '"' -> { field.append('"'); i++ }
            c == '"' -> quoted = !quoted
            quoted -> field.append(c)
            c == ',' -> { row += field.toString(); field.clear() }
            c == '\n' -> endRow()
            c != '\r' -> field.append(c)
        }
    }
    endRow()
    return rows
}
