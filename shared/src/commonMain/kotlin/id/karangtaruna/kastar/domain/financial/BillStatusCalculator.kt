package id.karangtaruna.kastar.domain.financial

import id.karangtaruna.kastar.domain.model.BillStatus
import id.karangtaruna.kastar.domain.model.DuesBill

data class CalculatedBillStatus(
    val totalPaid: Long,
    val remainingAmount: Long,
    val status: BillStatus
)

/**
 * Perhitungan status tagihan iuran sesuai Spesifikasi v3 §5:
 * - Total Dibayar = SUM(payment yang transaksi INCOME-nya POSTED dan tidak VOIDED)
 * - Sisa Tagihan = max(0, amount_due - Total Dibayar)
 * - WAIVED hanya sah apabila statusOverride == 'WAIVED' dan totalPaid == 0.
 */
object BillStatusCalculator {
    fun calculate(bill: DuesBill, postedPaidAmount: Long): CalculatedBillStatus {
        val safePaid = postedPaidAmount.coerceAtLeast(0L)
        if (bill.statusOverride == "WAIVED" && safePaid == 0L) {
            return CalculatedBillStatus(
                totalPaid = 0L,
                remainingAmount = 0L,
                status = BillStatus.WAIVED
            )
        }

        val remaining = SafeMoneyMath.subtractExact(bill.amountDue, safePaid).coerceAtLeast(0L)
        val status = when {
            safePaid > bill.amountDue -> BillStatus.OVERPAID
            safePaid == bill.amountDue -> BillStatus.PAID
            safePaid > 0L -> BillStatus.PARTIAL
            else -> BillStatus.UNPAID
        }
        return CalculatedBillStatus(
            totalPaid = safePaid,
            remainingAmount = remaining,
            status = status
        )
    }

    fun isOverdue(bill: DuesBill, status: BillStatus, referenceDate: String): Boolean {
        if (status == BillStatus.PAID || status == BillStatus.WAIVED || status == BillStatus.OVERPAID) {
            return false
        }
        val due = bill.dueDate ?: return false
        return due < referenceDate
    }
}
