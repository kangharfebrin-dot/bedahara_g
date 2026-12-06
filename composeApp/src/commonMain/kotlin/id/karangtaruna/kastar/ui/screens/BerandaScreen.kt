package id.karangtaruna.kastar.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.karangtaruna.kastar.domain.financial.MoneyFormatter
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.ui.components.*
import id.karangtaruna.kastar.ui.theme.KasTarThemeTokens

@Composable
fun BerandaScreen(
    summary: DashboardSummary,
    onQuickAddTransaction: (TransactionType) -> Unit,
    onOpenDuesTab: () -> Unit,
    onOpenBackupScreen: () -> Unit,
    onShareCashSummary: () -> Unit,
    onSelectTransaction: (TransactionDetail) -> Unit
) {
    val c = KasTarThemeTokens.colors

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        // Pengingat Backup 30 Hari (Tahap 6 #8)
        if (summary.isBackupOverdue) {
            Surface(
                color = c.warningContainer,
                contentColor = c.onWarningContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(28.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (summary.lastSuccessfulBackup == null) {
                                "Belum Ada Backup Tersimpan"
                            } else {
                                "Backup Terakhir ${summary.daysSinceLastBackup} Hari Lalu"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Simpan paket .kastar ke perangkat agar buku kas aman saat ganti HP.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Button(
                        onClick = onOpenBackupScreen,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = c.warningAmber,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Text("Backup")
                    }
                }
            }
        }

        // Kartu Saldo Total Organisasi (Hero Card Biru-Teal)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF1D4ED8), Color(0xFF0E7490))
                    )
                )
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = summary.organization.name,
                            color = Color.White.copy(alpha = 0.9f),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Bendahara: ${summary.operator.displayName}",
                            color = Color.White.copy(alpha = 0.78f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    OutlinedButton(
                        onClick = onShareCashSummary,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Bagikan")
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = "TOTAL SALDO KAS ORGANISASI",
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.labelSmall
                )
                Text(
                    text = MoneyFormatter.formatRupiah(summary.totalOrganizationBalance),
                    color = Color.White,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold
                )
                if (summary.draftCount > 0) {
                    Text(
                        text = "ℹ️ ${summary.draftCount} transaksi masih berstatus Draft (belum dihitung ke saldo)",
                        color = Color(0xFFFEF3C7),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // Saldo per Akun Kas (Horizontal Scroll)
        Text("Saldo per Akun Kas", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            summary.accountBalances
                .filter { it.account.isActive || it.hasLedgerHistory || it.balance != 0L }
                .forEach { accBal ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, c.cardBorder),
                        modifier = Modifier.widthIn(min = 175.dp)
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = when (accBal.account.type) {
                                        AccountType.CASH -> Icons.Default.Payments
                                        AccountType.BANK -> Icons.Default.AccountBalance
                                        AccountType.EWALLET -> Icons.Default.Smartphone
                                        AccountType.OTHER -> Icons.Default.Wallet
                                    },
                                    contentDescription = null,
                                    tint = c.transferTeal,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = accBal.account.type.label + if (!accBal.account.isActive) " (Arsip)" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(accBal.account.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = MoneyFormatter.formatRupiah(accBal.balance),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = c.brandBlue
                            )
                        }
                    }
                }
        }

        // Aksi Cepat (Semua >= 48dp, Penuh Warna)
        Text("Catat Cepat", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            QuickActionTile(
                label = "+ Masuk",
                icon = Icons.Default.ArrowDownward,
                containerColor = c.incomeContainer,
                contentColor = c.onIncomeContainer,
                onClick = { onQuickAddTransaction(TransactionType.INCOME) },
                modifier = Modifier.weight(1f)
            )
            QuickActionTile(
                label = "- Keluar",
                icon = Icons.Default.ArrowUpward,
                containerColor = c.expenseContainer,
                contentColor = c.onExpenseContainer,
                onClick = { onQuickAddTransaction(TransactionType.EXPENSE) },
                modifier = Modifier.weight(1f)
            )
            QuickActionTile(
                label = "⇄ Pindah",
                icon = Icons.Default.SwapHoriz,
                containerColor = c.transferContainer,
                contentColor = c.onTransferContainer,
                onClick = { onQuickAddTransaction(TransactionType.TRANSFER) },
                modifier = Modifier.weight(1f)
            )
            QuickActionTile(
                label = "Iuran",
                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                containerColor = c.duesContainer,
                contentColor = c.onDuesContainer,
                onClick = onOpenDuesTab,
                modifier = Modifier.weight(1f)
            )
        }

        // Ringkasan Arus Kas Bulan Ini & Status Iuran
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                color = c.incomeContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = null, tint = c.incomeGreen, modifier = Modifier.size(16.dp))
                        Text("Masuk Bulan Ini", style = MaterialTheme.typography.labelMedium, color = c.onIncomeContainer)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "+${MoneyFormatter.formatRupiah(summary.currentMonthIncome)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = c.incomeGreen
                    )
                }
            }

            Surface(
                color = c.expenseContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = null, tint = c.expenseRed, modifier = Modifier.size(16.dp))
                        Text("Keluar Bulan Ini", style = MaterialTheme.typography.labelMedium, color = c.onExpenseContainer)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "-${MoneyFormatter.formatRupiah(summary.currentMonthExpense)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = c.expenseRed
                    )
                }
            }
        }

        // Kartu Ringkasan Tunggakan Iuran (Ungu + Amber Jatuh Tempo)
        Surface(
            color = c.duesContainer,
            contentColor = c.onDuesContainer,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .clickable(role = Role.Button, onClick = onOpenDuesTab)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.padding(16.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Piutang Iuran Anggota (${summary.unpaidMemberCount} anggota)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Sisa Tagihan: ${MoneyFormatter.formatRupiah(summary.totalRemainingDues)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (summary.overdueDues > 0L) {
                        Text(
                            "⚠️ Jatuh Tempo: ${MoneyFormatter.formatRupiah(summary.overdueDues)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Icon(Icons.Default.ChevronRight, contentDescription = "Buka Iuran")
            }
        }

        // Grafik Interaktif + Alternatif Tabel
        InteractiveCashFlowCard(
            title = "Grafik Arus Kas Bulan Berjalan",
            dailySeries = summary.dailySeries
        )

        // Transaksi Terakhir
        Text("Aktivitas Kas Terakhir", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (summary.recentTransactions.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Default.Receipt,
                title = "Belum Ada Transaksi",
                subtitle = "Tekan + Masuk atau - Keluar di atas untuk mencatat transaksi pertama.",
                actionLabel = "Catat Uang Masuk",
                onAction = { onQuickAddTransaction(TransactionType.INCOME) }
            )
        } else {
            summary.recentTransactions.forEach { detail ->
                TransactionRowCard(detail = detail, onClick = { onSelectTransaction(detail) })
            }
        }
    }
}

@Composable
fun TransactionRowCard(
    detail: TransactionDetail,
    onClick: () -> Unit
) {
    val c = KasTarThemeTokens.colors
    val tx = detail.transaction
    val isVoid = tx.status == TransactionStatus.VOIDED
    val isDraft = tx.status == TransactionStatus.DRAFT

    val amountPrefix = when (tx.type) {
        TransactionType.INCOME, TransactionType.OPENING_BALANCE -> "+"
        TransactionType.EXPENSE -> "-"
        TransactionType.TRANSFER -> "⇄ "
    }
    val amountColor = when {
        isVoid -> MaterialTheme.colorScheme.onSurfaceVariant
        tx.type == TransactionType.INCOME || tx.type == TransactionType.OPENING_BALANCE -> c.incomeGreen
        tx.type == TransactionType.EXPENSE -> c.expenseRed
        else -> c.transferTeal
    }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, c.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TransactionTypeBadge(tx.type, tx.purpose)
                    if (isDraft) {
                        SemanticBadge(
                            label = "Draft",
                            icon = Icons.Default.EditNote,
                            containerColor = c.warningContainer,
                            contentColor = c.onWarningContainer
                        )
                    } else if (isVoid) {
                        SemanticBadge(
                            label = "Void",
                            icon = Icons.Default.Cancel,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = tx.description,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                val subInfo = buildString {
                    append(tx.transactionDate)
                    append(" • ")
                    append(detail.primaryAccountName)
                    if (detail.secondaryAccountName != null) {
                        append(" → ${detail.secondaryAccountName}")
                    } else if (detail.categoryName != null) {
                        append(" • ${detail.categoryName}")
                    }
                }
                Text(
                    text = subInfo,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.width(8.dp))
            Text(
                text = "$amountPrefix${MoneyFormatter.formatRupiah(tx.amount)}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = amountColor
            )
        }
    }
}
