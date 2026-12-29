package com.micoche

import android.content.Context
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val API =
    "https://energia.serviciosmin.gob.es/ServiciosRESTCarburantes/PreciosCarburantes/EstacionesTerrestres/FiltroProvincia/"
private const val FRESH_MS = 30 * 60_000L

/** Precios en milésimas de euro por litro. */
data class Station(
    val id: String,
    val name: String,
    val address: String,
    val town: String,
    val hours: String,
    val latitude: Double,
    val longitude: Double,
    val prices: Map<Fuel, Int>,
    /** Código de provincia, de 1 a 52. */
    val province: Int = 0,
)

/** [date] es la hora de los datos según el Ministerio. */
data class StationList(val date: String, val stations: List<Station>)

@Serializable
private data class Response(
    @SerialName("Fecha") val date: String,
    @SerialName("ListaEESSPrecio") val stations: List<Row>,
)

@Serializable
private data class Row(
    @SerialName("IDEESS") val id: String,
    @SerialName("Rótulo") val name: String,
    @SerialName("Dirección") val address: String,
    @SerialName("Municipio") val town: String,
    @SerialName("Horario") val hours: String,
    @SerialName("Latitud") val latitude: String,
    @SerialName("Longitud (WGS84)") val longitude: String,
    @SerialName("Tipo Venta") val sale: String = "P",
    @SerialName("Precio Gasolina 95 E5") val g95: String = "",
    @SerialName("Precio Gasolina 98 E5") val g98: String = "",
    @SerialName("Precio Gasoleo A") val diesel: String = "",
    @SerialName("Precio Gasoleo Premium") val dieselPremium: String = "",
    @SerialName("Precio Gases licuados del petróleo") val glp: String = "",
)

private val json = Json { ignoreUnknownKeys = true }

fun parseStations(text: String, province: Int = 0): StationList {
    val response = try {
        json.decodeFromString<Response>(text)
    } catch (e: SerializationException) {
        throw IOException(e)
    }
    return StationList(
        response.date,
        // "R" es venta restringida a socios o cooperativistas.
        response.stations.filter { it.sale != "R" }.mapNotNull { row ->
            Station(
                row.id, row.name.trim(), row.address.trim(), row.town, row.hours,
                row.latitude.decimal() ?: return@mapNotNull null,
                row.longitude.decimal() ?: return@mapNotNull null,
                mapOf(
                    Fuel.G95 to row.g95, Fuel.G98 to row.g98, Fuel.DIESEL to row.diesel,
                    Fuel.DIESEL_PREMIUM to row.dieselPremium, Fuel.GLP to row.glp,
                ).mapNotNull { (fuel, price) -> parseScaled(price, 3)?.let { fuel to it } }.toMap(),
                province,
            )
        },
    )
}

private fun String.decimal() = replace(',', '.').toDoubleOrNull()

/** Usa lo descargado hace menos de media hora y, si no hay conexión, lo último que haya. */
fun loadStations(context: Context, province: Int): StationList {
    val file = File(context.cacheDir, "gasolineras-$province.json")
    if (file.exists() && System.currentTimeMillis() - file.lastModified() in 0..FRESH_MS) {
        try {
            return parseStations(file.readText(), province)
        } catch (_: IOException) { // archivo a medias: se descarga otra vez
        }
    }
    return try {
        val text = openUrl(API + "%02d".format(province)).inputStream.bufferedReader().use { it.readText() }
        parseStations(text, province).also { file.writeText(text) }
    } catch (e: IOException) {
        if (file.exists()) parseStations(file.readText(), province) else throw e
    }
}

fun openUrl(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
    connectTimeout = 20_000
    readTimeout = 20_000
    setRequestProperty("User-Agent", "MiCoche")
    setRequestProperty("Accept", "application/json")
}

/** Distancia en línea recta, en km. */
fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val a = sin(Math.toRadians(lat2 - lat1) / 2).pow(2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(Math.toRadians(lon2 - lon1) / 2).pow(2)
    return 2 * 6371 * asin(sqrt(a))
}

/** El orden es el del código INE: la primera es la 1 y la última, la 52. */
val PROVINCES = listOf(
    "Álava", "Albacete", "Alicante", "Almería", "Ávila", "Badajoz", "Illes Balears", "Barcelona", "Burgos", "Cáceres",
    "Cádiz", "Castellón", "Ciudad Real", "Córdoba", "A Coruña", "Cuenca", "Girona", "Granada", "Guadalajara", "Gipuzkoa",
    "Huelva", "Huesca", "Jaén", "León", "Lleida", "La Rioja", "Lugo", "Madrid", "Málaga", "Murcia", "Navarra", "Ourense",
    "Asturias", "Palencia", "Las Palmas", "Pontevedra", "Salamanca", "Santa Cruz de Tenerife", "Cantabria", "Segovia",
    "Sevilla", "Soria", "Tarragona", "Teruel", "Toledo", "Valencia", "Valladolid", "Bizkaia", "Zamora", "Zaragoza",
    "Ceuta", "Melilla",
)
