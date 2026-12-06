package id.karangtaruna.kastar.domain.financial

import id.karangtaruna.kastar.domain.model.DomainError
import id.karangtaruna.kastar.domain.model.DomainResult
import kotlin.math.abs

object MoneyFormatter {

    private val GROUPED_THOUSANDS_DOT = Regex("""^\d{1,3}(\.\d{3})+$""")
    private val PLAIN_DIGITS = Regex("""^\d+$""")

    /**
     * Mem-parse input nominal Rupiah ke integer Long 64-bit tanpa floating point.
     * Menerima format seperti "150000", "150.000", "Rp 150.000", "Rp150.000".
     * Menolak desimal/sen (mis. "150.000,50" atau "12.5"), nilai negatif, dan overflow.
     */
    fun parseRupiah(rawInput: String, allowZero: Boolean = false): DomainResult<Long> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return DomainResult.Failure(
                DomainError.ValidationError("Nominal wajib diisi.", mapOf("amount" to "Masukkan nominal Rupiah."))
            )
        }
        if (trimmed.startsWith("-")) {
            return DomainResult.Failure(
                DomainError.ValidationError("Nominal tidak boleh bertanda negatif.", mapOf("amount" to "Gunakan angka bulat positif."))
            )
        }

        val withoutPrefix = trimmed
            .removePrefix("Rp")
            .removePrefix("rp")
            .removePrefix("IDR")
            .removePrefix("idr")
            .trim()

        if (withoutPrefix.contains(',')) {
            return DomainResult.Failure(
                DomainError.ValidationError(
                    "Nominal Rupiah harus berupa angka bulat tanpa sen/desimal.",
                    mapOf("amount" to "Jangan gunakan tanda koma/desimal.")
                )
            )
        }

        val digitsOnly = when {
            PLAIN_DIGITS.matches(withoutPrefix) -> withoutPrefix
            GROUPED_THOUSANDS_DOT.matches(withoutPrefix) -> withoutPrefix.replace(".", "")
            else -> return DomainResult.Failure(
                DomainError.ValidationError(
                    "Format nominal Rupiah tidak valid: '$rawInput'.",
                    mapOf("amount" to "Contoh format valid: 150000 atau 150.000")
                )
            )
        }

        if (digitsOnly.length > 16) {
            return DomainResult.Failure(DomainError.ArithmeticOverflow())
        }

        val parsed = digitsOnly.toLongOrNull()
            ?: return DomainResult.Failure(DomainError.ArithmeticOverflow())

        if (parsed > SafeMoneyMath.MAX_SAFE_RUPIAH) {
            return DomainResult.Failure(DomainError.ArithmeticOverflow())
        }
        if (!allowZero && parsed <= 0L) {
            return DomainResult.Failure(
                DomainError.ValidationError("Nominal harus lebih besar dari Rp0.", mapOf("amount" to "Nominal wajib > Rp0."))
            )
        }
        return DomainResult.Success(parsed)
    }

    fun formatRupiah(amount: Long, showPlusSign: Boolean = false): String {
        val sign = when {
            amount < 0L -> "-"
            amount > 0L && showPlusSign -> "+"
            else -> ""
        }
        val absValue = if (amount == Long.MIN_VALUE) Long.MAX_VALUE else abs(amount)
        val raw = absValue.toString()
        val sb = StringBuilder()
        var count = 0
        for (i in raw.length - 1 downTo 0) {
            sb.append(raw[i])
            count++
            if (count == 3 && i > 0) {
                sb.append('.')
                count = 0
            }
        }
        return "${sign}Rp${sb.reverse()}"
    }

    fun formatPlainGrouped(amount: Long): String {
        val absValue = abs(amount)
        val raw = absValue.toString()
        val sb = StringBuilder()
        var count = 0
        for (i in raw.length - 1 downTo 0) {
            sb.append(raw[i])
            count++
            if (count == 3 && i > 0) {
                sb.append('.')
                count = 0
            }
        }
        return if (amount < 0L) "-${sb.reverse()}" else sb.reverse().toString()
    }
}
