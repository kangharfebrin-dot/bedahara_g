package id.karangtaruna.kastar.report

import id.karangtaruna.kastar.backup.PortableZipCodec
import id.karangtaruna.kastar.csv.CsvCodec
import id.karangtaruna.kastar.domain.financial.MoneyFormatter
import id.karangtaruna.kastar.domain.model.CashFlowReport
import id.karangtaruna.kastar.domain.model.LedgerDirection

/**
 * Generator Ekspor Laporan Keuangan Terpadu (CSV, PDF, dan XLSX)
 * seluruhnya bersumber dari objek CashFlowReport yang sama (Tahap 2 #8 & Tahap 4 #7).
 */
object ReportExporters {

    fun exportCsv(report: CashFlowReport): ByteArray {
        val headers = listOf(
            "bagian",
            "tanggal",
            "kode_atau_akun",
            "jenis",
            "kategori_atau_tujuan",
            "keterangan",
            "arah",
            "nominal_idr",
            "saldo_akhir_atau_berjalan_idr"
        )

        val rows = mutableListOf<List<String>>()
        rows += listOf("RINGKASAN", report.startDate, "Saldo Awal", "", "", "Posisi awal periode", "", report.openingBalance.toString(), report.openingBalance.toString())
        rows += listOf("RINGKASAN", report.endDate, "Pemasukan Operasional", "INCOME", "", "Total uang masuk operasional", "IN", report.operationalIncome.toString(), "")
        rows += listOf("RINGKASAN", report.endDate, "Pengeluaran Operasional", "EXPENSE", "", "Total uang keluar operasional", "OUT", report.operationalExpense.toString(), "")
        rows += listOf("RINGKASAN", report.endDate, "Penyesuaian Kas Opname Bersih", "CASH_ADJUSTMENT", "", "Selisih bersih kas opname", "", report.netAdjustment.toString(), "")
        rows += listOf("RINGKASAN", report.endDate, "Mutasi Transfer Antar-Akun", "TRANSFER", "", "Netral terhadap kas organisasi", "", report.transferVolume.toString(), "")
        rows += listOf("RINGKASAN", report.endDate, "Saldo Akhir", "", "", "Saldo akhir terverifikasi ledger", "", report.closingBalance.toString(), report.closingBalance.toString())

        for (acc in report.accountLines) {
            rows += listOf(
                "SALDO_AKUN",
                report.endDate,
                acc.accountName,
                acc.accountType.dbValue,
                if (acc.isActive) "AKTIF" else "ARSIP",
                "Awal ${acc.openingBalance}, Masuk ${acc.totalIn}, Keluar ${acc.totalOut}",
                "",
                acc.closingBalance.toString(),
                acc.closingBalance.toString()
            )
        }

        for (line in report.ledgerLines) {
            rows += listOf(
                "BUKU_KAS",
                line.date,
                line.code,
                line.type.dbValue,
                line.categoryOrTarget,
                "${line.accountName} - ${line.description}",
                line.direction.dbValue,
                line.amount.toString(),
                line.runningOrganizationBalance.toString()
            )
        }

        return CsvCodec.encodeFormulaSafe(
            headers = headers,
            rows = rows,
            includeUtf8Bom = true,
            numericColumnIndices = setOf(7, 8)
        )
    }

