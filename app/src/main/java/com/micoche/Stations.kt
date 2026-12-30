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
        try {
            download(file, province)
        } catch (_: IOException) { // el servicio del Ministerio falla a ratos
            download(file, province)
        }
    } catch (e: IOException) {
        if (file.exists()) parseStations(file.readText(), province) else throw e
    }
}

private fun download(file: File, province: Int): StationList {
    val text = openUrl(API + "%02d".format(province)).inputStream.bufferedReader().use { it.readText() }
    return parseStations(text, province).also { file.writeText(text) }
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

/** Latitud y longitud de cada capital, en el orden de [PROVINCES]. */
private val CAPITALS = listOf(
    42.85 to -2.67, 38.99 to -1.86, 38.35 to -0.48, 36.84 to -2.46, 40.66 to -4.70,
    38.88 to -6.97, 39.57 to 2.65, 41.39 to 2.17, 42.34 to -3.70, 39.48 to -6.37,
    36.53 to -6.29, 39.99 to -0.04, 38.99 to -3.93, 37.89 to -4.78, 43.37 to -8.40,
    40.07 to -2.14, 41.98 to 2.82, 37.18 to -3.60, 40.63 to -3.17, 43.32 to -1.98,
    37.26 to -6.95, 42.14 to -0.41, 37.77 to -3.79, 42.60 to -5.57, 41.62 to 0.62,
    42.47 to -2.45, 43.01 to -7.56, 40.42 to -3.70, 36.72 to -4.42, 37.99 to -1.13,
    42.82 to -1.64, 42.34 to -7.86, 43.36 to -5.85, 42.01 to -4.53, 28.12 to -15.43,
    42.43 to -8.64, 40.97 to -5.66, 28.47 to -16.25, 43.46 to -3.80, 40.95 to -4.12,
    37.39 to -5.99, 41.77 to -2.47, 41.12 to 1.25, 40.34 to -1.11, 39.86 to -4.02,
    39.47 to -0.38, 41.65 to -4.72, 43.26 to -2.93, 41.50 to -5.75, 41.65 to -0.88,
    35.89 to -5.32, 35.29 to -2.94,
)

/** Las provincias de las capitales más cercanas. Con cuatro, la de uno está casi siempre. */
fun likelyProvinces(latitude: Double, longitude: Double): List<Int> =
    (1..CAPITALS.size).sortedBy { CAPITALS[it - 1].let { (lat, lon) -> distanceKm(latitude, longitude, lat, lon) } }.take(4)

/** Provincia de la gasolinera más cercana, para cuando el móvil no sabe la dirección. Null si no hay ninguna a 50 km. */
fun provinceByStations(context: Context, latitude: Double, longitude: Double): Int? =
    likelyProvinces(latitude, longitude).flatMap { loadStations(context, it).stations }
        .map { it.province to distanceKm(latitude, longitude, it.latitude, it.longitude) }
        .filter { it.second <= 50 }.minByOrNull { it.second }?.first
