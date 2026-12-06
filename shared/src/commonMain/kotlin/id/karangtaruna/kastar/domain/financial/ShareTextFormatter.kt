package id.karangtaruna.kastar.domain.financial

import id.karangtaruna.kastar.domain.model.CashFlowReport
import id.karangtaruna.kastar.domain.model.DuesReceipt

/**
 * Generator teks ringkasan kas & kuitansi untuk dibagikan melalui OS Share Sheet.
 * Meminimalkan PII pada ringkasan grup (tanpa nomor telepon/alamat pribadi) dan
 * tidak pernah mengklaim bahwa pesan telah terkirim di WhatsApp.
 */
object ShareTextFormatter {

    fun formatCashSummary(report: CashFlowReport): String = buildString {
        appendLine("📊 *RINGKASAN KAS ${report.organizationName.uppercase()}*")
        appendLine("Periode: ${report.startDate} s.d. ${report.endDate}")
        appendLine("Bendahara: ${report.treasurerName}")
        appendLine("────────────────────────")
        appendLine("Saldo Awal        : ${MoneyFormatter.formatRupiah(report.openingBalance)}")
        appendLine("Uang Masuk        : ${MoneyFormatter.formatRupiah(report.operationalIncome, showPlusSign = true)}")
        appendLine("Uang Keluar       : -${MoneyFormatter.formatRupiah(report.operationalExpense)}")
        if (report.netAdjustment != 0L) {
            appendLine("Penyesuaian Opname: ${MoneyFormatter.formatRupiah(report.netAdjustment, showPlusSign = true)}")
        }
        appendLine("────────────────────────")
        appendLine("*Saldo Akhir      : ${MoneyFormatter.formatRupiah(report.closingBalance)}*")
        if (report.transferVolume > 0L) {
            appendLine("(Mutasi Pindah Akun: ${MoneyFormatter.formatRupiah(report.transferVolume)} — netral)")
        }
        appendLine()
        appendLine("Rincian Saldo per Akun:")
        for (acc in report.accountLines) {
            val tag = if (acc.isActive) "" else " (Arsip)"
            appendLine("• ${acc.accountName}$tag: ${MoneyFormatter.formatRupiah(acc.closingBalance)}")
        }
        if (report.totalRemainingDues > 0L) {
            appendLine()
            appendLine("Sisa Tagihan Iuran: ${MoneyFormatter.formatRupiah(report.totalRemainingDues)}")
            if (report.overdueDues > 0L) {
                appendLine("Jatuh Tempo       : ${MoneyFormatter.formatRupiah(report.overdueDues)}")
            }
        }
    }.trimEnd()

    fun formatDuesReceipt(receipt: DuesReceipt): String = buildString {
        appendLine("🧾 *KUITANSI IURAN — ${receipt.organizationName.uppercase()}*")
        appendLine("No. Bukti   : ${receipt.receiptNumber}")
        appendLine("Tanggal     : ${receipt.paymentDate}")
        appendLine("────────────────────────")
        appendLine("Nama Anggota: ${receipt.memberName}")
        appendLine("Jenis Iuran : ${receipt.duesTypeName} (${receipt.periodKey})")
        appendLine("Dibayar Kini: ${MoneyFormatter.formatRupiah(receipt.paidNowAmount)}")
        appendLine("Total Masuk : ${MoneyFormatter.formatRupiah(receipt.cumulativePaidAmount)} dari ${MoneyFormatter.formatRupiah(receipt.billTotalAmount)}")
        appendLine("Sisa Tagihan: ${MoneyFormatter.formatRupiah(receipt.remainingAmount)}")
        appendLine("Status      : *${receipt.statusAfterPayment.label.uppercase()}*")
        appendLine("Akun Kas    : ${receipt.receivingAccountName}")
        appendLine("────────────────────────")
        appendLine("Dicatat oleh Bendahara: ${receipt.treasurerName}")
    }.trimEnd()
}
