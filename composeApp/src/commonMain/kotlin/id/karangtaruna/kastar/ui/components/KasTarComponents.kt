package id.karangtaruna.kastar.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.karangtaruna.kastar.domain.financial.MoneyFormatter
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.ui.theme.KasTarThemeTokens

/**
 * Badge Semantik Aksesibel: selalu memasangkan Warna + Ikon + Teks (tidak pernah warna saja).
 */
@Composable
fun SemanticBadge(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(50),
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = label
        }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun TransactionTypeBadge(type: TransactionType, purpose: TransactionPurpose) {
    val c = KasTarThemeTokens.colors
    when {
        purpose == TransactionPurpose.CASH_ADJUSTMENT -> SemanticBadge(
            label = "Penyesuaian Opname",
            icon = Icons.Default.Tune,
            containerColor = c.warningContainer,
            contentColor = c.onWarningContainer
        )
        type == TransactionType.INCOME -> SemanticBadge(
            label = "Uang Masuk (+)",
            icon = Icons.Default.ArrowDownward,
            containerColor = c.incomeContainer,
            contentColor = c.onIncomeContainer
        )
        type == TransactionType.EXPENSE -> SemanticBadge(
            label = "Uang Keluar (-)",
            icon = Icons.Default.ArrowUpward,
            containerColor = c.expenseContainer,
            contentColor = c.onExpenseContainer
        )
        type == TransactionType.TRANSFER -> SemanticBadge(
            label = "Pindah Akun (⇄)",
            icon = Icons.Default.SwapHoriz,
            containerColor = c.transferContainer,
            contentColor = c.onTransferContainer
        )
        else -> SemanticBadge(
            label = "Saldo Awal",
            icon = Icons.Default.Flag,
            containerColor = c.brandBlueContainer,
            contentColor = c.onBrandBlueContainer
        )
    }
}

