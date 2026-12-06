package id.karangtaruna.kastar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.karangtaruna.kastar.app.KasTarContainer
import id.karangtaruna.kastar.domain.financial.ShareTextFormatter
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.repository.CsvImportPreview
import id.karangtaruna.kastar.domain.validation.DateAndInputValidator
import id.karangtaruna.kastar.report.ReportExporters
import id.karangtaruna.kastar.ui.navigation.BackActionResult
import id.karangtaruna.kastar.ui.navigation.KasTarNavigationState
import id.karangtaruna.kastar.ui.platform.BackNavigationController
import id.karangtaruna.kastar.ui.platform.NoOpSystemFileActions
import id.karangtaruna.kastar.ui.platform.PickedDeviceFile
import id.karangtaruna.kastar.ui.platform.SystemFileActions
import id.karangtaruna.kastar.ui.screens.*
import id.karangtaruna.kastar.ui.theme.KasTarTheme
import kotlinx.coroutines.launch

enum class MainNavTab(val label: String) {
    BERANDA("Beranda"),
    TRANSAKSI("Transaksi"),
    IURAN("Iuran"),
    LAINNYA("Lainnya")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KasTarApp(
    container: KasTarContainer,
    fileActions: SystemFileActions = NoOpSystemFileActions,
    backNavigationController: BackNavigationController = remember { BackNavigationController() }
) {
    var refreshTick by remember { mutableStateOf(0) }
    fun triggerRefresh() { refreshTick++ }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun notifyUser(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    val today = remember(refreshTick) { container.timeAndIdProvider.todayLocalDate() }
    val defaultCutOff = remember(today) { DateAndInputValidator.yesterdayFrom(today) }
    val organization = remember(refreshTick) { container.organizationRepository.getOrganization() }
    val policy = remember(refreshTick) { container.organizationRepository.getPolicy() }

    // Cek migrasi operator tunggal apabila berasal dari restore/upgrade DB lama
    var ambiguousCandidates by remember { mutableStateOf<List<LocalUser>?>(null) }
    val activeOperator = remember(refreshTick, organization) {
        if (organization == null) {
            null
        } else {
            val op = container.organizationRepository.getActiveOperator()
            if (op != null) {
                ambiguousCandidates = null
                op
            } else {
                when (val mig = container.organizationRepository.migrateToSingleOperator(null)) {
                    is DomainResult.Success -> {
                        ambiguousCandidates = null
                        mig.data
                    }
                    is DomainResult.Failure -> {
                        val err = mig.error
                        if (err is DomainError.AmbiguousOperatorMigration) {
                            ambiguousCandidates = err.candidates
                        }
                        null
                    }
                }
            }
        }
    }

    var unlockedOperatorId by remember { mutableStateOf<String?>(null) }
    var setupError by remember { mutableStateOf<String?>(null) }
    var pinError by remember { mutableStateOf<String?>(null) }

    // State navigasi & back stack terpusat
    var navState by remember { mutableStateOf(KasTarNavigationState()) }
    fun navigateToTab(target: MainNavTab) {
        navState = navState.navigateToTab(target)
    }
    fun navigateToLainnyaSection(section: LainnyaSection) {
        navState = navState.navigateToLainnyaSection(section)
    }

    // State Form & Detail Transaksi
    var showTxForm by remember { mutableStateOf(false) }
    var txFormType by remember { mutableStateOf(TransactionType.INCOME) }
    var editingDraft by remember { mutableStateOf<TransactionDetail?>(null) }
    var returnToDetailTxIdAfterForm by remember { mutableStateOf<String?>(null) }
    var replacingVoided by remember { mutableStateOf<TransactionDetail?>(null) }
    var prefillAmount by remember { mutableStateOf<Long?>(null) }
    var prefillAccId by remember { mutableStateOf<String?>(null) }
    var prefillSecAccId by remember { mutableStateOf<String?>(null) }
    var prefillCatId by remember { mutableStateOf<String?>(null) }
    var prefillDesc by remember { mutableStateOf("") }
    var txFormError by remember { mutableStateOf<String?>(null) }

    var inspectingTransactionId by remember { mutableStateOf<String?>(null) }
    var txDetailError by remember { mutableStateOf<String?>(null) }

    // State Iuran
    var duesPeriodKey by remember { mutableStateOf(today.take(7)) }
    var selectedDuesTypeId by remember { mutableStateOf<String?>(null) }
    val activeAccounts = remember(refreshTick) { container.masterDataRepository.getAllCashAccounts(activeOnly = true) }
    var selectedReceivingAccountId by remember(activeAccounts) {
        mutableStateOf(activeAccounts.firstOrNull()?.id.orEmpty())
    }
    var latestReceipt by remember { mutableStateOf<DuesReceipt?>(null) }

    // State Laporan, CSV & Backup
    val defaultMonthBounds = remember(today) { DateAndInputValidator.monthBounds(today.take(7)) }
    var reportStart by remember { mutableStateOf(defaultMonthBounds.first) }
    var reportEnd by remember { mutableStateOf(defaultMonthBounds.second) }

    var pendingRestoreFile by remember { mutableStateOf<PickedDeviceFile?>(null) }
    var pendingRestorePreview by remember { mutableStateOf<BackupPreview?>(null) }

    var pendingCsvType by remember { mutableStateOf(CsvImportType.MEMBERS) }
    var pendingCsvFile by remember { mutableStateOf<PickedDeviceFile?>(null) }
    var csvPreview by remember { mutableStateOf<CsvImportPreview?>(null) }

    // Handler Back Android terpusat yang selalu membaca state terbaru via rememberUpdatedState
    val latestBackHandler by rememberUpdatedState(
        newValue = {
            when {
                // Setup awal: jangan lewati atau keluar aplikasi
                organization == null -> {
                    setupError = "Selesaikan pengaturan awal terlebih dahulu untuk menggunakan KasTar."
                    true
                }
                // Konsolidasi operator lama: pertahankan layar sampai dipilih
                ambiguousCandidates != null && activeOperator == null -> {
                    true
                }
                // Layar kunci PIN: jangan lewati keamanan PIN atau tutup aplikasi
                activeOperator != null && activeOperator.hasPinConfigured && unlockedOperatorId != activeOperator.id -> {
                    pinError = "Masukkan PIN Bendahara untuk membuka buku kas."
                    true
                }
                // Tutup dialog/overlay aktif di dalam KasTar
                latestReceipt != null -> {
                    latestReceipt = null
                    true
                }
                inspectingTransactionId != null -> {
                    inspectingTransactionId = null
                    true
                }
                pendingRestorePreview != null -> {
                    pendingRestorePreview = null
                    pendingRestoreFile = null
                    true
                }
                csvPreview != null -> {
                    csvPreview = null
                    pendingCsvFile = null
                    true
                }
                else -> {
                    val (nextState, result) = navState.navigateBack()
                    navState = nextState
                    if (result is BackActionResult.StayAtBeranda) {
                        notifyUser("Anda berada di Beranda. Gunakan tombol Home untuk berpindah aplikasi.")
                    }
                    true
                }
            }
        }
    )

    DisposableEffect(backNavigationController) {
        backNavigationController.setHandler { latestBackHandler() }
        onDispose {
            backNavigationController.setHandler(null)
        }
    }

    KasTarTheme(
        darkThemePreference = policy.darkThemePreference,
        reducedMotion = policy.reducedMotion
    ) {
        if (organization == null) {
            InitialSetupScreen(
                defaultCutOffDate = defaultCutOff,
                nextOperationalDate = today,
                errorMessage = setupError,
                onSubmit = { cmd ->
                    when (val res = container.setupSingleTreasurer(cmd)) {
                        is DomainResult.Success -> {
                            setupError = null
                            triggerRefresh()
                        }
                        is DomainResult.Failure -> {
                            setupError = res.error.message
                        }
                    }
                }
            )
            return@KasTarTheme
        }

        val candidates = ambiguousCandidates
        if (candidates != null && activeOperator == null) {
            LegacyOperatorConsolidationScreen(
                candidates = candidates,
                onSelectOperator = { chosenId ->
                    when (val res = container.organizationRepository.migrateToSingleOperator(chosenId)) {
                        is DomainResult.Success -> {
                            ambiguousCandidates = null
                            triggerRefresh()
                        }
                        is DomainResult.Failure -> notifyUser(res.error.message)
                    }
                }
            )
            return@KasTarTheme
        }

        val operator = activeOperator ?: return@KasTarTheme

        if (operator.hasPinConfigured && unlockedOperatorId != operator.id) {
            PinUnlockScreen(
                organizationName = organization.name,
                treasurerName = operator.displayName,
                errorMessage = pinError,
                onUnlock = { pinInput ->
                    when (val res = container.verifyPin(pinInput)) {
                        is DomainResult.Success -> {
                            pinError = null
                            unlockedOperatorId = res.data.id
                        }
                        is DomainResult.Failure -> {
                            pinError = res.error.message
                        }
                    }
                }
            )
            return@KasTarTheme
        }

        // Data terhitung untuk layar utama
        val dashboardSummary = remember(refreshTick) { container.getDashboardSummary().getOrNull() }
        val allTransactions = remember(refreshTick) { container.transactionRepository.getRecentTransactionDetails(limit = 300) }
        val allTemplates = remember(refreshTick) { container.transactionRepository.getAllTemplates() }
        val incomeCategories = remember(refreshTick) { container.masterDataRepository.getAllCategories(CategoryDirection.INCOME, activeOnly = true) }
        val expenseCategories = remember(refreshTick) { container.masterDataRepository.getAllCategories(CategoryDirection.EXPENSE, activeOnly = true) }
        val allCategories = remember(refreshTick) { container.masterDataRepository.getAllCategories(activeOnly = false) }
        val accountBalances = remember(refreshTick) { container.masterDataRepository.getAccountBalances() }
        val duesTypes = remember(refreshTick) { container.duesRepository.getAllDuesTypes(activeOnly = false) }
        val bills = remember(refreshTick, duesPeriodKey, selectedDuesTypeId) {
            container.duesRepository.getBillDetails(
                periodKey = duesPeriodKey.ifBlank { null },
                duesTypeId = selectedDuesTypeId,
                referenceDate = today
            )
        }
        val members = remember(refreshTick) { container.masterDataRepository.getAllMembers() }
        val activities = remember(refreshTick) { container.operationalRepository.getAllActivities() }
        val cashCounts = remember(refreshTick) { container.operationalRepository.getAllCashCounts() }
        val bookPeriods = remember(refreshTick) { container.operationalRepository.getAllBookPeriods() }
        val backupHistory = remember(refreshTick) { container.backupRepository.getBackupHistory() }
        val auditLogs = remember(refreshTick) { container.organizationRepository.getAuditLogs(limit = 50) }
        val currentReport = remember(refreshTick, reportStart, reportEnd) {
            container.generateReport(reportStart, reportEnd).getOrNull()
        }

        fun openFreshTxForm(type: TransactionType) {
            txFormType = type
            editingDraft = null
            returnToDetailTxIdAfterForm = null
            replacingVoided = null
            prefillAmount = null
            prefillAccId = null
            prefillSecAccId = null
            prefillCatId = null
            prefillDesc = ""
            txFormError = null
            showTxForm = true
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("KasTar — ${organization.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                            Text("Bendahara: ${operator.displayName} • Offline", style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    actions = {
                        if (operator.hasPinConfigured) {
                            IconButton(onClick = { unlockedOperatorId = null }) {
                                Icon(Icons.Default.Lock, contentDescription = "Kunci Aplikasi")
                            }
                        }
                    }
                )
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = navState.selectedTab == MainNavTab.BERANDA,
                        onClick = { navigateToTab(MainNavTab.BERANDA) },
                        icon = { Icon(Icons.Default.Dashboard, contentDescription = null) },
                        label = { Text("Beranda") }
                    )
                    NavigationBarItem(
                        selected = navState.selectedTab == MainNavTab.TRANSAKSI,
                        onClick = { navigateToTab(MainNavTab.TRANSAKSI) },
                        icon = { Icon(Icons.Default.SwapVert, contentDescription = null) },
                        label = { Text("Transaksi") }
                    )
                    NavigationBarItem(
                        selected = navState.selectedTab == MainNavTab.IURAN,
                        onClick = { navigateToTab(MainNavTab.IURAN) },
                        icon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null) },
                        label = { Text("Iuran") }
                    )
                    NavigationBarItem(
                        selected = navState.selectedTab == MainNavTab.LAINNYA,
                        onClick = { navigateToTab(MainNavTab.LAINNYA) },
                        icon = { Icon(Icons.Default.Widgets, contentDescription = null) },
                        label = { Text("Lainnya") }
                    )
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                when (navState.selectedTab) {
                    MainNavTab.BERANDA -> {
                        if (dashboardSummary != null) {
                            BerandaScreen(
                                summary = dashboardSummary,
                                onQuickAddTransaction = { openFreshTxForm(it) },
                                onOpenDuesTab = { navigateToTab(MainNavTab.IURAN) },
                                onOpenBackupScreen = {
                                    navigateToLainnyaSection(LainnyaSection.BACKUP_RESTORE)
                                },
                                onShareCashSummary = {
                                    val rep = currentReport ?: container.generateReport(defaultMonthBounds.first, defaultMonthBounds.second).getOrNull()
                                    if (rep != null) {
                                        fileActions.sharePlainText(
                                            chooserTitle = "Bagikan Ringkasan Kas",
                                            text = ShareTextFormatter.formatCashSummary(rep),
                                            onOpened = {
                                                notifyUser("Menu bagikan perangkat dibuka. Pastikan pengiriman selesai di aplikasi tujuan.")
                                            }
                                        )
                                    }
                                },
                                onSelectTransaction = { detail ->
                                    txDetailError = null
                                    inspectingTransactionId = detail.transaction.id
                                }
                            )
                        }
                    }

                    MainNavTab.TRANSAKSI -> {
                        TransaksiScreen(
                            transactions = allTransactions,
                            templates = allTemplates,
                            onOpenNewTransactionForm = { openFreshTxForm(it) },
                            onApplyTemplateToForm = { tpl ->
                                // Template hanya mengisi form, bukan auto-posting! (Tahap 6 #7)
                                val prefilled = container.applyTemplate(tpl)
                                txFormType = prefilled.type
                                editingDraft = null
                                replacingVoided = null
                                prefillAmount = prefilled.amount
                                prefillAccId = prefilled.primaryAccountId
                                prefillSecAccId = prefilled.secondaryAccountId
                                prefillCatId = prefilled.categoryId
                                prefillDesc = prefilled.description
                                txFormError = null
                                showTxForm = true
                            },
                            onSelectTransaction = { detail ->
                                txDetailError = null
                                inspectingTransactionId = detail.transaction.id
                            }
                        )
                    }

                    MainNavTab.IURAN -> {
                        IuranScreen(
                            subTabIndex = navState.iuranSubTab,
                            onSelectSubTab = { idx -> navState = navState.selectIuranSubTab(idx) },
                            currentPeriodKey = duesPeriodKey,
                            onPeriodKeyChange = { duesPeriodKey = it },
                            duesTypes = duesTypes,
                            selectedDuesTypeId = selectedDuesTypeId,
                            onSelectDuesType = { selectedDuesTypeId = it },
                            activeAccounts = activeAccounts,
                            selectedReceivingAccountId = selectedReceivingAccountId,
                            onSelectReceivingAccount = { selectedReceivingAccountId = it },
                            defaultPaymentDate = today,
                            bills = bills,
                            members = members,
                            latestReceipt = latestReceipt,
                            onDismissReceipt = { latestReceipt = null },
                            onShareReceipt = { rec ->
                                fileActions.sharePlainText(
                                    chooserTitle = "Bagikan Kuitansi Iuran",
                                    text = ShareTextFormatter.formatDuesReceipt(rec),
                                    onOpened = {
                                        notifyUser("Menu bagikan kuitansi dibuka.")
                                    }
                                )
                            },
                            onGenerateBills = { dtId, period ->
                                when (val res = container.generateDuesBills(dtId, period)) {
                                    is DomainResult.Success -> {
                                        triggerRefresh()
                                        notifyUser("Tagihan dibuat: ${res.data.createdCount} baru (${res.data.skippedExistingCount} sudah ada).")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onCreateDuesType = { name, amount, dueDay ->
                                when (val res = container.saveDuesType(null, name, amount, DuesFrequency.MONTHLY, dueDay, true)) {
                                    is DomainResult.Success -> {
                                        selectedDuesTypeId = res.data.id
                                        triggerRefresh()
                                        notifyUser("Jenis iuran '${res.data.name}' ditambahkan.")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onQuickPayFull = { billId, accId, payDate ->
                                when (val res = container.recordDuesPayment(billId, null, accId, payDate)) {
                                    is DomainResult.Success -> {
                                        latestReceipt = res.data.second
                                        triggerRefresh()
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onPayPartial = { billId, amt, accId, payDate, notes ->
                                when (val res = container.recordDuesPayment(billId, amt, accId, payDate, notes)) {
                                    is DomainResult.Success -> {
                                        latestReceipt = res.data.second
                                        triggerRefresh()
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onWaiveBill = { billId, reason ->
                                when (val res = container.waiveDuesBill(billId, reason)) {
                                    is DomainResult.Success -> {
                                        triggerRefresh()
                                        notifyUser("Tagihan berhasil dibebaskan (WAIVED).")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onSaveMember = { existingId, num, fullName, phone, addr, st ->
                                when (val res = container.saveMember(existingId, num, fullName, phone, addr, null, st)) {
                                    is DomainResult.Success -> {
                                        triggerRefresh()
                                        notifyUser("Data anggota '${res.data.fullName}' tersimpan.")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onArchiveMember = { memberId ->
                                when (val res = container.masterDataRepository.archiveOrDeleteMember(memberId, container.timeAndIdProvider.nowUtcIso(), operator.id)) {
                                    is DomainResult.Success -> {
                                        triggerRefresh()
                                        notifyUser("Anggota diarsipkan.")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            }
                        )
                    }

                    MainNavTab.LAINNYA -> {
                        LainnyaScreen(
                            activeSection = navState.lainnyaSection,
                            onSelectSection = { section -> navigateToLainnyaSection(section) },
                            organization = organization,
                            operator = operator,
                            policy = policy,
                            accounts = accountBalances,
                            categories = allCategories,
                            templates = allTemplates,
                            activities = activities,
                            cashCounts = cashCounts,
                            bookPeriods = bookPeriods,
                            backupHistory = backupHistory,
                            auditLogs = auditLogs,
                            currentReport = currentReport,
                            reportStartDate = reportStart,
                            reportEndDate = reportEnd,
                            onUpdateReportRange = { s, e ->
                                reportStart = s
                                reportEnd = e
                                triggerRefresh()
                            },
                            onExportReport = { fmt ->
                                val rep = currentReport ?: return@LainnyaScreen
                                when (fmt) {
                                    "PDF" -> {
                                        val bytes = ReportExporters.exportPdf(rep)
                                        fileActions.saveFileToDevice("laporan-kas-${rep.startDate}-${rep.endDate}.pdf", "application/pdf", bytes) { saved ->
                                            if (saved != null) notifyUser("Laporan PDF disimpan: $saved")
                                        }
                                    }
                                    "XLSX" -> {
                                        val bytes = ReportExporters.exportXlsx(rep)
                                        fileActions.saveFileToDevice(
                                            "laporan-kas-${rep.startDate}-${rep.endDate}.xlsx",
                                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                            bytes
                                        ) { saved ->
                                            if (saved != null) notifyUser("Laporan Excel (.xlsx) disimpan: $saved")
                                        }
                                    }
                                    "CSV" -> {
                                        val bytes = ReportExporters.exportCsv(rep)
                                        fileActions.saveFileToDevice("laporan-kas-${rep.startDate}-${rep.endDate}.csv", "text/csv", bytes) { saved ->
                                            if (saved != null) notifyUser("Laporan CSV disimpan: $saved")
                                        }
                                    }
                                    "SHARE" -> {
                                        fileActions.sharePlainText(
                                            chooserTitle = "Bagikan Ringkasan Kas",
                                            text = ShareTextFormatter.formatCashSummary(rep),
                                            onOpened = { notifyUser("Menu bagikan perangkat dibuka.") }
                                        )
                                    }
                                }
                            },
                            onCreateAndSaveBackup = { pwd ->
                                when (val pkgRes = container.backupRepository.createPortableBackup(pwd, operator.id)) {
                                    is DomainResult.Failure -> notifyUser(pkgRes.error.message)
                                    is DomainResult.Success -> {
                                        val pkg = pkgRes.data
                                        triggerRefresh()
                                        // lastSuccessfulBackupAt HANYA dikonfirmasi setelah OS berhasil menyimpan file! (Tahap 5 #8)
                                        fileActions.saveFileToDevice(
                                            suggestedFileName = pkg.suggestedFileName,
                                            mimeType = "application/octet-stream",
                                            bytes = pkg.archiveBytes
                                        ) { savedName ->
                                            if (savedName != null) {
                                                container.backupRepository.confirmBackupSaved(pkg.historyId, savedName)
                                                triggerRefresh()
                                                notifyUser("Backup .kastar berhasil disimpan dan dikonfirmasi: $savedName")
                                            } else {
                                                notifyUser("Penyimpanan file dibatalkan; status backup belum ditandai selesai.")
                                            }
                                        }
                                    }
                                }
                            },
                            pendingRestorePreview = pendingRestorePreview,
                            onPickBackupForInspect = { pwd ->
                                fileActions.pickFileFromDevice(arrayOf("*/*")) { picked ->
                                    if (picked != null) {
                                        when (val insp = container.backupRepository.inspectBackupArchive(picked.bytes, pwd)) {
                                            is DomainResult.Success -> {
                                                pendingRestoreFile = picked
                                                pendingRestorePreview = insp.data
                                            }
                                            is DomainResult.Failure -> notifyUser(insp.error.message)
                                        }
                                    }
                                }
                            },
                            onConfirmRestoreBackup = { pwd ->
                                val picked = pendingRestoreFile ?: return@LainnyaScreen
                                when (val res = container.backupRepository.restoreFromBackupArchive(picked.bytes, picked.fileName, pwd, operator.id)) {
                                    is DomainResult.Success -> {
                                        pendingRestoreFile = null
                                        pendingRestorePreview = null
                                        unlockedOperatorId = null
                                        triggerRefresh()
                                        notifyUser("Restore berhasil dipulihkan untuk '${res.data.organizationName}'.")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onCancelRestorePreview = {
                                pendingRestoreFile = null
                                pendingRestorePreview = null
                            },
                            csvPreview = csvPreview,
                            onDownloadCsvTemplate = { type ->
                                val bytes = container.csvService.generateTemplateCsv(type)
                                fileActions.saveFileToDevice("template-${type.dbValue.lowercase()}.csv", "text/csv", bytes) { saved ->
                                    if (saved != null) notifyUser("Template CSV disimpan: $saved")
                                }
                            },
                            onExportTableCsv = { table ->
                                val (name, bytes) = if (table == "MEMBERS") {
                                    "ekspor-anggota-$today.csv" to container.csvService.exportMembersCsv()
                                } else {
                                    "ekspor-transaksi-$today.csv" to container.csvService.exportTransactionsCsv()
                                }
                                fileActions.saveFileToDevice(name, "text/csv", bytes) { saved ->
                                    if (saved != null) notifyUser("Berkas CSV disimpan: $saved")
                                }
                            },
                            onPickCsvForPreview = { type ->
                                fileActions.pickFileFromDevice(arrayOf("text/*", "application/csv", "*/*")) { picked ->
                                    if (picked != null) {
                                        when (val res = container.csvService.previewImport(type, picked.fileName, picked.bytes)) {
                                            is DomainResult.Success -> {
                                                pendingCsvType = type
                                                pendingCsvFile = picked
                                                csvPreview = res.data
                                            }
                                            is DomainResult.Failure -> notifyUser(res.error.message)
                                        }
                                    }
                                }
                            },
                            onConfirmCsvCommit = {
                                val picked = pendingCsvFile ?: return@LainnyaScreen
                                when (val res = container.csvService.commitImport(pendingCsvType, picked.fileName, picked.bytes)) {
                                    is DomainResult.Success -> {
                                        csvPreview = null
                                        pendingCsvFile = null
                                        triggerRefresh()
                                        notifyUser("Impor CSV berhasil: ${res.data.committedCount} baris dicatat.")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onClearCsvPreview = {
                                csvPreview = null
                                pendingCsvFile = null
                            },
                            defaultDate = today,
                            onSubmitCashOpname = { accId, date, phys, adj, reason ->
                                when (val res = container.recordCashOpname(accId, date, phys, adj, reason)) {
                                    is DomainResult.Success -> {
                                        triggerRefresh()
                                        notifyUser("Kas opname tercatat (Selisih: ${res.data.differenceAmount}).")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onClosePeriod = { key, lbl, s, e ->
                                when (val res = container.closeBookPeriod(key, lbl, s, e)) {
                                    is DomainResult.Success -> {
                                        triggerRefresh()
                                        notifyUser("Periode '${res.data.label}' berhasil ditutup (Revisi ${res.data.latestRevision}).")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onReopenPeriod = { pid, reason ->
                                when (val res = container.reopenBookPeriod(pid, reason)) {
                                    is DomainResult.Success -> {
                                        triggerRefresh()
                                        notifyUser("Periode '${res.data.label}' dibuka kembali.")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onSaveActivity = { name, loc, itemName, amt ->
                                when (val res = container.saveActivity(null, name, null, loc, today, null, ActivityStatus.PLANNED, null, listOf(Triple(itemName, amt, null)))) {
                                    is DomainResult.Success -> {
                                        triggerRefresh()
                                        notifyUser("Kegiatan '${res.data.activity.name}' tersimpan.")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onSaveAccount = { name, type ->
                                when (val res = container.saveCashAccount(null, name, type, true)) {
                                    is DomainResult.Success -> {
                                        triggerRefresh()
                                        notifyUser("Akun kas '${res.data.name}' ditambahkan.")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onArchiveAccount = { accId ->
                                when (val res = container.masterDataRepository.archiveCashAccount(accId, container.timeAndIdProvider.nowUtcIso(), operator.id)) {
                                    is DomainResult.Success -> {
                                        triggerRefresh()
                                        notifyUser("Akun kas '${res.data.name}' diarsipkan (saldo historis tetap dihitung).")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onSaveCategory = { name, dir ->
                                when (val res = container.saveCategory(null, name, dir)) {
                                    is DomainResult.Success -> {
                                        triggerRefresh()
                                        notifyUser("Kategori '${res.data.name}' tersimpan.")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            },
                            onSaveTemplate = { name, type, desc, amt ->
                                if (name.isBlank() || desc.isBlank()) {
                                    notifyUser("Nama template dan keterangan wajib diisi.")
                                } else {
                                    val nowUtc = container.timeAndIdProvider.nowUtcIso()
                                    val tpl = TransactionTemplate(
                                        id = container.timeAndIdProvider.newUuid(),
                                        name = name.trim(),
                                        type = type,
                                        categoryId = if (type == TransactionType.INCOME) incomeCategories.firstOrNull()?.id
                                        else if (type == TransactionType.EXPENSE) expenseCategories.firstOrNull()?.id else null,
                                        defaultAccountId = activeAccounts.firstOrNull()?.id,
                                        secondaryAccountId = if (type == TransactionType.TRANSFER) activeAccounts.drop(1).firstOrNull()?.id else null,
                                        defaultDescription = desc.trim(),
                                        defaultAmount = amt,
                                        createdAt = nowUtc,
                                        updatedAt = nowUtc
                                    )
                                    container.transactionRepository.saveTemplate(tpl, isNew = true, actorId = operator.id)
                                    triggerRefresh()
                                    notifyUser("Template '${tpl.name}' ditambahkan.")
                                }
                            },
                            onUpdatePolicy = { newPol ->
                                container.organizationRepository.updatePolicy(newPol, operator.id)
                                triggerRefresh()
                            },
                            onUpdateOrgProfile = { orgName, treasName ->
                                if (orgName.isNotBlank() && treasName.isNotBlank()) {
                                    container.organizationRepository.updateOrganizationProfile(
                                        organization.copy(name = orgName.trim()),
                                        treasName.trim(),
                                        operator.id
                                    )
                                    triggerRefresh()
                                    notifyUser("Profil organisasi diperbarui.")
                                }
                            },
                            onUpdatePin = { cur, next ->
                                when (val res = container.updatePin(cur, next)) {
                                    is DomainResult.Success -> {
                                        triggerRefresh()
                                        unlockedOperatorId = operator.id
                                        notifyUser(if (next.isNullOrBlank()) "PIN dinonaktifkan." else "PIN berhasil diperbarui.")
                                    }
                                    is DomainResult.Failure -> notifyUser(res.error.message)
                                }
                            }
                        )
                    }
                }
            }
        }

        if (showTxForm) {
            TransactionFormDialog(
                initialType = txFormType,
                existingDraft = editingDraft,
                replacesVoidedTx = replacingVoided,
                prefillAmount = prefillAmount,
                prefillAccountId = prefillAccId,
                prefillSecondaryAccountId = prefillSecAccId,
                prefillCategoryId = prefillCatId,
                prefillDescription = prefillDesc,
                defaultDate = today,
                activeAccounts = activeAccounts,
                incomeCategories = incomeCategories,
                expenseCategories = expenseCategories,
                activities = activities,
                errorMessage = txFormError,
                onPickAttachment = { cb ->
                    fileActions.pickFileFromDevice(arrayOf("image/*", "application/pdf")) { cb(it) }
                },
                onDismiss = {
                    showTxForm = false
                    val backToDetail = returnToDetailTxIdAfterForm
                    returnToDetailTxIdAfterForm = null
                    if (backToDetail != null) {
                        inspectingTransactionId = backToDetail
                    }
                },
                onSubmit = { cmd ->
                    when (val res = container.saveTransaction(cmd)) {
                        is DomainResult.Success -> {
                            showTxForm = false
                            returnToDetailTxIdAfterForm = null
                            txFormError = null
                            triggerRefresh()
                            notifyUser(
                                if (res.data.status == TransactionStatus.POSTED) {
                                    "Transaksi ${res.data.code} berhasil dicatat."
                                } else {
                                    "Draft ${res.data.code} disimpan."
                                }
                            )
                        }
                        is DomainResult.Failure -> {
                            txFormError = res.error.message
                        }
                    }
                }
            )
        }

        inspectingTransactionId?.let { txId ->
            val detail = remember(txId, refreshTick) { container.transactionRepository.getTransactionDetail(txId) }
            if (detail != null) {
                TransactionDetailDialog(
                    detail = detail,
                    errorMessage = txDetailError,
                    onDismiss = { inspectingTransactionId = null },
                    onEditDraft = {
                        returnToDetailTxIdAfterForm = detail.transaction.id
                        inspectingTransactionId = null
                        editingDraft = detail
                        replacingVoided = null
                        txFormType = detail.transaction.type
                        txFormError = null
                        showTxForm = true
                    },
                    onPostDraft = {
                        when (val res = container.postDraft(detail.transaction.id)) {
                            is DomainResult.Success -> {
                                inspectingTransactionId = null
                                triggerRefresh()
                                notifyUser("Draft ${res.data.code} berhasil diposting ke buku kas.")
                            }
                            is DomainResult.Failure -> txDetailError = res.error.message
                        }
                    },
                    onDeleteDraft = {
                        when (val res = container.deleteDraft(detail.transaction.id)) {
                            is DomainResult.Success -> {
                                inspectingTransactionId = null
                                triggerRefresh()
                                notifyUser("Draft dihapus.")
                            }
                            is DomainResult.Failure -> txDetailError = res.error.message
                        }
                    },
                    onVoidTransaction = { reason, openReplacement ->
                        when (val res = container.voidTransaction(detail.transaction.id, reason)) {
                            is DomainResult.Success -> {
                                triggerRefresh()
                                if (openReplacement) {
                                    val voidedDetail = container.transactionRepository.getTransactionDetail(res.data.id)
                                    inspectingTransactionId = null
                                    editingDraft = null
                                    replacingVoided = voidedDetail
                                    txFormType = res.data.type
                                    txFormError = null
                                    showTxForm = true
                                } else {
                                    inspectingTransactionId = null
                                    notifyUser("Transaksi ${res.data.code} telah di-void.")
                                }
                            }
                            is DomainResult.Failure -> txDetailError = res.error.message
                        }
                    },
                    onCreateReplacementForVoided = {
                        inspectingTransactionId = null
                        editingDraft = null
                        replacingVoided = detail
                        txFormType = detail.transaction.type
                        txFormError = null
                        showTxForm = true
                    }
                )
            }
        }
    }
}
