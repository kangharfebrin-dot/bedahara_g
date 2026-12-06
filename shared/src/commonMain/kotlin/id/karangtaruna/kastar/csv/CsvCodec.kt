package id.karangtaruna.kastar.csv

class CsvParseException(message: String) : IllegalArgumentException(message)

/**
 * Parser & Encoder CSV patuh RFC-4180:
 * - Menangani UTF-8 BOM (\uFEFF), tanda kutip ganda (""), koma di dalam kutip,
 *   baris baru (\n / \r\n) di dalam kutip, serta sel kosong.
 * - Mencegah CSV / Spreadsheet Formula Injection saat ekspor.
 */
object CsvCodec {

    private val DANGEROUS_FORMULA_PREFIXES = charArrayOf('=', '+', '-', '@', '\t', '\r')
    private val PLAIN_SIGNED_INTEGER = Regex("""^-?\d+$""")

    fun parse(rawInput: String): List<List<String>> {
        val text = if (rawInput.startsWith("\uFEFF")) rawInput.substring(1) else rawInput
        if (text.isBlank()) return emptyList()

        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val currentCell = StringBuilder()
        var inQuotes = false
        var justClosedQuote = false
        var i = 0

        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        currentCell.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                        justClosedQuote = true
                        i++
                        continue
                    }
                } else {
                    currentCell.append(ch)
                    i++
                    continue
                }
            } else {
                when (ch) {
                    '"' -> {
                        if (currentCell.isNotEmpty() || justClosedQuote) {
                            throw CsvParseException("Tanda kutip tidak valid di tengah sel pada posisi $i.")
                        }
                        inQuotes = true
                        i++
                    }
                    ',' -> {
                        currentRow.add(currentCell.toString())
                        currentCell.clear()
                        justClosedQuote = false
                        i++
                    }
                    '\r' -> {
                        currentRow.add(currentCell.toString())
                        currentCell.clear()
                        justClosedQuote = false
                        if (currentRow.any { it.isNotEmpty() } || currentRow.size > 1) {
                            rows.add(currentRow)
                        }
                        currentRow = mutableListOf()
                        if (i + 1 < text.length && text[i + 1] == '\n') {
                            i += 2
                        } else {
                            i++
                        }
                    }
                    '\n' -> {
                        currentRow.add(currentCell.toString())
                        currentCell.clear()
                        justClosedQuote = false
                        if (currentRow.any { it.isNotEmpty() } || currentRow.size > 1) {
                            rows.add(currentRow)
                        }
                        currentRow = mutableListOf()
                        i++
                    }
                    else -> {
                        if (justClosedQuote && !ch.isWhitespace()) {
                            throw CsvParseException("Karakter tak terduga sesudah kutip penutup pada posisi $i.")
                        }
                        if (!justClosedQuote) {
                            currentCell.append(ch)
                        }
                        i++
                    }
                }
            }
        }

        if (inQuotes) {
            throw CsvParseException("Tanda kutip CSV tidak ditutup sampai akhir berkas.")
        }

        if (currentCell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(currentCell.toString())
            if (currentRow.any { it.isNotEmpty() } || currentRow.size > 1) {
                rows.add(currentRow)
            }
        }

        return rows
    }

    fun sanitizeFormulaCell(value: String, allowSignedInteger: Boolean = false): String {
        if (value.isEmpty()) return value
        if (allowSignedInteger && PLAIN_SIGNED_INTEGER.matches(value)) return value
        val firstNonSpace = value.trimStart().firstOrNull()
        val startsDangerous = value.first() in DANGEROUS_FORMULA_PREFIXES ||
            (firstNonSpace != null && firstNonSpace in DANGEROUS_FORMULA_PREFIXES)
        return if (startsDangerous) "'$value" else value
    }

    fun encodeFormulaSafe(
        headers: List<String>,
        rows: List<List<String>>,
        includeUtf8Bom: Boolean = true,
        numericColumnIndices: Set<Int> = emptySet()
    ): ByteArray {
        val sb = StringBuilder()
        if (includeUtf8Bom) {
            sb.append('\uFEFF')
        }
        sb.appendLine(headers.joinToString(",") { escapeCsvCell(sanitizeFormulaCell(it)) })
        for (row in rows) {
            val line = row.mapIndexed { idx, cell ->
                val sanitized = sanitizeFormulaCell(cell, allowSignedInteger = idx in numericColumnIndices)
                escapeCsvCell(sanitized)
            }.joinToString(",")
            sb.appendLine(line)
        }
        return sb.toString().encodeToByteArray()
    }

    private fun escapeCsvCell(cell: String): String {
        val needsQuotes = cell.contains(',') || cell.contains('"') || cell.contains('\n') || cell.contains('\r')
        return if (needsQuotes) {
            "\"${cell.replace("\"", "\"\"")}\""
        } else {
            cell
        }
    }
}