    /**
     * Menghasilkan berkas PDF-1.4 valid lintas platform tanpa dependensi eksternal.
     */
    fun exportPdf(report: CashFlowReport): ByteArray {
        val lines = mutableListOf<Pair<Boolean, String>>() // (isBold, text)
        lines += true to "LAPORAN KEUANGAN KARANG TARUNA - ${report.organizationName.uppercase()}"
        lines += false to "Periode: ${report.startDate} s.d. ${report.endDate} | Bendahara: ${report.treasurerName}"
        if (report.cutOffDate != null) {
            lines += false to "Tanggal Cut-off Saldo Awal: ${report.cutOffDate}"
        }
        lines += false to "--------------------------------------------------------------------------------"
        lines += true to "1. RINGKASAN ARUS KAS"
        lines += false to "   Saldo Awal                  : ${MoneyFormatter.formatRupiah(report.openingBalance)}"
        lines += false to "   Pemasukan Operasional (+)   : ${MoneyFormatter.formatRupiah(report.operationalIncome)}"
        lines += false to "   Pengeluaran Operasional (-) : ${MoneyFormatter.formatRupiah(report.operationalExpense)}"
        lines += false to "   Penyesuaian Kas Opname      : ${MoneyFormatter.formatRupiah(report.netAdjustment, showPlusSign = true)}"
        lines += true to "   SALDO AKHIR ORGANISASI      : ${MoneyFormatter.formatRupiah(report.closingBalance)}"
        lines += false to "   Mutasi Pindah Akun (Netral) : ${MoneyFormatter.formatRupiah(report.transferVolume)}"
        lines += false to "   Sisa Tagihan Iuran          : ${MoneyFormatter.formatRupiah(report.totalRemainingDues)} (Jatuh Tempo: ${MoneyFormatter.formatRupiah(report.overdueDues)})"
        lines += false to ""
        lines += true to "2. POSISI SALDO PER AKUN KAS"
        for (acc in report.accountLines) {
            val statusLabel = if (acc.isActive) "Aktif" else "Arsip"
            lines += false to "   - ${acc.accountName} [$statusLabel]: Awal ${MoneyFormatter.formatRupiah(acc.openingBalance)} | +${MoneyFormatter.formatRupiah(acc.totalIn)} | -${MoneyFormatter.formatRupiah(acc.totalOut)} => Akhir ${MoneyFormatter.formatRupiah(acc.closingBalance)}"
        }
        lines += false to ""
        lines += true to "3. RINCIAN BUKU KAS (${report.ledgerLines.size} mutasi)"
        if (report.ledgerLines.isEmpty()) {
            lines += false to "   (Belum ada mutasi tercatat pada rentang tanggal ini)"
        } else {
            for (row in report.ledgerLines) {
                val signed = if (row.direction == LedgerDirection.IN) {
                    "+${MoneyFormatter.formatRupiah(row.amount)}"
                } else {
                    "-${MoneyFormatter.formatRupiah(row.amount)}"
                }
                val compactDesc = row.description.take(36)
                lines += false to "   ${row.date} | ${row.code} | ${row.accountName.take(14)} | $signed | $compactDesc"
            }
        }

        val linesPerPage = 44
        val pages = lines.chunked(linesPerPage).ifEmpty { listOf(emptyList()) }

        // Struktur objek PDF:
        // 1 = Catalog, 2 = Pages, 3 = Font Regular (Helvetica), 4 = Font Bold (Helvetica-Bold)
        // Halaman ke-i memakai objek content (5 + i*2) dan page (6 + i*2)
        val objects = mutableMapOf<Int, String>()
        val pageObjectIds = mutableListOf<Int>()

        objects[3] = "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"
        objects[4] = "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>"

        pages.forEachIndexed { idx, pageLines ->
            val contentId = 5 + idx * 2
            val pageId = 6 + idx * 2
            pageObjectIds += pageId

            val streamBody = buildString {
                appendLine("BT")
                var y = 800
                for ((bold, rawLine) in pageLines) {
                    val fontRef = if (bold) "/F2 10 Tf" else "/F1 9 Tf"
                    val escaped = escapePdfText(rawLine)
                    appendLine(fontRef)
                    appendLine("1 0 0 1 36 $y Tm ($escaped) Tj")
                    y -= 16
                }
                appendLine("/F1 8 Tf")
                appendLine("1 0 0 1 36 28 Tm (Halaman ${idx + 1} dari ${pages.size} - Dibuat offline oleh KasTar v3) Tj")
                appendLine("ET")
            }
            val streamBytesLen = streamBody.encodeToByteArray().size
            objects[contentId] = "<< /Length $streamBytesLen >>\nstream\n$streamBody\nendstream"
            objects[pageId] = "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents $contentId 0 R >>"
        }

        val kidsRefs = pageObjectIds.joinToString(" ") { "$it 0 R" }
        objects[2] = "<< /Type /Pages /Kids [$kidsRefs] /Count ${pageObjectIds.size} >>"
        objects[1] = "<< /Type /Catalog /Pages 2 0 R >>"

        val maxId = objects.keys.maxOrNull() ?: 4
        val pdfOut = StringBuilder()
        pdfOut.append("%PDF-1.4\n")
        val offsets = IntArray(maxId + 1)

        for (id in 1..maxId) {
            offsets[id] = pdfOut.toString().encodeToByteArray().size
            pdfOut.append("$id 0 obj\n")
            pdfOut.append(objects[id] ?: "<< >>")
            pdfOut.append("\nendobj\n")
        }

        val xrefOffset = pdfOut.toString().encodeToByteArray().size
        pdfOut.append("xref\n")
        pdfOut.append("0 ${maxId + 1}\n")
        pdfOut.append("0000000000 65535 f \n")
        for (id in 1..maxId) {
            pdfOut.append(offsets[id].toString().padStart(10, '0')).append(" 00000 n \n")
        }
        pdfOut.append("trailer\n<< /Size ${maxId + 1} /Root 1 0 R >>\n")
        pdfOut.append("startxref\n$xrefOffset\n%%EOF\n")

        return pdfOut.toString().encodeToByteArray()
    }

