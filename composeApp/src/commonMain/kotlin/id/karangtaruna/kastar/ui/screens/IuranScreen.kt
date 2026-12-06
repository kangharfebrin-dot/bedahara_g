package id.karangtaruna.kastar.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.karangtaruna.kastar.domain.financial.MoneyFormatter
import id.karangtaruna.kastar.domain.financial.ShareTextFormatter
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.ui.components.*
import id.karangtaruna.kastar.ui.theme.KasTarThemeTokens

/**
 * Tab 3: Iuran dengan 2 sub-tab wajib:
 * 1. Tagihan (Generate, Mode Rapat Bayar Cepat Lunas, Cicilan Parsial, Waive, Kuitansi)
 * 2. Anggota (Pengelolaan data anggota Karang Taruna)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IuranScreen(
    currentPeriodKey: String,
    onPeriodKeyChange: (String) -> Unit,
    duesTypes: List<DuesType>,
    selectedDuesTypeId: String?,
    onSelectDuesType: (String?) -> Unit,
    activeAccounts: List<CashAccount>,
    selectedReceivingAccountId: String,
    onSelectReceivingAccount: (String) -> Unit,
    defaultPaymentDate: String,
    bills: List<DuesBillDetail>,
    members: List<Member>,
    latestReceipt: DuesReceipt?,
    onDismissReceipt: () -> Unit,
    onShareReceipt: (DuesReceipt) -> Unit,
    onGenerateBills: (duesTypeId: String, periodKey: String) -> Unit,
    onCreateDuesType: (name: String, amount: Long, dueDay: Int?) -> Unit,
    onQuickPayFull: (billId: String, accountId: String, paymentDate: String) -> Unit,
    onPayPartial: (billId: String, amount: Long, accountId: String, paymentDate: String, notes: String?) -> Unit,
    onWaiveBill: (billId: String, reason: String) -> Unit,
    onSaveMember: (existingId: String?, number: String?, fullName: String, phone: String?, address: String?, status: MemberStatus) -> Unit,
    onArchiveMember: (memberId: String) -> Unit
) {
    val c = KasTarThemeTokens.colors
    var subTabIndex by remember { mutableStateOf(0) } // 0 = Tagihan, 1 = Anggota
    var showAddDuesTypeDialog by remember { mutableStateOf(false) }
    var partialTargetBill by remember { mutableStateOf<DuesBillDetail?>(null) }
    var waiveTargetBill by remember { mutableStateOf<DuesBillDetail?>(null) }
    var editingMember by remember { mutableStateOf<Member?>(null) }
    var showMemberDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = subTabIndex) {
            Tab(
                selected = subTabIndex == 0,
                onClick = { subTabIndex = 0 },
                text = { Text("Tagihan (${bills.size})", fontWeight = FontWeight.Bold) },
                icon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            )
            Tab(
                selected = subTabIndex == 1,
                onClick = { subTabIndex = 1 },
                text = { Text("Anggota (${members.size})", fontWeight = FontWeight.Bold) },
                icon = { Icon(Icons.Default.People, contentDescription = null) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            )
        }

        if (subTabIndex == 0) {
            TagihanSubTab(
                currentPeriodKey = currentPeriodKey,
                onPeriodKeyChange = onPeriodKeyChange,
                duesTypes = duesTypes,
                selectedDuesTypeId = selectedDuesTypeId,
                onSelectDuesType = onSelectDuesType,
                activeAccounts = activeAccounts,
                selectedReceivingAccountId = selectedReceivingAccountId,
                onSelectReceivingAccount = onSelectReceivingAccount,
                defaultPaymentDate = defaultPaymentDate,
                bills = bills,
                onOpenAddDuesType = { showAddDuesTypeDialog = true },
                onGenerateBills = onGenerateBills,
                onQuickPayFull = onQuickPayFull,
                onOpenPartialDialog = { partialTargetBill = it },
                onOpenWaiveDialog = { waiveTargetBill = it }
            )
        } else {
            AnggotaSubTab(
                members = members,
                onAddMember = { editingMember = null; showMemberDialog = true },
                onEditMember = { editingMember = it; showMemberDialog = true },
                onArchiveMember = onArchiveMember
            )
        }
    }

    if (showAddDuesTypeDialog) {
        var name by remember { mutableStateOf("") }
        var amountRaw by remember { mutableStateOf("10000") }
        var dueDayRaw by remember { mutableStateOf("10") }
        var err by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showAddDuesTypeDialog = false },
            title = { Text("Tambah Jenis Iuran", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error)
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nama Jenis Iuran *") },
                        placeholder = { Text("Misal: Iuran Kas Agustusan") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    RupiahAmountField(rawValue = amountRaw, onValueChange = { amountRaw = it }, label = "Nominal Default *")
                    OutlinedTextField(
                        value = dueDayRaw,
                        onValueChange = { dueDayRaw = it.filter { ch -> ch.isDigit() }.take(2) },
                        label = { Text("Tanggal Jatuh Tempo Bulanan (1–31)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (val parsed = MoneyFormatter.parseRupiah(amountRaw)) {
                            is DomainResult.Failure -> err = parsed.error.message
                            is DomainResult.Success -> {
                                onCreateDuesType(name, parsed.data, dueDayRaw.toIntOrNull())
                                showAddDuesTypeDialog = false
                            }
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDuesTypeDialog = false }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Text("Batal")
                }
            }
        )
    }

    partialTargetBill?.let { billDetail ->
        var amountRaw by remember(billDetail) { mutableStateOf("") }
        var payDate by remember { mutableStateOf(defaultPaymentDate) }
        var notes by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { partialTargetBill = null },
            title = { Text("Bayar Sebagian — ${billDetail.memberName}", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Tagihan: ${MoneyFormatter.formatRupiah(billDetail.bill.amountDue)} | Sudah masuk: ${MoneyFormatter.formatRupiah(billDetail.totalPaid)} | Sisa: ${MoneyFormatter.formatRupiah(billDetail.remainingAmount)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.duesPurple,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error)
                    RupiahAmountField(
                        rawValue = amountRaw,
                        onValueChange = { amountRaw = it; err = null },
                        label = "Nominal Cicilan (maks. ${MoneyFormatter.formatRupiah(billDetail.remainingAmount)})"
                    )
                    OutlinedTextField(
                        value = payDate,
                        onValueChange = { payDate = it },
                        label = { Text("Tanggal Pembayaran (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Catatan (Opsional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (val parsed = MoneyFormatter.parseRupiah(amountRaw)) {
                            is DomainResult.Failure -> err = parsed.error.message
                            is DomainResult.Success -> {
                                if (parsed.data > billDetail.remainingAmount) {
                                    err = "Nominal melebihi sisa tagihan (${MoneyFormatter.formatRupiah(billDetail.remainingAmount)})."
                                } else {
                                    onPayPartial(billDetail.bill.id, parsed.data, selectedReceivingAccountId, payDate, notes)
                                    partialTargetBill = null
                                }
                            }
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Catat Pembayaran")
                }
            },
            dismissButton = {
                TextButton(onClick = { partialTargetBill = null }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Text("Batal")
                }
            }
        )
    }

    waiveTargetBill?.let { billDetail ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { waiveTargetBill = null },
            title = { Text("Bebaskan Tagihan (Waive)", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Bebaskan penuh tagihan ${billDetail.memberName} sebesar ${MoneyFormatter.formatRupiah(billDetail.bill.amountDue)} untuk periode ${billDetail.bill.periodKey}?",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Alasan Pembebasan (min. 3 karakter) *") },
                        placeholder = { Text("Misal: Anggota sedang merantau / dispensasi pengurus") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onWaiveBill(billDetail.bill.id, reason)
                        waiveTargetBill = null
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Konfirmasi Bebaskan")
                }
            },
            dismissButton = {
                TextButton(onClick = { waiveTargetBill = null }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Text("Batal")
                }
            }
        )
    }

    if (showMemberDialog) {
        val m = editingMember
        var number by remember(m) { mutableStateOf(m?.memberNumber.orEmpty()) }
        var fullName by remember(m) { mutableStateOf(m?.fullName.orEmpty()) }
        var phone by remember(m) { mutableStateOf(m?.phone.orEmpty()) }
        var address by remember(m) { mutableStateOf(m?.address.orEmpty()) }
        var status by remember(m) { mutableStateOf(m?.status ?: MemberStatus.ACTIVE) }

        AlertDialog(
            onDismissRequest = { showMemberDialog = false },
            title = { Text(if (m == null) "Tambah Anggota" else "Edit Anggota", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(
                        value = number,
                        onValueChange = { number = it },
                        label = { Text("Nomor Anggota (Opsional, mis. KT-001)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text("Nama Lengkap *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("No. HP / WhatsApp (Opsional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("RT/RW atau Alamat (Opsional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MemberStatus.entries.forEach { st ->
                            FilterChip(
                                selected = status == st,
                                onClick = { status = st },
                                label = { Text(st.label) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveMember(m?.id, number, fullName, phone, address, status)
                        showMemberDialog = false
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMemberDialog = false }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Text("Batal")
                }
            }
        )
    }

    // Dialog Kuitansi Pembayaran Iuran setelah commit (Tahap 3 #9)
    latestReceipt?.let { receipt ->
        AlertDialog(
            onDismissRequest = onDismissReceipt,
            icon = { Icon(Icons.Default.Verified, contentDescription = null, tint = c.incomeGreen, modifier = Modifier.size(36.dp)) },
            title = { Text("Kuitansi Pembayaran Tercatat", fontWeight = FontWeight.Bold) },
            text = {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = ShareTextFormatter.formatDuesReceipt(receipt),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onShareReceipt(receipt) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Bagikan Kuitansi")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissReceipt, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Text("Selesai")
                }
            }
        )
    }
}

@Composable
private fun TagihanSubTab(
    currentPeriodKey: String,
    onPeriodKeyChange: (String) -> Unit,
    duesTypes: List<DuesType>,
    selectedDuesTypeId: String?,
    onSelectDuesType: (String?) -> Unit,
    activeAccounts: List<CashAccount>,
    selectedReceivingAccountId: String,
    onSelectReceivingAccount: (String) -> Unit,
    defaultPaymentDate: String,
    bills: List<DuesBillDetail>,
    onOpenAddDuesType: () -> Unit,
    onGenerateBills: (String, String) -> Unit,
    onQuickPayFull: (String, String, String) -> Unit,
    onOpenPartialDialog: (DuesBillDetail) -> Unit,
    onOpenWaiveDialog: (DuesBillDetail) -> Unit
) {
    val c = KasTarThemeTokens.colors
    val activeDuesType = duesTypes.firstOrNull { it.id == selectedDuesTypeId } ?: duesTypes.firstOrNull()

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Panel Kontrol Periode & Akun Kas Penerima (Mode Rapat / Bayar Cepat)
        Surface(
            color = c.duesContainer.copy(alpha = 0.55f),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = currentPeriodKey,
                        onValueChange = onPeriodKeyChange,
                        label = { Text("Periode (YYYY-MM)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (activeDuesType != null) {
                                onGenerateBills(activeDuesType.id, currentPeriodKey)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = c.duesPurple),
                        modifier = Modifier.defaultMinSize(minHeight = 52.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Buat Tagihan")
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    FilterChip(
                        selected = selectedDuesTypeId == null,
                        onClick = { onSelectDuesType(null) },
                        label = { Text("Semua Jenis") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    duesTypes.forEach { dt ->
                        FilterChip(
                            selected = selectedDuesTypeId == dt.id,
                            onClick = { onSelectDuesType(dt.id) },
                            label = { Text("${dt.name} (${MoneyFormatter.formatRupiah(dt.defaultAmount)})") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                    AssistChip(
                        onClick = onOpenAddDuesType,
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Jenis Baru") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }

                Text("Akun Kas Penerima Bayar Cepat:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    activeAccounts.forEach { acc ->
                        FilterChip(
                            selected = selectedReceivingAccountId == acc.id,
                            onClick = { onSelectReceivingAccount(acc.id) },
                            label = { Text(acc.name) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
            }
        }

        if (bills.isEmpty()) {
            EmptyStateCard(
                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                title = "Belum Ada Tagihan Periode $currentPeriodKey",
                subtitle = "Pastikan data anggota aktif sudah terisi di sub-tab Anggota, lalu tekan tombol Buat Tagihan."
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(bills, key = { it.bill.id }) { detail ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, c.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = detail.memberName + (detail.memberNumber?.let { " ($it)" } ?: ""),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${detail.duesTypeName} • Periode ${detail.bill.periodKey}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                BillStatusBadge(detail.status, detail.isOverdue)
                            }

                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Tagihan: ${MoneyFormatter.formatRupiah(detail.bill.amountDue)}", style = MaterialTheme.typography.bodySmall)
                                Text("Dibayar: ${MoneyFormatter.formatRupiah(detail.totalPaid)}", style = MaterialTheme.typography.bodySmall, color = c.incomeGreen)
                                Text(
                                    "Sisa: ${MoneyFormatter.formatRupiah(detail.remainingAmount)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (detail.remainingAmount > 0L) c.expenseRed else c.incomeGreen
                                )
                            }

                            if (detail.payments.isNotEmpty()) {
                                Text(
                                    text = "Riwayat bayar: " + detail.payments.joinToString(" | ") { p ->
                                        val st = if (p.transactionStatus == TransactionStatus.VOIDED) " [VOID]" else ""
                                        "${p.paidAt} ${MoneyFormatter.formatRupiah(p.amountPaid)}$st"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (detail.status == BillStatus.UNPAID || detail.status == BillStatus.PARTIAL) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Button(
                                        onClick = {
                                            onQuickPayFull(detail.bill.id, selectedReceivingAccountId, defaultPaymentDate)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = c.incomeGreen),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Lunas (${MoneyFormatter.formatPlainGrouped(detail.remainingAmount)})", fontWeight = FontWeight.Bold)
                                    }

                                    OutlinedButton(
                                        onClick = { onOpenPartialDialog(detail) },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Text("Sebagian")
                                    }

                                    // Tombol Waive HANYA tampil bila UNPAID dan belum pernah ada histori payment sama sekali (Tahap 3 #8)
                                    if (detail.status == BillStatus.UNPAID && detail.payments.isEmpty()) {
                                        TextButton(
                                            onClick = { onOpenWaiveDialog(detail) },
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                        ) {
                                            Text("Waive")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnggotaSubTab(
    members: List<Member>,
    onAddMember: () -> Unit,
    onEditMember: (Member) -> Unit,
    onArchiveMember: (String) -> Unit
) {
    val c = KasTarThemeTokens.colors
    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf<MemberStatus?>(null) }

    val filtered = remember(members, search, statusFilter) {
        val q = search.trim().lowercase()
        members.filter { m ->
            (statusFilter == null || m.status == statusFilter) &&
                (q.isEmpty() || m.fullName.lowercase().contains(q) || (m.memberNumber?.lowercase()?.contains(q) == true))
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Cari nama / nomor anggota...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = onAddMember,
                modifier = Modifier.defaultMinSize(minHeight = 52.dp)
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Tambah")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = statusFilter == null,
                onClick = { statusFilter = null },
                label = { Text("Semua (${members.size})") },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            )
            FilterChip(
                selected = statusFilter == MemberStatus.ACTIVE,
                onClick = { statusFilter = MemberStatus.ACTIVE },
                label = { Text("Aktif") },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            )
            FilterChip(
                selected = statusFilter == MemberStatus.INACTIVE,
                onClick = { statusFilter = MemberStatus.INACTIVE },
                label = { Text("Nonaktif") },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            )
        }

        if (filtered.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Default.PeopleOutline,
                title = "Belum Ada Anggota",
                subtitle = "Tambahkan anggota Karang Taruna untuk mulai men-generate tagihan iuran.",
                actionLabel = "+ Tambah Anggota Pertama",
                onAction = onAddMember
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(filtered, key = { it.id }) { m ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, c.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = m.fullName + (m.memberNumber?.let { " • $it" } ?: ""),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = listOfNotNull(m.status.label, m.phone, m.address).joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row {
                                IconButton(onClick = { onEditMember(m) }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit ${m.fullName}")
                                }
                                if (m.status == MemberStatus.ACTIVE) {
                                    IconButton(onClick = { onArchiveMember(m.id) }) {
                                        Icon(Icons.Default.Archive, contentDescription = "Arsipkan ${m.fullName}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
