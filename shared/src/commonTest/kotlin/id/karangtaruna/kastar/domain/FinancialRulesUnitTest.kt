package id.karangtaruna.kastar.domain

import id.karangtaruna.kastar.csv.CsvCodec
import id.karangtaruna.kastar.domain.financial.BalanceCalculator
import id.karangtaruna.kastar.domain.financial.MoneyFormatter
import id.karangtaruna.kastar.domain.financial.SafeMoneyMath
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.platform.PrivateAttachmentStorage
import id.karangtaruna.kastar.security.EncryptedBackupCodec
import kotlin.test.*

class FinancialRulesUnitTest {

    @Test
    fun tv005_rupiahParserAndOverflowGuard() {
        assertEquals(150_000L, (MoneyFormatter.parseRupiah("150000") as DomainResult.Success).data)
        assertEquals(150_000L, (MoneyFormatter.parseRupiah("Rp 150.000") as DomainResult.Success).data)
        assertEquals(0L, (MoneyFormatter.parseRupiah("0", allowZero = true) as DomainResult.Success).data)

        // Tolak nol bila allowZero = false, negatif, desimal/koma, format titik salah, dan overflow
        assertTrue(MoneyFormatter.parseRupiah("0", allowZero = false).isFailure)
        assertTrue(MoneyFormatter.parseRupiah("-5000").isFailure)
        assertTrue(MoneyFormatter.parseRupiah("15.000,50").isFailure)
        assertTrue(MoneyFormatter.parseRupiah("12.5").isFailure)
        assertTrue(MoneyFormatter.parseRupiah("99999999999999999").isFailure)

        assertFailsWith<ArithmeticException> {
            SafeMoneyMath.addExact(SafeMoneyMath.MAX_SAFE_RUPIAH, 1L)
        }
        assertEquals("Rp1.250.000", MoneyFormatter.formatRupiah(1_250_000L))
        assertEquals("+Rp50.000", MoneyFormatter.formatRupiah(50_000L, showPlusSign = true))
    }

    @Test
    fun tv010_archivedAccountIncludedInOrganizationTotal() {
        val activeAcc = CashAccount("acc-1", "Kas Tunai", AccountType.CASH, isActive = true, createdAt = "2026-12-01T00:00:00Z", updatedAt = "2026-12-01T00:00:00Z")
        val archivedAcc = CashAccount("acc-2", "Bank Lama", AccountType.BANK, isActive = false, createdAt = "2026-12-01T00:00:00Z", updatedAt = "2026-12-02T00:00:00Z", archivedAt = "2026-12-02T00:00:00Z")

        val txs = listOf(
            Transaction("tx-1", "IN-1", TransactionType.INCOME, TransactionPurpose.OPERATIONAL, TransactionStatus.POSTED, "cat-1", null, "2026-12-02", 300_000L, null, "Masuk tunai", null, null, null, null, null, "2026-12-02T00:00:00Z", "2026-12-02T00:00:00Z", "2026-12-02T00:00:00Z"),
            Transaction("tx-2", "IN-2", TransactionType.INCOME, TransactionPurpose.OPERATIONAL, TransactionStatus.POSTED, "cat-1", null, "2026-12-01", 200_000L, null, "Saldo bank lama", null, null, null, null, null, "2026-12-01T00:00:00Z", "2026-12-01T00:00:00Z", "2026-12-01T00:00:00Z")
        )
        val entries = listOf(
            LedgerEntry("le-1", "tx-1", "acc-1", LedgerDirection.IN, 300_000L, "2026-12-02T00:00:00Z"),
            LedgerEntry("le-2", "tx-2", "acc-2", LedgerDirection.IN, 200_000L, "2026-12-01T00:00:00Z")
        )

        val balances = BalanceCalculator.calculateBalancesFromTransactions(listOf(activeAcc, archivedAcc), txs, entries)
        assertEquals(500_000L, BalanceCalculator.calculateOrganizationTotalBalance(balances))
    }

    @Test
    fun tv019_csvParserRfc4180AndFormulaInjectionProtection() {
        val rawCsv = "\uFEFFkode,nama,catatan\r\n\"KT-01\",\"Budi, S.Kom\",\"Baris 1\nBaris \"\"2\"\"\"\r\nKT-02,,Kosong\r\n"
        val parsed = CsvCodec.parse(rawCsv)
        assertEquals(3, parsed.size)
        assertEquals(listOf("kode", "nama", "catatan"), parsed[0])
        assertEquals("Budi, S.Kom", parsed[1][1])
        assertEquals("Baris 1\nBaris \"2\"", parsed[1][2])
        assertEquals("", parsed[2][1])

        // Formula injection neutralization
        val exported = CsvCodec.encodeFormulaSafe(
            headers = listOf("nama", "nominal"),
            rows = listOf(
                listOf("=CMD|' /C calc'!A0", "10000"),
                listOf("+SUM(A1:A2)", "-5000"),
                listOf("@malicious", "25000")
            ),
            includeUtf8Bom = false,
            numericColumnIndices = setOf(1)
        ).decodeToString()

        assertTrue(exported.contains("'=CMD|' /C calc'!A0"))
        assertTrue(exported.contains("'+SUM(A1:A2),-5000"))
        assertTrue(exported.contains("'@malicious"))
    }

    @Test
    fun pathTraversalAndLegacyEncryptionCompatibility() {
        assertFailsWith<IllegalArgumentException> {
            PrivateAttachmentStorage.sanitizeRelativePath("../etc/passwd")
        }
        assertFailsWith<IllegalArgumentException> {
            PrivateAttachmentStorage.sanitizeRelativePath("C:\\Windows\\System32")
        }
        assertEquals("attachments/tx/bukti.jpg", PrivateAttachmentStorage.sanitizeRelativePath("attachments/tx/bukti.jpg"))

        val sample = "Paket Backup Karang Taruna".encodeToByteArray()
        val salt = ByteArray(16) { (it + 1).toByte() }
        val nonce = ByteArray(12) { (it + 3).toByte() }

        val legacyV1 = EncryptedBackupCodec.encryptLegacyV1ForTesting(sample, "rahasia123", salt, nonce)
        assertEquals("KTENC01", EncryptedBackupCodec.detectEncryptionVersion(legacyV1))
        assertContentEquals(sample, EncryptedBackupCodec.decrypt(legacyV1, "rahasia123"))
        assertNull(EncryptedBackupCodec.decrypt(legacyV1, "salah-sandi"))

        val modernV2 = EncryptedBackupCodec.encryptV2(sample, "rahasiaBaru", salt, nonce)
        assertEquals("KTENC02", EncryptedBackupCodec.detectEncryptionVersion(modernV2))
        assertContentEquals(sample, EncryptedBackupCodec.decrypt(modernV2, "rahasiaBaru"))
        // Flip 1 bit pada ciphertext -> harus gagal MAC!
        val tampered = modernV2.copyOf()
        tampered[40] = (tampered[40].toInt() xor 0x01).toByte()
        assertNull(EncryptedBackupCodec.decrypt(tampered, "rahasiaBaru"))
    }
}