@Composable
fun BillStatusBadge(status: BillStatus, isOverdue: Boolean) {
    val c = KasTarThemeTokens.colors
    when {
        status == BillStatus.PAID -> SemanticBadge(
            label = "Lunas",
            icon = Icons.Default.CheckCircle,
            containerColor = c.incomeContainer,
            contentColor = c.onIncomeContainer
        )
        status == BillStatus.WAIVED -> SemanticBadge(
            label = "Dibebaskan",
            icon = Icons.Default.RemoveCircleOutline,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
        isOverdue -> SemanticBadge(
            label = "${status.label} • Jatuh Tempo",
            icon = Icons.Default.Warning,
            containerColor = c.warningContainer,
            contentColor = c.onWarningContainer
        )
        status == BillStatus.PARTIAL -> SemanticBadge(
            label = "Cicilan Sebagian",
            icon = Icons.Default.PieChart,
            containerColor = c.duesContainer,
            contentColor = c.onDuesContainer
        )
        else -> SemanticBadge(
            label = status.label,
            icon = Icons.Default.Schedule,
            containerColor = c.expenseContainer,
            contentColor = c.onExpenseContainer
        )
    }
}

/**
 * Tombol aksi cepat minimal 48dp penuh warna & ramah layar kecil/font besar.
 */
@Composable
fun QuickActionTile(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .defaultMinSize(minWidth = 76.dp, minHeight = 64.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Grafik Arus Kas Interaktif yang dapat disentuh + Alternatif Tabel Ringkasan Angka (Tahap 7 #4).
 */
@Composable
fun InteractiveCashFlowCard(
    title: String,
    dailySeries: List<DailyCashPoint>,
    modifier: Modifier = Modifier
) {
    val c = KasTarThemeTokens.colors
    var showTableMode by remember { mutableStateOf(false) }
    var selectedIndex by remember(dailySeries) {
        mutableStateOf(if (dailySeries.isNotEmpty()) dailySeries.lastIndex else -1)
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, c.cardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (showTableMode) "Mode tabel angka aksesibel" else "Sentuh batang tanggal untuk rincian nominal",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = { showTableMode = !showTableMode },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = if (showTableMode) Icons.Default.BarChart else Icons.Default.TableChart,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (showTableMode) "Grafik" else "Tabel")
                }
            }

            Spacer(Modifier.height(12.dp))

            if (dailySeries.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp)
                ) {
                    Text(
                        text = "Belum ada pergerakan arus kas pada periode ini.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (showTableMode) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    dailySeries.takeLast(10).forEach { pt ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(pt.date, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Masuk: +${MoneyFormatter.formatRupiah(pt.income)}", color = c.incomeGreen, style = MaterialTheme.typography.bodySmall)
                                    Text("Keluar: -${MoneyFormatter.formatRupiah(pt.expense)}", color = c.expenseRed, style = MaterialTheme.typography.bodySmall)
                                }
                                Text(
                                    "Saldo Akhir Hari: ${MoneyFormatter.formatRupiah(pt.runningTotalBalance)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            } else {
                val visiblePoints = dailySeries.takeLast(7)
                val maxVal = visiblePoints.maxOf { maxOf(it.income, it.expense, 1L) }

                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .padding(top = 8.dp)
                ) {
                    visiblePoints.forEachIndexed { idx, pt ->
                        val globalIdx = dailySeries.size - visiblePoints.size + idx
                        val isSelected = globalIdx == selectedIndex
                        val inFraction = (pt.income.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f)
                        val outFraction = (pt.expense.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f)

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isSelected) c.brandBlueContainer.copy(alpha = 0.55f)
                                    else Color.Transparent
                                )
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "Lihat rincian tanggal ${pt.date}"
                                ) { selectedIndex = globalIdx }
                                .semantics {
                                    contentDescription = "Tanggal ${pt.date}, masuk ${MoneyFormatter.formatRupiah(pt.income)}, keluar ${MoneyFormatter.formatRupiah(pt.expense)}"
                                }
                                .padding(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(10.dp)
                                        .fillMaxHeight(if (pt.income > 0L) inFraction else 0.04f)
                                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                        .background(c.incomeGreen)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(10.dp)
                                        .fillMaxHeight(if (pt.expense > 0L) outFraction else 0.04f)
                                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                        .background(c.expenseRed)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = pt.date.takeLast(5),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                val activePoint = dailySeries.getOrNull(selectedIndex) ?: dailySeries.last()
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Column {
                            Text(
                                text = "Tanggal ${activePoint.date}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Saldo: ${MoneyFormatter.formatRupiah(activePoint.runningTotalBalance)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "+${MoneyFormatter.formatRupiah(activePoint.income)}",
                                color = c.incomeGreen,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "-${MoneyFormatter.formatRupiah(activePoint.expense)}",
                                color = c.expenseRed,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Input Nominal Rupiah dengan pratinjau terformat langsung & chip nominal cepat.
 */
@Composable
fun RupiahAmountField(
    rawValue: String,
    onValueChange: (String) -> Unit,
    label: String = "Nominal Rupiah",
    allowZero: Boolean = false,
    showQuickChips: Boolean = true
) {
    val parsed = MoneyFormatter.parseRupiah(rawValue, allowZero = allowZero)
    Column(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = rawValue,
            onValueChange = { next ->
                val filtered = next.filter { it.isDigit() || it == '.' }
                onValueChange(filtered)
            },
            label = { Text(label) },
            prefix = { Text("Rp ", fontWeight = FontWeight.Bold) },
            singleLine = true,
            supportingText = {
                when (parsed) {
                    is DomainResult.Success -> Text(
                        "Terbaca: ${MoneyFormatter.formatRupiah(parsed.data)}",
                        color = KasTarThemeTokens.colors.brandBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                    is DomainResult.Failure -> if (rawValue.isNotBlank()) {
                        Text(parsed.error.message, color = MaterialTheme.colorScheme.error)
                    } else {
                        Text("Ketik angka bulat tanpa titik/koma, mis. 150000")
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        if (showQuickChips) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(10_000L to "+10rb", 25_000L to "+25rb", 50_000L to "+50rb", 100_000L to "+100rb").forEach { (inc, text) ->
                    AssistChip(
                        onClick = {
                            val base = (parsed as? DomainResult.Success)?.data ?: 0L
                            val nextVal = (base + inc).coerceAtMost(9_000_000_000_000_000L)
                            onValueChange(nextVal.toString())
                        },
                        label = { Text(text) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(KasTarThemeTokens.colors.brandBlueContainer)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = KasTarThemeTokens.colors.brandBlue,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onAction,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}