    /**
     * Menghasilkan berkas Spreadsheet OOXML (.xlsx) valid dengan 2 lembar kerja:
     * Sheet 1 = Ringkasan & Akun, Sheet 2 = Buku Kas.
     */
    fun exportXlsx(report: CashFlowReport): ByteArray {
        val summaryRows = mutableListOf<List<XlsxCell>>()
        summaryRows += listOf(XlsxCell.Text("LAPORAN KEUANGAN ${report.organizationName}"), XlsxCell.Text(""))
        summaryRows += listOf(XlsxCell.Text("Periode"), XlsxCell.Text("${report.startDate} s.d. ${report.endDate}"))
        summaryRows += listOf(XlsxCell.Text("Bendahara"), XlsxCell.Text(report.treasurerName))
        summaryRows += listOf(XlsxCell.Text(""), XlsxCell.Text(""))
        summaryRows += listOf(XlsxCell.Text("Komponen"), XlsxCell.Text("Nominal (IDR)"))
        summaryRows += listOf(XlsxCell.Text("Saldo Awal"), XlsxCell.Num(report.openingBalance))
        summaryRows += listOf(XlsxCell.Text("Pemasukan Operasional"), XlsxCell.Num(report.operationalIncome))
        summaryRows += listOf(XlsxCell.Text("Pengeluaran Operasional"), XlsxCell.Num(report.operationalExpense))
        summaryRows += listOf(XlsxCell.Text("Penyesuaian Kas Opname Bersih"), XlsxCell.Num(report.netAdjustment))
        summaryRows += listOf(XlsxCell.Text("Saldo Akhir"), XlsxCell.Num(report.closingBalance))
        summaryRows += listOf(XlsxCell.Text("Mutasi Transfer (Netral)"), XlsxCell.Num(report.transferVolume))
        summaryRows += listOf(XlsxCell.Text("Sisa Tagihan Iuran"), XlsxCell.Num(report.totalRemainingDues))
        summaryRows += listOf(XlsxCell.Text("Tunggakan Jatuh Tempo"), XlsxCell.Num(report.overdueDues))
        summaryRows += listOf(XlsxCell.Text(""), XlsxCell.Text(""))
        summaryRows += listOf(
            XlsxCell.Text("Nama Akun"),
            XlsxCell.Text("Status"),
            XlsxCell.Text("Saldo Awal"),
            XlsxCell.Text("Total Masuk"),
            XlsxCell.Text("Total Keluar"),
            XlsxCell.Text("Saldo Akhir")
        )
        for (acc in report.accountLines) {
            summaryRows += listOf(
                XlsxCell.Text(acc.accountName),
                XlsxCell.Text(if (acc.isActive) "Aktif" else "Arsip"),
                XlsxCell.Num(acc.openingBalance),
                XlsxCell.Num(acc.totalIn),
                XlsxCell.Num(acc.totalOut),
                XlsxCell.Num(acc.closingBalance)
            )
        }

        val ledgerRows = mutableListOf<List<XlsxCell>>()
        ledgerRows += listOf(
            XlsxCell.Text("Tanggal"),
            XlsxCell.Text("Kode"),
            XlsxCell.Text("Jenis"),
            XlsxCell.Text("Akun"),
            XlsxCell.Text("Kategori/Tujuan"),
            XlsxCell.Text("Keterangan"),
            XlsxCell.Text("Arah"),
            XlsxCell.Text("Nominal (IDR)"),
            XlsxCell.Text("Saldo Berjalan (IDR)")
        )
        for (row in report.ledgerLines) {
            ledgerRows += listOf(
                XlsxCell.Text(row.date),
                XlsxCell.Text(row.code),
                XlsxCell.Text(row.type.dbValue),
                XlsxCell.Text(row.accountName),
                XlsxCell.Text(row.categoryOrTarget),
                XlsxCell.Text(row.description),
                XlsxCell.Text(row.direction.dbValue),
                XlsxCell.Num(row.amount),
                XlsxCell.Num(row.runningOrganizationBalance)
            )
        }

        val entries = linkedMapOf<String, ByteArray>()
        entries["[Content_Types].xml"] = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
              <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
              <Default Extension="xml" ContentType="application/xml"/>
              <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
              <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
              <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
              <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
            </Types>
        """.trimIndent().encodeToByteArray()

        entries["_rels/.rels"] = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
            </Relationships>
        """.trimIndent().encodeToByteArray()

        entries["xl/workbook.xml"] = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                      xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <sheets>
                <sheet name="Ringkasan" sheetId="1" r:id="rId1"/>
                <sheet name="Buku Kas" sheetId="2" r:id="rId2"/>
              </sheets>
            </workbook>
        """.trimIndent().encodeToByteArray()

        entries["xl/_rels/workbook.xml.rels"] = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
              <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
              <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
            </Relationships>
        """.trimIndent().encodeToByteArray()

        entries["xl/styles.xml"] = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts>
              <fills count="1"><fill><patternFill patternType="none"/></fill></fills>
              <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
              <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
              <cellXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/></cellXfs>
            </styleSheet>
        """.trimIndent().encodeToByteArray()

        entries["xl/worksheets/sheet1.xml"] = buildWorksheetXml(summaryRows).encodeToByteArray()
        entries["xl/worksheets/sheet2.xml"] = buildWorksheetXml(ledgerRows).encodeToByteArray()

        return PortableZipCodec.encodeZip(entries)
    }

    private sealed class XlsxCell {
        data class Text(val value: String) : XlsxCell()
        data class Num(val value: Long) : XlsxCell()
    }

    private fun buildWorksheetXml(rows: List<List<XlsxCell>>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        rows.forEachIndexed { rIdx, row ->
            val rowNum = rIdx + 1
            append("""<row r="$rowNum">""")
            row.forEachIndexed { cIdx, cell ->
                val colRef = columnLetters(cIdx) + rowNum
                when (cell) {
                    is XlsxCell.Text -> {
                        val safe = escapeXml(CsvCodec.sanitizeFormulaCell(cell.value))
                        append("""<c r="$colRef" t="inlineStr"><is><t xml:space="preserve">$safe</t></is></c>""")
                    }
                    is XlsxCell.Num -> {
                        append("""<c r="$colRef" t="n"><v>${cell.value}</v></c>""")
                    }
                }
            }
            append("""</row>""")
        }
        append("""</sheetData></worksheet>""")
    }

    private fun columnLetters(zeroBasedCol: Int): String {
        var n = zeroBasedCol + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun escapePdfText(s: String): String {
        val asciiSafe = buildString(s.length) {
            for (ch in s) {
                append(if (ch.code in 32..126) ch else '?')
            }
        }
        return asciiSafe
            .replace("\\", "\\\\")
            .replace("(", "\\(")
            .replace(")", "\\)")
    }
}
