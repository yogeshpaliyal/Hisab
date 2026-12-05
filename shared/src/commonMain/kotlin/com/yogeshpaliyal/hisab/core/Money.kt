package com.yogeshpaliyal.hisab.core

/** All amounts are whole paise (₹1 = 100 paise). Never use floating point for money. */
typealias Paise = Long

object Money {
    private val pattern = Regex("""^(\d{1,10})(?:\.(\d{0,2}))?$""")

    /** Parses user input like "250", "250.5", "₹1,250.75" into paise. Returns null if invalid. */
    fun parseRupees(input: String): Paise? {
        val cleaned = input.trim().removePrefix("₹").replace(",", "").trim()
        val match = pattern.matchEntire(cleaned) ?: return null
        val rupees = match.groupValues[1].toLong()
        val fraction = match.groupValues[2].padEnd(2, '0')
        return rupees * 100 + fraction.toLong()
    }

    /** Formats paise as "₹1,250.75" (Indian digit grouping), with a leading "-" when negative. */
    fun format(amount: Paise): String {
        val sign = if (amount < 0) "-" else ""
        val abs = if (amount < 0) -amount else amount
        val rupees = abs / 100
        val paise = (abs % 100).toString().padStart(2, '0')
        return "$sign₹${groupIndian(rupees.toString())}.$paise"
    }

    private fun groupIndian(digits: String): String {
        if (digits.length <= 3) return digits
        val last3 = digits.takeLast(3)
        val rest = digits.dropLast(3)
        val groups = rest.reversed().chunked(2).map { it.reversed() }.reversed()
        return groups.joinToString(",") + "," + last3
    }
}
