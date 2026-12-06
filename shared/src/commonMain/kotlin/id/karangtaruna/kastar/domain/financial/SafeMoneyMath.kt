package id.karangtaruna.kastar.domain.financial

import id.karangtaruna.kastar.domain.model.DomainError
import id.karangtaruna.kastar.domain.model.DomainResult

/**
 * Operasi aritmetika Rupiah bulat 64-bit bebas floating-point dengan penjaga overflow.
 */
object SafeMoneyMath {
    const val MAX_SAFE_RUPIAH: Long = 9_000_000_000_000_000L

    fun addExact(a: Long, b: Long): Long {
        val r = a + b
        if (((a xor r) and (b xor r)) < 0L || r > MAX_SAFE_RUPIAH || r < -MAX_SAFE_RUPIAH) {
            throw ArithmeticException("Overflow penjumlahan nominal Rupiah.")
        }
        return r
    }

    fun subtractExact(a: Long, b: Long): Long {
        val r = a - b
        if (((a xor b) and (a xor r)) < 0L || r > MAX_SAFE_RUPIAH || r < -MAX_SAFE_RUPIAH) {
            throw ArithmeticException("Overflow pengurangan nominal Rupiah.")
        }
        return r
    }

    fun validatePositiveAmount(amount: Long, fieldName: String = "amount"): DomainResult<Long> {
        if (amount <= 0L) {
            return DomainResult.Failure(
                DomainError.ValidationError(
                    message = "Nominal harus lebih besar dari Rp0.",
                    fieldErrors = mapOf(fieldName to "Nominal wajib > Rp0.")
                )
            )
        }
        if (amount > MAX_SAFE_RUPIAH) {
            return DomainResult.Failure(DomainError.ArithmeticOverflow())
        }
        return DomainResult.Success(amount)
    }

    fun validateNonNegativeAmount(amount: Long, fieldName: String = "amount"): DomainResult<Long> {
        if (amount < 0L) {
            return DomainResult.Failure(
                DomainError.ValidationError(
                    message = "Nominal tidak boleh negatif.",
                    fieldErrors = mapOf(fieldName to "Nominal wajib >= Rp0.")
                )
            )
        }
        if (amount > MAX_SAFE_RUPIAH) {
            return DomainResult.Failure(DomainError.ArithmeticOverflow())
        }
        return DomainResult.Success(amount)
    }
}
