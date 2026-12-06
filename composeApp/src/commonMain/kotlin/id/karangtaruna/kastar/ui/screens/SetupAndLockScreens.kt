package id.karangtaruna.kastar.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import id.karangtaruna.kastar.domain.financial.MoneyFormatter
import id.karangtaruna.kastar.domain.model.AccountType
import id.karangtaruna.kastar.domain.model.DomainResult
import id.karangtaruna.kastar.domain.model.LocalUser
import id.karangtaruna.kastar.domain.usecase.InitialSetupCommand
import id.karangtaruna.kastar.ui.components.RupiahAmountField
import id.karangtaruna.kastar.ui.theme.KasTarThemeTokens

/**
 * Setup Pertama Satu Layar (Spesifikasi §4 & Tahap 1 #3):
 * Nama Karang Taruna, Nama Bendahara, Akun Kas Utama, Saldo Awal,
 * Tanggal Cut-off Akhir Hari (default kemarin Asia/Jakarta), dan PIN Opsional.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InitialSetupScreen(
    defaultCutOffDate: String,
    nextOperationalDate: String,
    errorMessage: String?,
    onSubmit: (InitialSetupCommand) -> Unit
) {
    val c = KasTarThemeTokens.colors
    var orgName by remember { mutableStateOf("") }
    var treasurerName by remember { mutableStateOf("") }
    var primaryAccountName by remember { mutableStateOf("Kas Tunai Bendahara") }
    var primaryAccountType by remember { mutableStateOf(AccountType.CASH) }
    var openingBalanceRaw by remember { mutableStateOf("0") }
    var cutOffDate by remember(defaultCutOffDate) { mutableStateOf(defaultCutOffDate) }
    var optionalPin by remember { mutableStateOf("") }
    var localValidationError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            color = c.brandBlueContainer,
            contentColor = c.onBrandBlueContainer,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(36.dp))
                Column {
                    Text(
                        "Selamat Datang di KasTar v3",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        "Buku kas offline khusus satu Bendahara Karang Taruna. Aman, rapi, tanpa internet.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        val shownError = localValidationError ?: errorMessage
        if (!shownError.isNullOrBlank()) {
            Surface(
                color = c.expenseContainer,
                contentColor = c.onExpenseContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(Icons.Default.ErrorOutline, contentDescription = null)
                    Text(shownError, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
            }
        }

        OutlinedTextField(
            value = orgName,
            onValueChange = { orgName = it; localValidationError = null },
            label = { Text("Nama Karang Taruna *") },
            placeholder = { Text("Misal: Karang Taruna Tunas Muda RW 05") },
            leadingIcon = { Icon(Icons.Default.Groups, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = treasurerName,
            onValueChange = { treasurerName = it; localValidationError = null },
            label = { Text("Nama Bendahara *") },
            placeholder = { Text("Nama lengkap operator Bendahara") },
            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = primaryAccountName,
            onValueChange = { primaryAccountName = it; localValidationError = null },
            label = { Text("Nama Akun Kas Utama *") },
            leadingIcon = { Icon(Icons.Default.Savings, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Text("Jenis Akun Kas Utama", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            AccountType.entries.forEach { t ->
                FilterChip(
                    selected = primaryAccountType == t,
                    onClick = { primaryAccountType = t },
                    label = { Text(t.label) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }
        }

        RupiahAmountField(
            rawValue = openingBalanceRaw,
            onValueChange = { openingBalanceRaw = it; localValidationError = null },
            label = "Saldo Riil Saat Cut-off Akhir Hari",
            allowZero = true
        )

        OutlinedTextField(
            value = cutOffDate,
            onValueChange = { cutOffDate = it; localValidationError = null },
            label = { Text("Tanggal Cut-off Akhir Hari (YYYY-MM-DD) *") },
            leadingIcon = { Icon(Icons.Default.Event, contentDescription = null) },
            supportingText = {
                Text(
                    "Default kemarin (Asia/Jakarta). Saldo awal mewakili posisi akhir hari cut-off; transaksi operasional normal dimulai sesudahnya (mis. $nextOperationalDate)."
                )
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = optionalPin,
            onValueChange = { next ->
                optionalPin = next.filter { it.isDigit() }.take(6)
                localValidationError = null
            },
            label = { Text("PIN Kunci Aplikasi (Opsional, 4–6 angka)") },
            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
            visualTransformation = PasswordVisualTransformation(),
            supportingText = { Text("Kosongkan bila tidak ingin memakai kunci PIN.") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(6.dp))

        Button(
            onClick = {
                val parsedBalance = MoneyFormatter.parseRupiah(openingBalanceRaw.ifBlank { "0" }, allowZero = true)
                when (parsedBalance) {
                    is DomainResult.Failure -> localValidationError = parsedBalance.error.message
                    is DomainResult.Success -> {
                        onSubmit(
                            InitialSetupCommand(
                                organizationName = orgName,
                                treasurerName = treasurerName,
                                primaryAccountName = primaryAccountName,
                                primaryAccountType = primaryAccountType,
                                openingBalance = parsedBalance.data,
                                cutOffDate = cutOffDate,
                                optionalPin = optionalPin.ifBlank { null }
                            )
                        )
                    }
                }
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 54.dp)
        ) {
            Icon(Icons.Default.CheckCircle, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Mulai Gunakan KasTar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun PinUnlockScreen(
    organizationName: String,
    treasurerName: String,
    errorMessage: String?,
    onUnlock: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    val c = KasTarThemeTokens.colors

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp)
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = null,
                    tint = c.brandBlue,
                    modifier = Modifier.size(44.dp)
                )
                Text(organizationName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Operator Bendahara: $treasurerName", style = MaterialTheme.typography.bodyMedium)

                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        color = c.expenseContainer,
                        contentColor = c.onExpenseContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(errorMessage, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }

                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter { ch -> ch.isDigit() }.take(6) },
                    label = { Text("Masukkan PIN Bendahara") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = { onUnlock(pin) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                ) {
                    Text("Buka Buku Kas", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun LegacyOperatorConsolidationScreen(
    candidates: List<LocalUser>,
    onSelectOperator: (String) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Text(
            "Konsolidasi Operator Satu Bendahara",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            "Data lama memuat beberapa profil. Pilih satu profil Bendahara aktif. Profil lainnya akan dinonaktifkan secara aman tanpa menghapus jejak histori/audit.",
            style = MaterialTheme.typography.bodyMedium
        )
        candidates.forEach { user ->
            Card(
                onClick = { onSelectOperator(user.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 60.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Column {
                        Text(user.displayName, fontWeight = FontWeight.Bold)
                        Text("Peran lama: ${user.role.label}", style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = "Pilih ${user.displayName}")
                }
            }
        }
    }
}
