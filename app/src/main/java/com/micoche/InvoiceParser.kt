package com.micoche

import java.text.Normalizer
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** Lo leído en la factura de un taller; null lo que no. [types] son los mantenimientos hechos, el principal primero. */
data class Invoice(
    val cents: Int?,
    /** El total cuadra con la base y el IVA. */
    val isSure: Boolean,
    val date: LocalDate?,
    val km: Int?,
    val types: List<String>,
    val shop: String,
    /** Líneas cobradas que no se sabe qué son. */
    val unknown: List<String> = emptyList(),
) {
    val isEmpty get() = cents == null && km == null && types.isEmpty()
}

/** Sin acentos, que el lector de texto los pierde a menudo. */
private fun String.plain() = Normalizer.normalize(this, Normalizer.Form.NFD).replace(Regex("\\p{Mn}"), "")
private fun words(pattern: String) = Regex("\\b(?:$pattern)", RegexOption.IGNORE_CASE)

private val AMOUNT = Regex("""(?<![\d.,])(\d{1,3}(?:\.\d{3})+|\d{1,6})\s?[.,]\s?(\d{2})(?!\d|\s?%|[.,]\d)""")
private const val KM_NUMBER = """(\d{1,3}[. ]\d{3}|\d{3,6})"""
private val KM = Regex("""(?<![\d.,])$KM_NUMBER\s?km?s?\b|\b(?:kms?|kilometr(?:os|aje))\b\D{0,12}$KM_NUMBER(?![\d,])""", RegexOption.IGNORE_CASE)
private val NEXT = words("proxim|siguiente|cada")
private val INVOICE_DATE = words("fecha")
private val OTHER_DATE = words("pago|venc|entrada|entrega|matric|proxim|apertura")
private val INVOICE_TOTAL = words("total|a pagar")
private val NOT_TOTAL = words("descuento|dto|bruto|neto|mano de obra|recambios|materiales|iva|base")
private val FREE = words("gratis|gratuit|sin cargo")
private val COMPANY = Regex("""^\W*(.{3,50}?\bS\.?\s?(?:L|A|C)(?:\.?\s?[LU])?\b\.?)""")
private val VAT_RATES = listOf(21, 10, 7)

private val FRONT = words("delant|del\\.")
private val REAR = words("traser|tras\\.")

/** Tipos de la app y las palabras con las que aparecen en una factura. */
private val WORK = listOf(
    "Aceite y filtro" to words("filtro (?:de |del )?aceite|cambio (?:de )?aceite(?! (?:de )?(?:la )?caja)|aceite (?:de )?motor|(?![78][05]w)[\\do]{1,2}w-?\\d{2}\\b"),
    "Filtro de aire" to words("filtro (?:de |del )?aire(?! acond)"),
    "Filtro de combustible" to words("filtro (?:de |del )?(?:combustible|carburante|gasoil|gasoleo|gasolina)"),
    "Filtro de habitáculo" to words("(?:filtro|elemento) (?:de |del )?(?:habitaculo|polen|cabina|antipolen|aire acond)|antipolen"),
    "Bujías" to words("bujia"),
    "Líquido de frenos" to words("liquido (?:de )?frenos?|dot ?[45]"),
    "Pastillas de freno" to words("pastillas?"),
    "Discos de freno" to words("discos?\\b(?! (?:de )?embrague)"),
    "Neumáticos" to words("neumaticos?|cubiertas?\\b|\\d{3}/\\d{2} ?z?r ?\\d{2}"),
    "Suspensión" to words("amortiguador|suspension"),
    "Batería" to words("bateria"),
    "Correa de distribución" to words("(?:correa|kit|juego) (?:de )?distribucion"),
    "Cadena" to words("cadena"),
    "Correa auxiliar" to words("correa (?:de |del )?(?:auxiliar|accesorios|servicio|alternador|poly)"),
    "Bomba de agua" to words("bomba (?:de |del )?agua"),
    "Refrigerante" to words("(?<!gas )refrigerante|anticongelante|liquido (?:de )?refrigeracion"),
    "Embrague" to words("embrague|bimasa"),
    "Aceite de la caja de cambios" to words("aceite (?:de )?(?:la )?caja|valvulina"),
    "Alternador" to words("(?<!correa )(?<!correa de )(?<!correa del )alternador"),
    "Motor de arranque" to words("motor (?:de )?arranque"),
    "Escape" to words("escape\\b|silenciador|silencioso|catalizador"),
    "Aire acondicionado" to words(
        "(?<!filtro )(?<!filtro de )(?<!filtro del )aire acond|climatizador|gas refrigerante|carga (?:de )?(?:gas|a/?a)\\b|r-?1234|r-?134",
    ),
    "Dirección" to words("rotula|cremallera|direccion asistida"),
    "Rodamientos" to words("rodamiento"),
    "Alineación y equilibrado" to words("alinea|equilibra|paralelo"),
    "Pinchazo" to words("pinchazo"),
    "Parabrisas" to words("(?<!escobilla )(?<!escobillas )(?<!liquido )parabrisas"),
    "Chapa y pintura" to words("chapa\\b|pintura|pintar"),
    "Limpiaparabrisas" to words("limpiaparabrisas|escobilla"),
    "Faros y luces" to words("lampara|bombilla|faros?\\b"),
)
private val BY_AXLE = mapOf(
    "Neumáticos" to ("Neumáticos delanteros" to "Neumáticos traseros"),
    "Pastillas de freno" to ("Pastillas de freno delanteras" to "Pastillas de freno traseras"),
    "Discos de freno" to ("Discos de freno delanteros" to "Discos de freno traseros"),
)
private val CHECK = words("mantenimiento|revision")
private val NOT_WORK = words(
    "total|subtotal|suma|importe|base|i\\.?v\\.?a|descuento|dto|pago|pagad|cuenta|vencimiento|mano de obra|recambios|materiales|" +
        "tasa|ecotasa|reciclaje|residuos|nfu|categoria|lavado|fecha|factura|contado|tarjeta|efectivo|entregado|km",
)

