package id.karangtaruna.kastar.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.karangtaruna.kastar.domain.financial.MoneyFormatter
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.usecase.PendingAttachmentInput
import id.karangtaruna.kastar.domain.usecase.SaveFinancialTransactionCommand
import id.karangtaruna.kastar.ui.components.*
import id.karangtaruna.kastar.ui.platform.PickedDeviceFile
import id.karangtaruna.kastar.ui.theme.KasTarThemeTokens

@Composable
fun TransaksiScreen(
    transactions: List<TransactionDetail>,
    templates: List<TransactionTemplate>,
    onOpenNewTransactionForm: (TransactionType) -> Unit,
    onApplyTemplateToForm: (TransactionTemplate) -> Unit,
    onSelectTransaction: (TransactionDetail) -> Unit
) {
    val c = KasTarThemeTokens.colors
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf("ALL") }

    val filtered = remember(transactions, searchQuery, activeFilter) {
        transactions.filter { d ->
            val tx = d.transaction
            val matchesFilter = when (activeFilter) {
                "INCOME" -> tx.type == TransactionType.INCOME && tx.status == TransactionStatus.POSTED
                "EXPENSE" -> tx.type == TransactionType.EXPENSE && tx.status == TransactionStatus.POSTED
                "TRANSFER" -> tx.type == TransactionType.TRANSFER && tx.status == TransactionStatus.POSTED
                "DRAFT" -> tx.status == TransactionStatus.DRAFT
                "VOID" -> tx.status == TransactionStatus.VOIDED
                else -> true
            }
            val q = searchQuery.trim().lowercase()
            val matchesSearch = q.isEmpty() ||
                tx.description.lowercase().contains(q) ||
                tx.code.lowercase().contains(q) ||
                (tx.counterparty?.lowercase()?.contains(q) == true) ||
                (d.categoryName?.lowercase()?.contains(q) == true)
            matchesFilter && matchesSearch
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Tombol Tambah Transaksi 3 Jenis
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = { onOpenNewTransactionForm(TransactionType.INCOME) },
                colors = ButtonDefaults.buttonColors(containerColor = c.incomeGreen),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Text("+ Masuk", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { onOpenNewTransactionForm(TransactionType.EXPENSE) },
                colors = ButtonDefaults.buttonColors(containerColor = c.expenseRed),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Text("- Keluar", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { onOpenNewTransactionForm(TransactionType.TRANSFER) },
                colors = ButtonDefaults.buttonColors(containerColor = c.transferTeal),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Text("⇄ Pindah", fontWeight = FontWeight.Bold)
            }
        }

        // Template Transaksi Cepat (Hanya mengisi form, tidak auto-posting - Tahap 6 #7)
        if (templates.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("Isi Cepat dari Template:", style = MaterialTheme.typography.labelMedium)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                templates.forEach { tpl ->
                    AssistChip(
                        onClick = { onApplyTemplateToForm(tpl) },
                        leadingIcon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(tpl.name) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Cari keterangan, kode bukti, kategori...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Clear, contentDescription = "Bersihkan pencarian")
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            listOf(
                "ALL" to "Semua",
                "INCOME" to "Masuk",
                "EXPENSE" to "Keluar",
                "TRANSFER" to "Pindah",
                "DRAFT" to "Draft",
                "VOID" to "Void"
            ).forEach { (key, label) ->
                FilterChip(
                    selected = activeFilter == key,
                    onClick = { activeFilter = key },
                    label = { Text(label) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Default.SearchOff,
                title = "Tidak Ada Transaksi Cocok",
                subtitle = "Ubah filter pencarian atau catat transaksi baru.",
                actionLabel = "+ Catat Uang Masuk",
                onAction = { onOpenNewTransactionForm(TransactionType.INCOME) }
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(filtered, key = { it.transaction.id }) { detail ->
                    TransactionRowCard(detail = detail, onClick = { onSelectTransaction(detail) })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionFormDialog(
    initialType: TransactionType,
    existingDraft: TransactionDetail? = null,
    replacesVoidedTx: TransactionDetail? = null,
    prefillAmount: Long? = null,
    prefillAccountId: String? = null,
    prefillSecondaryAccountId: String? = null,
    prefillCategoryId: String? = null,
    prefillDescription: String = "",
    defaultDate: String,
    activeAccounts: List<CashAccount>,
    incomeCategories: List<Category>,
    expenseCategories: List<Category>,
    activities: List<ActivitySummary>,
    errorMessage: String?,
    onPickAttachment: ((PickedDeviceFile?) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (SaveFinancialTransactionCommand) -> Unit
) {
    val c = KasTarThemeTokens.colors
    val initialSelectedType = existingDraft?.transaction?.type ?: initialType
    val initialAmountRaw = existingDraft?.transaction?.amount?.toString()
        ?: replacesVoidedTx?.transaction?.amount?.toString()
        ?: prefillAmount?.toString()
        ?: ""
    val initialDateVal = existingDraft?.transaction?.transactionDate
        ?: replacesVoidedTx?.transaction?.transactionDate
        ?: defaultDate
    val initialPrimaryAcc = existingDraft?.entries?.firstOrNull {
        if (existingDraft.transaction.type == TransactionType.TRANSFER) it.direction == LedgerDirection.OUT else true
    }?.accountId ?: prefillAccountId ?: activeAccounts.firstOrNull()?.id.orEmpty()
    val initialSecondaryAcc = existingDraft?.entries?.firstOrNull { it.direction == LedgerDirection.IN }?.accountId
        ?: prefillSecondaryAccountId
        ?: activeAccounts.drop(1).firstOrNull()?.id
        ?: activeAccounts.firstOrNull()?.id.orEmpty()
    val initialDescVal = existingDraft?.transaction?.description
        ?: replacesVoidedTx?.transaction?.description
        ?: prefillDescription
    val initialCounterpartyVal = existingDraft?.transaction?.counterparty.orEmpty()
    val initialNotesVal = existingDraft?.transaction?.notes.orEmpty()
    val initialActivityId = existingDraft?.transaction?.activityId

    var selectedType by remember(initialType, existingDraft) { mutableStateOf(initialSelectedType) }
    var amountRaw by remember { mutableStateOf(initialAmountRaw) }
    var txDate by remember { mutableStateOf(initialDateVal) }
    var primaryAccountId by remember(activeAccounts) { mutableStateOf(initialPrimaryAcc) }
    var secondaryAccountId by remember(activeAccounts) { mutableStateOf(initialSecondaryAcc) }

    val currentCategoryOptions = if (selectedType == TransactionType.INCOME) incomeCategories else expenseCategories
    val initialCatId = currentCategoryOptions.firstOrNull {
        it.id == (existingDraft?.transaction?.categoryId ?: prefillCategoryId ?: replacesVoidedTx?.transaction?.categoryId)
    }?.id ?: currentCategoryOptions.firstOrNull()?.id.orEmpty()
    var categoryId by remember(selectedType, currentCategoryOptions) { mutableStateOf(initialCatId) }
    var activityId by remember { mutableStateOf(initialActivityId) }
    var description by remember { mutableStateOf(initialDescVal) }
    var counterparty by remember { mutableStateOf(initialCounterpartyVal) }
    var notes by remember { mutableStateOf(initialNotesVal) }
    val pendingAttachments = remember { mutableStateListOf<PendingAttachmentInput>() }
    var localError by remember { mutableStateOf<String?>(null) }
    var showDiscardConfirm by remember { mutableStateOf(false) }

    val hasUnsavedChanges = selectedType != initialSelectedType ||
        amountRaw != initialAmountRaw ||
        txDate != initialDateVal ||
        primaryAccountId != initialPrimaryAcc ||
        (selectedType == TransactionType.TRANSFER && secondaryAccountId != initialSecondaryAcc) ||
        activityId != initialActivityId ||
        description != initialDescVal ||
        counterparty != initialCounterpartyVal ||
        notes != initialNotesVal ||
        pendingAttachments.isNotEmpty()

    fun handleRequestClose() {
        if (hasUnsavedChanges) {
            showDiscardConfirm = true
        } else {
            onDismiss()
        }
    }

    fun submitAsDraft() {
        when (val parsed = MoneyFormatter.parseRupiah(amountRaw)) {
            is DomainResult.Failure -> {
                showDiscardConfirm = false
                localError = parsed.error.message
            }
            is DomainResult.Success -> {
                showDiscardConfirm = false
                onSubmit(
                    SaveFinancialTransactionCommand(
                        existingDraftId = existingDraft?.transaction?.id,
                        type = selectedType,
                        transactionDate = txDate,
                        amount = parsed.data,
                        primaryAccountId = primaryAccountId,
                        secondaryAccountId = if (selectedType == TransactionType.TRANSFER) secondaryAccountId else null,
                        categoryId = if (selectedType == TransactionType.TRANSFER) null else categoryId,
                        activityId = if (selectedType == TransactionType.EXPENSE) activityId else null,
                        counterparty = counterparty,
                        description = description,
                        notes = notes,
                        postImmediately = false,
                        replacesTransactionId = replacesVoidedTx?.transaction?.id,
                        pendingAttachments = pendingAttachments.toList()
                    )
                )
            }
        }
    }

    AlertDialog(
        onDismissRequest = { handleRequestClose() },
        title = {
            Text(
                when {
                    replacesVoidedTx != null -> "Transaksi Pengganti (${replacesVoidedTx.transaction.code})"
                    existingDraft != null -> "Edit Draft (${existingDraft.transaction.code})"
                    else -> "Catat ${selectedType.label}"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                if (existingDraft == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(TransactionType.INCOME, TransactionType.EXPENSE, TransactionType.TRANSFER).forEach { t ->
                            FilterChip(
                                selected = selectedType == t,
                                onClick = { selectedType = t },
                                label = { Text(t.label) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }

                val err = localError ?: errorMessage
                if (!err.isNullOrBlank()) {
                    Surface(
                        color = c.expenseContainer,
                        contentColor = c.onExpenseContainer,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(err, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }

                RupiahAmountField(
                    rawValue = amountRaw,
                    onValueChange = { amountRaw = it; localError = null },
                    label = "Nominal ${selectedType.label} *"
                )

                Text(
                    if (selectedType == TransactionType.TRANSFER) "Akun Kas Asal *" else "Akun Kas *",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    activeAccounts.forEach { acc ->
                        FilterChip(
                            selected = primaryAccountId == acc.id,
                            onClick = { primaryAccountId = acc.id },
                            label = { Text(acc.name) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }

                if (selectedType == TransactionType.TRANSFER) {
                    Text("Akun Kas Tujuan *", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        activeAccounts.forEach { acc ->
                            FilterChip(
                                selected = secondaryAccountId == acc.id,
                                onClick = { secondaryAccountId = acc.id },
                                label = { Text(acc.name) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                } else {
                    Text("Kategori *", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        currentCategoryOptions.forEach { cat ->
                            FilterChip(
                                selected = categoryId == cat.id,
                                onClick = { categoryId = cat.id },
                                label = { Text(cat.name) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }

                if (selectedType == TransactionType.EXPENSE && activities.isNotEmpty()) {
                    Text("Kaitkan ke Kegiatan / RAB (Opsional)", style = MaterialTheme.typography.labelMedium)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        FilterChip(
                            selected = activityId == null,
                            onClick = { activityId = null },
                            label = { Text("Umum (Non-RAB)") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        activities.forEach { act ->
                            FilterChip(
                                selected = activityId == act.activity.id,
                                onClick = { activityId = act.activity.id },
                                label = { Text(act.activity.name) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = txDate,
                    onValueChange = { txDate = it; localError = null },
                    label = { Text("Tanggal Transaksi (YYYY-MM-DD) *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it; localError = null },
                    label = { Text("Keterangan *") },
                    placeholder = { Text("Misal: Pembelian konsumsi kerja bakti") },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = counterparty,
                    onValueChange = { counterparty = it },
                    label = { Text("Pihak Terkait / Toko (Opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan Tambahan (Opsional)") },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = {
                        onPickAttachment { picked ->
                            if (picked != null) {
                                pendingAttachments.add(
                                    PendingAttachmentInput(picked.fileName, picked.mimeType, picked.bytes)
                                )
                            }
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.AttachFile, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Tambah Lampiran Bukti (${pendingAttachments.size})")
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        when (val parsed = MoneyFormatter.parseRupiah(amountRaw)) {
                            is DomainResult.Failure -> localError = parsed.error.message
                            is DomainResult.Success -> onSubmit(
                                SaveFinancialTransactionCommand(
                                    existingDraftId = existingDraft?.transaction?.id,
                                    type = selectedType,
                                    transactionDate = txDate,
                                    amount = parsed.data,
                                    primaryAccountId = primaryAccountId,
                                    secondaryAccountId = if (selectedType == TransactionType.TRANSFER) secondaryAccountId else null,
                                    categoryId = if (selectedType == TransactionType.TRANSFER) null else categoryId,
                                    activityId = if (selectedType == TransactionType.EXPENSE) activityId else null,
                                    counterparty = counterparty,
                                    description = description,
                                    notes = notes,
                                    postImmediately = false,
                                    replacesTransactionId = replacesVoidedTx?.transaction?.id,
                                    pendingAttachments = pendingAttachments.toList()
                                )
                            )
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Simpan Draft")
                }

                Button(
                    onClick = {
                        when (val parsed = MoneyFormatter.parseRupiah(amountRaw)) {
                            is DomainResult.Failure -> localError = parsed.error.message
                            is DomainResult.Success -> onSubmit(
                                SaveFinancialTransactionCommand(
                                    existingDraftId = existingDraft?.transaction?.id,
                                    type = selectedType,
                                    transactionDate = txDate,
                                    amount = parsed.data,
                                    primaryAccountId = primaryAccountId,
                                    secondaryAccountId = if (selectedType == TransactionType.TRANSFER) secondaryAccountId else null,
                                    categoryId = if (selectedType == TransactionType.TRANSFER) null else categoryId,
                                    activityId = if (selectedType == TransactionType.EXPENSE) activityId else null,
                                    counterparty = counterparty,
                                    description = description,
                                    notes = notes,
                                    postImmediately = true,
                                    replacesTransactionId = replacesVoidedTx?.transaction?.id,
                                    pendingAttachments = pendingAttachments.toList()
                                )
                            )
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Simpan & Posting", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { handleRequestClose() }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text("Batal")
            }
        }
    )

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("Batalkan perubahan?", fontWeight = FontWeight.Bold) },
            text = {
                Text("Form transaksi sudah diubah tetapi belum disimpan. Pilih tindakan yang diinginkan.")
            },
            confirmButton = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = { submitAsDraft() },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("SIMPAN DRAFT", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            showDiscardConfirm = false
                            onDismiss()
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = c.expenseRed),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("BUANG PERUBAHAN", fontWeight = FontWeight.Bold)
                    }
                    TextButton(
                        onClick = { showDiscardConfirm = false },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("LANJUTKAN EDIT", fontWeight = FontWeight.Bold)
                    }
                }
            }
        )
    }
}

@Composable
fun TransactionDetailDialog(
    detail: TransactionDetail,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onEditDraft: () -> Unit,
    onPostDraft: () -> Unit,
    onDeleteDraft: () -> Unit,
    onVoidTransaction: (reason: String, createReplacementAfter: Boolean) -> Unit,
    onCreateReplacementForVoided: () -> Unit
) {
    val c = KasTarThemeTokens.colors
    val tx = detail.transaction
    var showVoidInput by remember { mutableStateOf(false) }
    var voidReason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(tx.code, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${tx.type.label} • Status: ${tx.status.label}", style = MaterialTheme.typography.bodySmall)
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    Surface(color = c.expenseContainer, contentColor = c.onExpenseContainer, shape = RoundedCornerShape(10.dp)) {
                        Text(errorMessage, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }

                Text(
                    MoneyFormatter.formatRupiah(tx.amount),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = c.brandBlue
                )
                Text("Tanggal: ${tx.transactionDate}")
                Text("Akun: ${detail.primaryAccountName}" + (detail.secondaryAccountName?.let { " → $it" } ?: ""))
                if (detail.categoryName != null) Text("Kategori: ${detail.categoryName}")
                if (detail.activityName != null) Text("Kegiatan/RAB: ${detail.activityName}")
                Text("Keterangan: ${tx.description}", fontWeight = FontWeight.SemiBold)
                if (!tx.counterparty.isNullOrBlank()) Text("Pihak Terkait: ${tx.counterparty}")
                if (!tx.notes.isNullOrBlank()) Text("Catatan: ${tx.notes}")
                if (detail.attachments.isNotEmpty()) {
                    Text("Lampiran Bukti: ${detail.attachments.joinToString { it.fileName }}")
                }

                if (tx.status == TransactionStatus.VOIDED) {
                    Surface(color = c.warningContainer, contentColor = c.onWarningContainer, shape = RoundedCornerShape(10.dp)) {
                        Text(
                            "Alasan Void: ${tx.voidReason ?: "-"}\nWaktu Void: ${tx.voidedAt ?: "-"}",
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (showVoidInput && tx.status == TransactionStatus.POSTED) {
                    HorizontalDivider()
                    Text(
                        "Transaksi Tercatat tidak boleh diedit/dihapus langsung. Masukkan alasan pembatalan (Void):",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = voidReason,
                        onValueChange = { voidReason = it },
                        label = { Text("Alasan Void (min. 3 karakter) *") },
                        placeholder = { Text("Misal: Salah ketik nominal dari nota asli") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onVoidTransaction(voidReason, false) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = c.expenseRed),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Void Saja")
                        }
                        Button(
                            onClick = { onVoidTransaction(voidReason, true) },
                            colors = ButtonDefaults.buttonColors(containerColor = c.expenseRed),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Void & Buat Pengganti")
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (tx.status) {
                TransactionStatus.DRAFT -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = onDeleteDraft,
                            colors = ButtonDefaults.textButtonColors(contentColor = c.expenseRed),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Hapus")
                        }
                        OutlinedButton(onClick = onEditDraft, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                            Text("Edit")
                        }
                        Button(onClick = onPostDraft, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                            Text("Posting")
                        }
                    }
                }
                TransactionStatus.POSTED -> {
                    if (!showVoidInput && tx.type != TransactionType.OPENING_BALANCE) {
                        OutlinedButton(
                            onClick = { showVoidInput = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = c.expenseRed),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Batalkan (Void) / Koreksi")
                        }
                    }
                }
                TransactionStatus.VOIDED -> {
                    Button(onClick = onCreateReplacementForVoided, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Text("Buat Transaksi Pengganti")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text("Tutup")
            }
        }
    )
}
