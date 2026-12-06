package id.karangtaruna.kastar.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import id.karangtaruna.kastar.domain.financial.MoneyFormatter
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.repository.CsvImportPreview
import id.karangtaruna.kastar.ui.components.RupiahAmountField
import id.karangtaruna.kastar.ui.components.SemanticBadge
import id.karangtaruna.kastar.ui.theme.KasTarThemeTokens

enum class LainnyaSection(val title: String) {
    HUB("Menu Operasional & Alat"),
    REPORTS("Laporan & Ekspor (PDF / CSV / XLSX)"),
    BACKUP_RESTORE("Backup & Restore (.kastar)"),
    CSV_IMPORT_EXPORT("Impor & Ekspor CSV Terkontrol"),
    CASH_OPNAME("Kas Opname & Penyesuaian"),
    BOOK_PERIODS("Tutup Buku Periode"),
    ACTIVITIES_RAB("Kegiatan & Anggaran (RAB)"),
    MASTER_TEMPLATES("Akun Kas, Kategori & Template"),
    AUDIT_SETTINGS("Log Audit & Pengaturan")
}

@Composable
fun LainnyaScreen(
    activeSection: LainnyaSection,
    onSelectSection: (LainnyaSection) -> Unit,
    organization: Organization,
    operator: LocalUser,
    policy: OrganizationPolicy,
    accounts: List<CashAccountWithBalance>,
    categories: List<Category>,
    templates: List<TransactionTemplate>,
    activities: List<ActivitySummary>,
    cashCounts: List<CashCountRecord>,
    bookPeriods: List<BookPeriod>,
    backupHistory: List<BackupHistoryItem>,
    auditLogs: List<AuditLogEntry>,
    currentReport: CashFlowReport?,
    reportStartDate: String,
    reportEndDate: String,
    onUpdateReportRange: (String, String) -> Unit,
    onExportReport: (format: String) -> Unit, // PDF, CSV, XLSX, SHARE
    onCreateAndSaveBackup: (password: String?) -> Unit,
    pendingRestorePreview: BackupPreview?,
    onPickBackupForInspect: (password: String?) -> Unit,
    onConfirmRestoreBackup: (password: String?) -> Unit,
    onCancelRestorePreview: () -> Unit,
    csvPreview: CsvImportPreview?,
    onDownloadCsvTemplate: (CsvImportType) -> Unit,
    onExportTableCsv: (String) -> Unit,
    onPickCsvForPreview: (CsvImportType) -> Unit,
    onConfirmCsvCommit: () -> Unit,
    onClearCsvPreview: () -> Unit,
    defaultDate: String,
    onSubmitCashOpname: (accountId: String, date: String, physical: Long, adjust: Boolean, reason: String?) -> Unit,
    onClosePeriod: (periodKey: String, label: String, start: String, end: String) -> Unit,
    onReopenPeriod: (periodId: String, reason: String) -> Unit,
    onSaveActivity: (name: String, location: String?, itemName: String, plannedAmount: Long) -> Unit,
    onSaveAccount: (name: String, type: AccountType) -> Unit,
    onArchiveAccount: (accountId: String) -> Unit,
    onSaveCategory: (name: String, direction: CategoryDirection) -> Unit,
    onSaveTemplate: (name: String, type: TransactionType, defaultDesc: String, defaultAmount: Long?) -> Unit,
    onUpdatePolicy: (OrganizationPolicy) -> Unit,
    onUpdateOrgProfile: (orgName: String, treasurerName: String) -> Unit,
    onUpdatePin: (currentPin: String?, newPin: String?) -> Unit
) {
    val c = KasTarThemeTokens.colors

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        if (activeSection != LainnyaSection.HUB) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onSelectSection(LainnyaSection.HUB) },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    Spacer(Modifier.width(4.dp))
                    Text("Kembali")
                }
                Text(activeSection.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }

        when (activeSection) {
            LainnyaSection.HUB -> {
                Text("Pusat Operasional Bendahara", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                HubMenuCard(
                    title = "Laporan & Ekspor (PDF / CSV / XLSX)",
                    subtitle = "Lihat buku kas terverifikasi, unduh PDF/Excel, atau bagikan ringkasan.",
                    icon = Icons.Default.Assessment,
                    accent = c.brandBlue,
                    onClick = { onSelectSection(LainnyaSection.REPORTS) }
                )
                HubMenuCard(
                    title = "Backup & Restore (.kastar)",
                    subtitle = "Pindah perangkat aman dengan checksum & enkripsi kata sandi.",
                    icon = Icons.Default.SecurityUpdateGood,
                    accent = c.warningAmber,
                    onClick = { onSelectSection(LainnyaSection.BACKUP_RESTORE) }
                )
                HubMenuCard(
                    title = "Impor & Ekspor CSV Terkontrol",
                    subtitle = "Pratinjau baris valid/duplikat/cut-off sebelum commit all-or-nothing.",
                    icon = Icons.Default.ImportExport,
                    accent = c.transferTeal,
                    onClick = { onSelectSection(LainnyaSection.CSV_IMPORT_EXPORT) }
                )
                HubMenuCard(
                    title = "Kas Opname (Cek Fisik Uang)",
                    subtitle = "Bandingkan uang fisik laci vs saldo sistem & buat penyesuaian beralasan.",
                    icon = Icons.AutoMirrored.Filled.FactCheck,
                    accent = c.incomeGreen,
                    onClick = { onSelectSection(LainnyaSection.CASH_OPNAME) }
                )
                HubMenuCard(
                    title = "Tutup Buku Periode",
                    subtitle = "Simpan snapshot revisi & kunci tanggal periode yang sudah diaudit.",
                    icon = Icons.Default.LockClock,
                    accent = c.duesPurple,
                    onClick = { onSelectSection(LainnyaSection.BOOK_PERIODS) }
                )
                HubMenuCard(
                    title = "Kegiatan & RAB",
                    subtitle = "Pantau rencana anggaran kegiatan vs realisasi pengeluaran tercatat.",
                    icon = Icons.AutoMirrored.Filled.EventNote,
                    accent = c.brandBlue,
                    onClick = { onSelectSection(LainnyaSection.ACTIVITIES_RAB) }
                )
                HubMenuCard(
                    title = "Akun Kas, Kategori & Template",
                    subtitle = "Kelola rekening kas, kategori pemasukan/pengeluaran, dan template cepat.",
                    icon = Icons.Default.Category,
                    accent = c.transferTeal,
                    onClick = { onSelectSection(LainnyaSection.MASTER_TEMPLATES) }
                )
                HubMenuCard(
                    title = "Log Audit & Pengaturan",
                    subtitle = "Profil Karang Taruna, PIN lokal, tema gelap/terang, & jejak audit.",
                    icon = Icons.Default.Settings,
                    accent = c.expenseRed,
                    onClick = { onSelectSection(LainnyaSection.AUDIT_SETTINGS) }
                )
            }

            LainnyaSection.REPORTS -> {
                var sDate by remember(reportStartDate) { mutableStateOf(reportStartDate) }
                var eDate by remember(reportEndDate) { mutableStateOf(reportEndDate) }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = sDate,
                        onValueChange = { sDate = it },
                        label = { Text("Mulai (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = eDate,
                        onValueChange = { eDate = it },
                        label = { Text("Sampai (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Button(
                    onClick = { onUpdateReportRange(sDate, eDate) },
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Hitung Ulang Laporan")
                }

                currentReport?.let { rep ->
                    Card(shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, c.cardBorder)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(16.dp)) {
                            Text("Ringkasan Arus Kas (${rep.startDate} s.d. ${rep.endDate})", fontWeight = FontWeight.Bold)
                            Text("Saldo Awal: ${MoneyFormatter.formatRupiah(rep.openingBalance)}")
                            Text("Pemasukan Operasional: +${MoneyFormatter.formatRupiah(rep.operationalIncome)}", color = c.incomeGreen)
                            Text("Pengeluaran Operasional: -${MoneyFormatter.formatRupiah(rep.operationalExpense)}", color = c.expenseRed)
                            Text("Penyesuaian Kas Opname Bersih: ${MoneyFormatter.formatRupiah(rep.netAdjustment, showPlusSign = true)}")
                            HorizontalDivider()
                            Text(
                                "Saldo Akhir: ${MoneyFormatter.formatRupiah(rep.closingBalance)}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = c.brandBlue
                            )
                            Text("Mutasi Transfer Antar-Akun (Netral): ${MoneyFormatter.formatRupiah(rep.transferVolume)}", style = MaterialTheme.typography.bodySmall)
                            Text("Sisa Tagihan Iuran: ${MoneyFormatter.formatRupiah(rep.totalRemainingDues)} (Jatuh Tempo: ${MoneyFormatter.formatRupiah(rep.overdueDues)})", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { onExportReport("PDF") }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) { Text("Simpan PDF") }
                        Button(onClick = { onExportReport("XLSX") }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) { Text("Simpan XLSX") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { onExportReport("CSV") }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) { Text("Simpan CSV") }
                        OutlinedButton(onClick = { onExportReport("SHARE") }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) { Text("Bagikan Ringkasan") }
                    }
                }
            }

            LainnyaSection.BACKUP_RESTORE -> {
                var backupPassword by remember { mutableStateOf("") }
                var restorePassword by remember { mutableStateOf("") }

                Card(shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, c.cardBorder)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(16.dp)) {
                        Text("Buat Paket Backup Penuh (.kastar)", fontWeight = FontWeight.Bold)
                        Text(
                            "Berisi seluruh buku kas, anggota, iuran, tutup buku, audit, dan berkas bukti. Status backup hanya tercatat berhasil setelah file benar-benar disimpan di perangkat.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedTextField(
                            value = backupPassword,
                            onValueChange = { backupPassword = it },
                            label = { Text("Kata Sandi Enkripsi Backup (Opsional, direkomendasikan)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onCreateAndSaveBackup(backupPassword.ifBlank { null }) },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.SaveAlt, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Buat & Simpan File .kastar")
                        }
                    }
                }

                Card(shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, c.cardBorder)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(16.dp)) {
                        Text("Pulihkan (Restore) dari File .kastar", fontWeight = FontWeight.Bold)
                        Text(
                            "PERINGATAN: Restore bukan sinkronisasi/merge. Data lokal saat ini akan diganti hanya setelah validasi penuh di database staging lulus.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.expenseRed
                        )
                        OutlinedTextField(
                            value = restorePassword,
                            onValueChange = { restorePassword = it },
                            label = { Text("Kata Sandi Backup (Isi bila berkas terenkripsi)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = { onPickBackupForInspect(restorePassword.ifBlank { null }) },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Pilih File .kastar untuk Pratinjau")
                        }

                        if (pendingRestorePreview != null) {
                            Surface(color = c.warningContainer, contentColor = c.onWarningContainer, shape = RoundedCornerShape(12.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(12.dp)) {
                                    Text("Pratinjau Paket Backup Valid:", fontWeight = FontWeight.Bold)
                                    Text("Organisasi: ${pendingRestorePreview.organizationName}")
                                    Text("Dibuat: ${pendingRestorePreview.createdAt} (${pendingRestorePreview.sourcePlatform})")
                                    Text("Enkripsi: ${pendingRestorePreview.encryptionVersion ?: "Tidak terenkripsi"}")
                                    Text("Transaksi: ${pendingRestorePreview.recordCounts["transactions"] ?: 0} | Anggota: ${pendingRestorePreview.recordCounts["members"] ?: 0} | Lampiran: ${pendingRestorePreview.attachmentCount}")
                                    Spacer(Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = onCancelRestorePreview, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                            Text("Batal")
                                        }
                                        Button(
                                            onClick = { onConfirmRestoreBackup(restorePassword.ifBlank { null }) },
                                            colors = ButtonDefaults.buttonColors(containerColor = c.expenseRed),
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                        ) {
                                            Text("Ganti Database & Restore")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Text("Riwayat Backup", fontWeight = FontWeight.Bold)
                backupHistory.take(10).forEach { bh ->
                    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("${bh.fileName} • ${bh.status.label}", fontWeight = FontWeight.SemiBold)
                            Text("Dibuat: ${bh.createdAt} | Dikonfirmasi Simpan: ${bh.savedConfirmedAt ?: "-"}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            LainnyaSection.CSV_IMPORT_EXPORT -> {
                var selectedType by remember { mutableStateOf(CsvImportType.MEMBERS) }

                Text("Pilih Jenis Tabel CSV:", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    CsvImportType.entries.forEach { t ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = { selectedType = t; onClearCsvPreview() },
                            label = { Text(t.label) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onDownloadCsvTemplate(selectedType) },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Unduh Template CSV")
                    }
                    Button(
                        onClick = { onPickCsvForPreview(selectedType) },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Pilih CSV & Pratinjau")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { onExportTableCsv("MEMBERS") }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                        Text("Ekspor Anggota CSV")
                    }
                    OutlinedButton(onClick = { onExportTableCsv("TRANSACTIONS") }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                        Text("Ekspor Transaksi CSV")
                    }
                }

                csvPreview?.let { prev ->
                    Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, c.cardBorder)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
                            Text("Pratinjau CSV: ${prev.fileName}", fontWeight = FontWeight.Bold)
                            Text(
                                "Total: ${prev.totalRows} | Valid: ${prev.validRows} | Invalid: ${prev.invalidRows} | Duplikat: ${prev.duplicateRows} | Cut-off Ditolak: ${prev.cutoffRejectedRows}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            prev.blockingReason?.let { reasonText ->
                                Text(reasonText, color = c.expenseRed, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            }
                            prev.rows.take(15).forEach { r ->
                                Text(
                                    "Baris ${r.rowNumber} [${r.status}]: ${r.summary}" + (r.errorMessage?.let { " — $it" } ?: ""),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = onClearCsvPreview, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Tutup") }
                                if (prev.canCommit) {
                                    Button(onClick = onConfirmCsvCommit, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                        Text("Konfirmasi & Commit Impor")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            LainnyaSection.CASH_OPNAME -> {
                val activeAccs = accounts.filter { it.account.isActive }
                var selectedAccId by remember(activeAccs) { mutableStateOf(activeAccs.firstOrNull()?.account?.id.orEmpty()) }
                var countDate by remember { mutableStateOf(defaultDate) }
                var physicalRaw by remember { mutableStateOf("0") }
                var createAdjustment by remember { mutableStateOf(false) }
                var reason by remember { mutableStateOf("") }

                val currentSysBal = activeAccs.firstOrNull { it.account.id == selectedAccId }?.balance ?: 0L
                val parsedPhys = (MoneyFormatter.parseRupiah(physicalRaw.ifBlank { "0" }, allowZero = true) as? DomainResult.Success)?.data ?: 0L
                val diff = parsedPhys - currentSysBal

                Card(shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, c.cardBorder)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(16.dp)) {
                        Text("Hitung Uang Fisik (Kas Opname)", fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            activeAccs.forEach { ab ->
                                FilterChip(
                                    selected = selectedAccId == ab.account.id,
                                    onClick = { selectedAccId = ab.account.id },
                                    label = { Text("${ab.account.name} (${MoneyFormatter.formatRupiah(ab.balance)})") },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }
                        OutlinedTextField(
                            value = countDate,
                            onValueChange = { countDate = it },
                            label = { Text("Tanggal Opname (YYYY-MM-DD)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        RupiahAmountField(
                            rawValue = physicalRaw,
                            onValueChange = { physicalRaw = it },
                            label = "Jumlah Uang Fisik Dihitung",
                            allowZero = true
                        )
                        Text(
                            "Saldo Sistem Saat Ini: ${MoneyFormatter.formatRupiah(currentSysBal)} | Selisih (Fisik - Sistem): ${MoneyFormatter.formatRupiah(diff, showPlusSign = true)}",
                            fontWeight = FontWeight.Bold,
                            color = if (diff == 0L) c.incomeGreen else c.warningAmber
                        )

                        if (diff != 0L) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = createAdjustment, onCheckedChange = { createAdjustment = it })
                                Text("Buat transaksi Penyesuaian Kas Opname otomatis")
                            }
                            if (createAdjustment) {
                                OutlinedTextField(
                                    value = reason,
                                    onValueChange = { reason = it },
                                    label = { Text("Alasan Selisih Kas (Wajib) *") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        Button(
                            onClick = {
                                onSubmitCashOpname(selectedAccId, countDate, parsedPhys, createAdjustment && diff != 0L, reason)
                            },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Simpan Hasil Kas Opname")
                        }
                    }
                }

                cashCounts.forEach { cc ->
                    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("${cc.countDate} • ${cc.accountName}", fontWeight = FontWeight.Bold)
                            Text("Sistem: ${MoneyFormatter.formatRupiah(cc.systemAmount)} | Fisik: ${MoneyFormatter.formatRupiah(cc.physicalAmount)} | Selisih: ${MoneyFormatter.formatRupiah(cc.differenceAmount, showPlusSign = true)}")
                            if (!cc.reason.isNullOrBlank()) Text("Catatan: ${cc.reason}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            LainnyaSection.BOOK_PERIODS -> {
                var periodKey by remember { mutableStateOf(defaultDate.take(7)) }
                var label by remember { mutableStateOf("Tutup Buku ${defaultDate.take(7)}") }
                var startDate by remember { mutableStateOf("${defaultDate.take(7)}-01") }
                var endDate by remember { mutableStateOf(defaultDate) }
                var reopenTarget by remember { mutableStateOf<BookPeriod?>(null) }
                var reopenReason by remember { mutableStateOf("") }

                Card(shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, c.cardBorder)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(16.dp)) {
                        Text("Tutup Buku Periode", fontWeight = FontWeight.Bold)
                        Text(
                            "Menyimpan snapshot revisi permanen dan mengunci tanggal periode. Tutup buku TIDAK membuat transaksi saldo awal baru.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedTextField(value = periodKey, onValueChange = { periodKey = it }, label = { Text("Kode Periode") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Nama Periode") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = startDate, onValueChange = { startDate = it }, label = { Text("Mulai") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = endDate, onValueChange = { endDate = it }, label = { Text("Akhir") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Button(
                            onClick = { onClosePeriod(periodKey, label, startDate, endDate) },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Konfirmasi Tutup Buku")
                        }
                    }
                }

                bookPeriods.forEach { bp ->
                    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(14.dp)) {
                            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("${bp.label} (${bp.startDate}..${bp.endDate})", fontWeight = FontWeight.Bold)
                                SemanticBadge(
                                    label = "${bp.status.label} • Rev ${bp.latestRevision}",
                                    icon = if (bp.status == BookPeriodStatus.CLOSED) Icons.Default.Lock else Icons.Default.LockOpen,
                                    containerColor = if (bp.status == BookPeriodStatus.CLOSED) c.duesContainer else c.warningContainer,
                                    contentColor = if (bp.status == BookPeriodStatus.CLOSED) c.onDuesContainer else c.onWarningContainer
                                )
                            }
                            Text("Riwayat Snapshot/Event: ${bp.events.size} kejadian tercatat", style = MaterialTheme.typography.bodySmall)
                            if (bp.status == BookPeriodStatus.CLOSED) {
                                OutlinedButton(
                                    onClick = { reopenTarget = bp; reopenReason = "" },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Buka Kembali (Wajib Alasan)")
                                }
                            }
                        }
                    }
                }

                reopenTarget?.let { target ->
                    AlertDialog(
                        onDismissRequest = { reopenTarget = null },
                        title = { Text("Buka Kembali ${target.label}") },
                        text = {
                            OutlinedTextField(
                                value = reopenReason,
                                onValueChange = { reopenReason = it },
                                label = { Text("Alasan Pembukaan Kembali *") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    onReopenPeriod(target.id, reopenReason)
                                    reopenTarget = null
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Buka Periode")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { reopenTarget = null }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text("Batal")
                            }
                        }
                    )
                }
            }

            LainnyaSection.ACTIVITIES_RAB -> {
                var actName by remember { mutableStateOf("") }
                var actLoc by remember { mutableStateOf("") }
                var rabItemName by remember { mutableStateOf("Anggaran Utama") }
                var rabAmountRaw by remember { mutableStateOf("500000") }

                Card(shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, c.cardBorder)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
                        Text("Tambah Kegiatan & RAB", fontWeight = FontWeight.Bold)
                        Text("Catatan: Anggaran RAB tidak pernah menambah saldo kas organisasi.", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(value = actName, onValueChange = { actName = it }, label = { Text("Nama Kegiatan *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = actLoc, onValueChange = { actLoc = it }, label = { Text("Lokasi (Opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = rabItemName, onValueChange = { rabItemName = it }, label = { Text("Nama Pos RAB") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        RupiahAmountField(rawValue = rabAmountRaw, onValueChange = { rabAmountRaw = it }, label = "Rencana Anggaran (RAB)", allowZero = true)
                        Button(
                            onClick = {
                                val amt = (MoneyFormatter.parseRupiah(rabAmountRaw.ifBlank { "0" }, allowZero = true) as? DomainResult.Success)?.data ?: 0L
                                onSaveActivity(actName, actLoc, rabItemName, amt)
                                actName = ""
                            },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Simpan Kegiatan")
                        }
                    }
                }

                activities.forEach { act ->
                    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(act.activity.name, fontWeight = FontWeight.Bold)
                            Text("Rencana RAB: ${MoneyFormatter.formatRupiah(act.totalPlannedBudget)} | Realisasi Pengeluaran: ${MoneyFormatter.formatRupiah(act.totalRealizedExpense)} | Sisa RAB: ${MoneyFormatter.formatRupiah(act.remainingBudget)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            LainnyaSection.MASTER_TEMPLATES -> {
                var accName by remember { mutableStateOf("") }
                var accType by remember { mutableStateOf(AccountType.BANK) }
                var catName by remember { mutableStateOf("") }
                var catDir by remember { mutableStateOf(CategoryDirection.EXPENSE) }
                var tplName by remember { mutableStateOf("") }
                var tplType by remember { mutableStateOf(TransactionType.EXPENSE) }
                var tplDesc by remember { mutableStateOf("") }
                var tplAmtRaw by remember { mutableStateOf("") }

                Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                        Text("Tambah Akun Kas Baru", fontWeight = FontWeight.Bold)
                        OutlinedTextField(value = accName, onValueChange = { accName = it }, label = { Text("Nama Akun Kas") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AccountType.entries.forEach { t ->
                                FilterChip(selected = accType == t, onClick = { accType = t }, label = { Text(t.label) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp))
                            }
                        }
                        Button(onClick = { onSaveAccount(accName, accType); accName = "" }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Tambah Akun") }

                        accounts.forEach { ab ->
                            Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text("${ab.account.name} (${MoneyFormatter.formatRupiah(ab.balance)})" + if (!ab.account.isActive) " [Arsip]" else "")
                                if (ab.account.isActive && accounts.count { it.account.isActive } > 1) {
                                    TextButton(onClick = { onArchiveAccount(ab.account.id) }) { Text("Arsipkan") }
                                }
                            }
                        }
                    }
                }

                Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                        Text("Tambah Kategori (${categories.size} terdaftar)", fontWeight = FontWeight.Bold)
                        OutlinedTextField(value = catName, onValueChange = { catName = it }, label = { Text("Nama Kategori") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CategoryDirection.entries.forEach { d ->
                                FilterChip(selected = catDir == d, onClick = { catDir = d }, label = { Text(d.label) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp))
                            }
                        }
                        Button(onClick = { onSaveCategory(catName, catDir); catName = "" }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Simpan Kategori") }
                    }
                }

                Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                        Text("Template Transaksi (${templates.size} template)", fontWeight = FontWeight.Bold)
                        OutlinedTextField(value = tplName, onValueChange = { tplName = it }, label = { Text("Nama Tombol Template") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(TransactionType.INCOME, TransactionType.EXPENSE, TransactionType.TRANSFER).forEach { t ->
                                FilterChip(selected = tplType == t, onClick = { tplType = t }, label = { Text(t.label) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp))
                            }
                        }
                        OutlinedTextField(value = tplDesc, onValueChange = { tplDesc = it }, label = { Text("Keterangan Default") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = tplAmtRaw, onValueChange = { tplAmtRaw = it.filter { ch -> ch.isDigit() } }, label = { Text("Nominal Default (Opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                onSaveTemplate(tplName, tplType, tplDesc, tplAmtRaw.toLongOrNull())
                                tplName = ""; tplDesc = ""; tplAmtRaw = ""
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) { Text("Simpan Template") }
                    }
                }
            }

            LainnyaSection.AUDIT_SETTINGS -> {
                var orgName by remember(organization) { mutableStateOf(organization.name) }
                var treasName by remember(operator) { mutableStateOf(operator.displayName) }
                var currentPin by remember { mutableStateOf("") }
                var newPin by remember { mutableStateOf("") }

                Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                        Text("Profil Karang Taruna & Bendahara", fontWeight = FontWeight.Bold)
                        OutlinedTextField(value = orgName, onValueChange = { orgName = it }, label = { Text("Nama Karang Taruna") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = treasName, onValueChange = { treasName = it }, label = { Text("Nama Bendahara") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(onClick = { onUpdateOrgProfile(orgName, treasName) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Simpan Profil") }
                    }
                }

                Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                        Text("Tampilan & Aksesibilitas", fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("SYSTEM" to "Ikuti Sistem", "LIGHT" to "Terang", "DARK" to "Gelap").forEach { (k, lbl) ->
                                FilterChip(
                                    selected = policy.darkThemePreference == k,
                                    onClick = { onUpdatePolicy(policy.copy(darkThemePreference = k)) },
                                    label = { Text(lbl) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = policy.reducedMotion,
                                onCheckedChange = { onUpdatePolicy(policy.copy(reducedMotion = it)) }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Kurangi Animasi (Reduced Motion)")
                        }
                    }
                }

                Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                        Text("PIN Keamanan Lokal", fontWeight = FontWeight.Bold)
                        if (operator.hasPinConfigured) {
                            OutlinedTextField(value = currentPin, onValueChange = { currentPin = it.filter { c -> c.isDigit() }.take(6) }, label = { Text("PIN Saat Ini") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        OutlinedTextField(value = newPin, onValueChange = { newPin = it.filter { c -> c.isDigit() }.take(6) }, label = { Text("PIN Baru (4–6 angka, kosongkan untuk hapus PIN)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                        Button(onClick = { onUpdatePin(currentPin.ifBlank { null }, newPin.ifBlank { null }); currentPin = ""; newPin = "" }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                            Text("Perbarui PIN")
                        }
                    }
                }

                Text("Jejak Audit Terbaru (${auditLogs.size})", fontWeight = FontWeight.Bold)
                auditLogs.take(25).forEach { log ->
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("${log.action} • ${log.entityType}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                            Text("${log.createdAt} ${log.reason?.let { "• Alasan: $it" } ?: ""}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HubMenuCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, KasTarThemeTokens.colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 68.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null)
        }
    }
}
