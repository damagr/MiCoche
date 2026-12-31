package com.micoche

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** [LITERS] son kWh en una recarga. */
enum class Amount(val decimals: Int) { LITERS(3), PRICE(3), TOTAL(2) }

fun totalCents(ml: Int, milliPrice: Int): Int =
    BigDecimal(ml).multiply(BigDecimal(milliPrice)).divide(BigDecimal(10_000), 0, RoundingMode.HALF_UP).toInt()

/**
 * Los tres importes del formulario. Con dos escritos se calcula el tercero, pero nunca se pisa
 * uno escrito a mano: con un descuento, el total no es litros × precio.
 */
data class Amounts(val texts: Map<Amount, String> = emptyMap(), val typed: Set<Amount> = emptySet()) {
    operator fun get(amount: Amount) = texts[amount].orEmpty()

    /** Una recarga puede ser gratis, así que el precio y el importe admiten el cero. */
    fun value(amount: Amount) = parseScaled(this[amount], amount.decimals)?.takeIf { it > 0 || amount != Amount.LITERS }

    fun type(amount: Amount, text: String): Amounts {
        val typed = if (text.isBlank()) typed - amount else typed + amount
        val next = Amounts(texts + (amount to text), typed)
        // Al vaciar un campo no se rellena solo: el usuario va a escribir en él.
        val target = Amount.entries.singleOrNull { it !in typed }?.takeIf { it != amount } ?: return next
        val result = next.compute(target)?.let { scaledText(it, target.decimals) }.orEmpty()
        return next.copy(texts = next.texts + (target to result))
    }

    private fun compute(target: Amount): Int? {
        val ml = value(Amount.LITERS)?.toBigDecimal()
        val price = value(Amount.PRICE)?.toBigDecimal()
        val total = value(Amount.TOTAL)?.toBigDecimal()?.multiply(BigDecimal(10_000))
        val result = when (target) {
            Amount.LITERS -> total?.divide(price?.takeIf { it.signum() > 0 } ?: return null, 0, RoundingMode.HALF_UP)
            Amount.PRICE -> total?.divide(ml ?: return null, 0, RoundingMode.HALF_UP)
            Amount.TOTAL -> ml?.multiply(price ?: return null)?.divide(BigDecimal(10_000), 0, RoundingMode.HALF_UP)
        }
        return result?.takeIf { it <= BigDecimal(Int.MAX_VALUE) }?.toInt()
    }

    /** Litros × precio, si no coincide con el importe escrito. */
    val mismatch: Int?
        get() {
            val expected = compute(Amount.TOTAL) ?: return null
            val total = value(Amount.TOTAL) ?: return null
            return expected.takeIf { kotlin.math.abs(it - total) > 5 }
        }

    companion object {
        fun of(refuel: Refuel) = Amounts(
            mapOf(
                Amount.LITERS to scaledText(refuel.ml, 3),
                Amount.PRICE to scaledText(refuel.milliPrice, 3),
                Amount.TOTAL to scaledText(refuel.cents, 2),
            ),
            Amount.entries.toSet(),
        )
    }
}

/** Aviso si los km no encajan con los repostajes de antes o después. */
fun kmWarning(refuels: List<Refuel>, id: Long, date: LocalDate, km: Int): String? {
    val others = refuels.filter { it.id != id }
    val before = others.filter { it.date < date }.maxByOrNull { it.km }
    val after = others.filter { it.date > date }.minByOrNull { it.km }
    return when {
        before != null && km < before.km -> "El ${before.date.pretty()} ya tenía ${km(before.km)}"
        after != null && km > after.km -> "El ${after.date.pretty()} tenía ${km(after.km)}"
        else -> null
    }
}