fun parseInvoice(lines: List<String>, today: LocalDate): Invoice {
    val rows = lines.map { it.plain() }
    val amounts = rows.map(::amounts)
    val sure = totalWithVat(amounts.flatten())
    val total = sure
        ?: rows.indices.filter { INVOICE_TOTAL in rows[it] && NOT_TOTAL !in rows[it] }.flatMap { amounts[it] }.maxOrNull()
    val dates = rows.mapNotNull { row -> findDate(row)?.takeIf { it <= today }?.let { row to it } }
    val date = dates.firstOrNull { (row, _) -> INVOICE_DATE in row && OTHER_DATE !in row } ?: dates.firstOrNull()
    // Las líneas con importe son lo que se ha cobrado; el nombre del taller o la letra pequeña no cuentan.
    val charged = rows.indices.filter { amounts[it].isNotEmpty() && FREE !in rows[it] }
    return Invoice(
        total, sure != null, date?.second, rows.firstNotNullOfOrNull(::findKm), findWork(charged.map { rows[it] }),
        lines.firstNotNullOfOrNull { COMPANY.find(it)?.groupValues?.get(1) }.orEmpty().trim(),
        charged.filter { i -> CHECK !in rows[i] && NOT_WORK !in rows[i] && WORK.none { (_, pattern) -> pattern in rows[i] } }
            .mapNotNull { concept(lines[it]) }.distinct().take(MAX_UNKNOWN),
    )
}

private const val MAX_UNKNOWN = 8

/** La descripción de una línea, sin la referencia de delante ni la cantidad y los importes de detrás. */
private fun concept(line: String): String? {
    val words = line.substring(0, AMOUNT.find(line)?.range?.first ?: line.length).split(' ', '|').filter { it.any(Char::isLetterOrDigit) }
    val text = words.dropWhile { it.any(Char::isDigit) }.dropLastWhile { word -> word.none(Char::isLetter) }.joinToString(" ")
    return text.takeIf { it.count(Char::isLetter) >= 4 }?.take(40)?.trim()?.lowercase()?.replaceFirstChar(Char::uppercase)
}

private operator fun Regex.contains(text: String) = containsMatchIn(text)

private fun amounts(row: String) = AMOUNT.findAll(row).mapNotNull {
    (it.groupValues[1].replace(".", "") + it.groupValues[2]).toIntOrNull()
}.toList()

/** El mayor importe que es otro más su IVA: ninguna etiqueta lo distingue tan bien. */
private fun totalWithVat(amounts: List<Int>): Int? {
    val all = amounts.toSet()
    return all.flatMap { base ->
        VAT_RATES.mapNotNull { rate ->
            val vat = (base * rate / 100.0).roundToInt()
            val seen = all.firstOrNull { it > 100 && abs(it - vat) <= 1 }
            if (seen == null) null else all.firstOrNull { abs(it - base - seen) <= 1 }
        }
    }.maxOrNull()
}

private fun findKm(row: String): Int? {
    if (NEXT in row) return null
    val match = KM.find(row) ?: return null
    return match.groupValues.drop(1).first { it.isNotEmpty() }.filter(Char::isDigit).toInt().takeIf { it in 100..999_999 }
}

private fun findWork(rows: List<String>): List<String> {
    val found = rows.flatMap { row ->
        WORK.filter { (_, pattern) -> pattern in row }.flatMap { (type, _) ->
            val (front, rear) = BY_AXLE[type] ?: return@flatMap listOf(type)
            listOfNotNull(front.takeIf { FRONT in row }, rear.takeIf { REAR in row }).ifEmpty { listOf(type) }
        }
    }.toSet()
    // La línea de la pieza no suele decir el eje; la de la mano de obra, sí.
    val exact = found.filterNot { type -> BY_AXLE[type]?.let { (front, rear) -> front in found || rear in found } == true }
    return exact.sortedBy { type -> WORK.indexOfFirst { type.startsWith(it.first) } }
        .ifEmpty { if (rows.any { CHECK in it }) listOf("Revisión general") else emptyList() }
}
