# AUDIT-RESULT — Audit Baseline vs Spesifikasi KasTar v3

**Tanggal Audit:** 6 Desember 2026  
**Referensi Baseline:** Commit `f0cdb32ba8b58f8c90f8b8b02cff2ee62cf6badf` (`bedahara_karangtaruna`)  
**Mode Pengerjaan:** Pembangunan bersih terstruktur KasTar v3 di `e:/Project/Aplikasi/Bendahara GPT` dengan kompatibilitas penuh terhadap skema tabel historis dan pembacaan paket backup legacy (`KTENC01`).

---

## 1. Ringkasan Eksekutif Temuan Audit Baseline

Hasil pemeriksaan terhadap kode sumber baseline (`f0cdb32`) dibandingkan spesifikasi `Perancangan_Lengkap_Bendahara_Karang_Taruna.md` (v3.0.0) dan `KasTar_ANTIGRAVITY_PROMPT.md` mengidentifikasi **12 gap utama** yang wajib dituntaskan pada arsitektur v3:

| No | Area | Kondisi Baseline (`f0cdb32`) | Risiko / Gap terhadap Spesifikasi v3 | Solusi pada KasTar v3 |
|---|---|---|---|---|
| 1 | **Model Pengguna & Navigasi** | Multi-role UI (`ADMIN`, `TREASURER`, `CHAIR`, `SECRETARY`, `MEMBER_VIEWER`), pemilih profil, dan 5 tab (Anggota jadi tab utama). | Melanggar keputusan mutlak satu Bendahara & 4 tab (`Beranda`, `Transaksi`, `Iuran`, `Lainnya`). | UI khusus satu Bendahara dengan 4 tab utama; `Anggota` menjadi sub-tab di `Iuran`. Tabel `local_users` tetap dipertahankan untuk integritas FK audit & restore legacy, dengan migrasi operator tunggal otomatis. |
| 2 | **Setup Awal & Cut-off Akhir Hari** | Setup multi-langkah dengan pembuatan beberapa akun pengguna lokal; belum menerapkan aturan *cut-off end-of-day* `Asia/Jakarta`. | Saldo awal berisiko tumpang tindih dengan transaksi operasional pada tanggal cut-off (`TV-022`). | Satu layar Setup singkat: Nama Karang Taruna, Nama Bendahara, Akun Kas Utama, Saldo Awal, Tanggal Cut-off Akhir Hari (default kemarin `Asia/Jakarta`), dan PIN Opsional. Transaksi operasional normal wajib `transaction_date > cut_off_date`. |
| 3 | **Total Saldo Organisasi (`BalanceCalculator`)** | `BalanceCalculator.calculateTotalActiveBalance` hanya menjumlahkan akun dengan `isActive == true`. | Jika akun kas diarsipkan padahal masih memiliki saldo historis, total kas organisasi menjadi salah. | `calculateOrganizationTotalBalance` menjumlahkan seluruh akun yang memiliki saldo/histori ledger sah (termasuk akun diarsipkan), sedangkan akun nonaktif diblokir dari transaksi baru. |
| 4 | **Validasi Saldo Tanggal Mundur (*Backdated Chronological Balance*)** | `SaveFinancialTransactionUseCase` & `PostDraftTransactionUseCase` hanya memeriksa `currentBalance < amount`. | Pengeluaran bertanggal mundur atau void pemasukan lama dapat menyebabkan saldo negatif di tengah histori kronologis meski saldo hari ini tampak cukup (`TV-011`, `TV-015`). | Validator kronologis `ChronologicalBalanceValidator` mensimulasikan saldo berjalan harian per akun dari awal ledger untuk setiap posting backdate maupun void pemasukan. |
| 5 | **Purpose Transaksi & Kas Opname (`CASH_ADJUSTMENT`)** | Tabel `transactions` belum memiliki kolom `purpose`, `idempotency_key`, `replaces_transaction_id`, atau `cash_count_id`; tabel `cash_counts` belum ada. | Penyesuaian selisih kas opname tercampur dengan pemasukan/pengeluaran operasional pada laporan. | `TransactionType` tetap 4 nilai (`OPENING_BALANCE`, `INCOME`, `EXPENSE`, `TRANSFER`), ditambah kolom `purpose` (`OPERATIONAL`, `OPENING_BALANCE`, `CASH_ADJUSTMENT`, `DUES_PAYMENT`), `idempotency_key`, `replaces_transaction_id`, `cash_count_id`, dan tabel `cash_counts`. |
| 6 | **Pembebasan Tagihan (`WaiveDuesBillUseCase`)** | `WaiveDuesBillUseCase` hanya menolak status `PAID` dan `WAIVED`; status `PARTIAL` lolos di use case dan query `waiveDuesBill` tidak memvalidasi ulang histori payment di dalam transaksi DB. | Tagihan yang sudah dicicil sebagian (`PARTIAL`) bisa diubah menjadi `WAIVED`, merusak rekonsiliasi uang kas vs piutang iuran. | Use case dan transaksi DB (`waiveBillAtomically`) wajib memeriksa ulang bahwa tagihan belum pernah memiliki histori payment (`COUNT(dues_payments) == 0` dan `postedPaid == 0`). |
| 7 | **Konkurensi Pembayaran Cepat (`RecordDuesPaymentUseCase`)** | Sisa tagihan dihitung sebelum transaksi DB lalu langsung di-insert. | Ketukan ganda (*double tap*) pada tombol `Lunas` berisiko menggandakan pembayaran melebihi `amount_due`. | Repository menghitung ulang `postedPaid` dan `remainingAmount` **di dalam transaksi SQLite** serta mendukung mode `payFullRemaining` dan `idempotency_key`. |
| 8 | **Tutup Buku & Periode (`book_periods`, `period_events`)** | Belum ada tabel `book_periods` dan `period_events` dengan *snapshot revision*. | Periode yang sudah ditutup masih bisa disisipi transaksi bertanggal mundur; pembukaan kembali tidak memiliki jejak revisi snapshot. | Tabel `book_periods` & `period_events` mengunci rentang tanggal periode tertutup, menyimpan snapshot JSON ber-revisi tanpa menimpa snapshot lama saat `REOPEN` beralasan, dan tidak membuat `OPENING_BALANCE` baru. |
| 9 | **Impor & Ekspor CSV Terkontrol** | Belum ada mesin impor CSV dengan preview, deteksi duplikat, batas cut-off, tabel `import_batches`/`import_row_results`, dan proteksi *formula injection* menyeluruh. | Impor parsial dapat mengotori buku kas; sel CSV diawali `=,+,-,@` berbahaya saat dibuka di spreadsheet. | Parser CSV RFC-4180 (UTF-8/BOM, quote, newline), preview baris valid/invalid/duplikat/cut-off, *all-or-nothing* untuk transaksi & pembayaran keuangan, dan sanitasi formula pada ekspor CSV. |
| 10 | **Laporan Bersama (UI, PDF, CSV, XLSX)** | Ekspor XLSX asli belum disatukan di atas report model yang memisahkan Pemasukan Operasional, Pengeluaran Operasional, Penyesuaian Bersih, dan Transfer. | Rumus `Saldo Akhir = Saldo Awal + Pemasukan Operasional - Pengeluaran Operasional + Penyesuaian Bersih` berpotensi berbeda antar format. | Satu `FinancialReportCalculator` menghasilkan `CashFlowReport` yang dikonsumsi langsung oleh layar Laporan, Beranda, generator PDF, CSV, dan XLSX (OOXML `.xlsx` valid). |
| 11 | **Backup `.kastar` & Konfirmasi Simpan OS** | `PortableBackupRepository.createPortableBackup` langsung menulis `backup_history(status='SUCCESS')` sebelum pengguna benar-benar menyimpan file di OS; ekstensi masih `.zip`/`.ktbak`; iterasi PBKDF2 `KTENC01` 60.000. | Jika pengguna menutup dialog simpan/Share Sheet, aplikasi salah menganggap data sudah aman ter-backup. | Ekstensi resmi `.kastar`; `lastSuccessfulBackupAt` hanya dicatat setelah callback penyimpanan file OS berhasil (`confirmBackupSaved`). Pembacaan `KTENC01` (60.000 iterasi) dipertahankan untuk kompatibilitas, sedangkan enkripsi baru memakai `KTENC02` (ChaCha20 + HMAC-SHA256 EtM dengan PBKDF2-HMAC-SHA256 210.000 iterasi) serta batas ukuran & anti-*zip-bomb* ketat. |
| 12 | **UI/UX Penuh Warna & Aksesibilitas** | Tampilan baseline masih dominan monokrom/standar dan belum menyediakan alternatif tabel angka untuk grafik interaktif maupun reduced motion. | Kurang ramah bagi Bendahara non-akuntansi dan pengguna TalkBack / *font scaling* 200%. | Sistem warna semantik 6 kategori (Biru, Hijau, Merah/Coral, Ungu, Oranye/Amber, Cyan/Teal) selalu berpasangan dengan ikon + label + tanda `+/-`, grafik sentuh dengan toggle tabel ringkasan, target minimal 48dp, tema terang/gelap, dan dukungan *reduced motion*. |

---

## 2. Pemetaan Kompatibilitas Skema Database

Seluruh nama tabel baseline dipertahankan agar backup versi 1/2 dapat dipulihkan langsung ke KasTar v3 (Schema Version 3):
- Tabel dipertahankan & diperkaya non-destruktif: `organization`, `local_users`, `app_settings`, `backup_history`, `members`, `cash_accounts`, `categories`, `activities`, `activity_budget_items`, `transactions`, `ledger_entries`, `transaction_templates`, `dues_types`, `dues_bills`, `dues_payments`, `attachments`, `audit_logs`.
- Tabel operasional v3 yang ditambahkan: `cash_counts`, `book_periods`, `period_events`, `import_batches`, `import_row_results`.
- File migrasi SQLDelight (`1.sqm`, `2.sqm`) disertakan untuk menjamin jalur upgrade skema v1 -> v2 -> v3 tetap tervalidasi.

---

## 3. Verifikasi Android System Back Button & Navigasi Bertingkat (6 Desember 2026)

### Implementasi
- **KMP Bridge (`commonMain`)**: `composeApp/src/commonMain/kotlin/id/karangtaruna/kastar/ui/platform/BackNavigationBridge.kt` (`BackNavigationController`) dan state back stack terpusat `composeApp/src/commonMain/kotlin/id/karangtaruna/kastar/ui/navigation/KasTarNavigator.kt` (`KasTarNavigationState`).
- **Android Integration (`androidMain`)**: `composeApp/src/androidMain/kotlin/id/karangtaruna/kastar/MainActivity.kt` mendaftarkan `OnBackPressedCallback(true)` pada `onBackPressedDispatcher` tanpa memanggil `finish()`, `finishAffinity()`, `System.exit()`, atau `exitProcess()`.
- **State Terbaru & Konfirmasi Form**: `KasTarApp.kt` menggunakan `rememberUpdatedState` + `DisposableEffect(backNavigationController)` untuk mencegah stale closure; `TransactionFormDialog` melacak perubahan belum disimpan dan menampilkan dialog `"Batalkan perubahan?"` dengan tombol `SIMPAN DRAFT`, `BUANG PERUBAHAN`, dan `LANJUTKAN EDIT`.

### Hasil Pengujian Unit (`:composeApp:testDebugUnitTest`)
- `KasTarNavigatorTest.fullTabAndSubmenuBackStackMatchesSpecification` — **PASS**
- `KasTarNavigatorTest.iuranSubTabAnggotaReturnsToTagihanWhenCameFromTagihan` — **PASS**
- `KasTarNavigatorTest.emptyHistoryOutsideBerandaFallsBackToBeranda` — **PASS**

### Hasil Pengujian Perangkat Android Nyata (`ZP2222694G` via USB / ADB `KEYCODE_BACK` + `uiautomator`)
- **Rantai Tab + Submenu + Sub-tab**: `Beranda → Transaksi → Iuran → Anggota → Lainnya → Backup & Restore`, kemudian tekan Back berulang:
  - Back #1: `Backup & Restore → Hub Lainnya` — **PASS** (`HUB=True`)
  - Back #2: `Hub Lainnya → Iuran (Anggota)` — **PASS** (`IURAN_ANGGOTA=True`)
  - Back #3: `Iuran (Anggota) → Iuran (Tagihan)` — **PASS** (`TAGIHAN=True`)
  - Back #4: `Iuran → Transaksi` — **PASS** (`TRANSAKSI=True`)
  - Back #5: `Transaksi → Beranda` — **PASS** (`BERANDA=True`)
  - Back #6 (pada Beranda): aplikasi **tidak tertutup**, tetap di `id.karangtaruna.kastar/.MainActivity` dengan Snackbar `"Anda berada di Beranda. Gunakan tombol Home untuk berpindah aplikasi."` — **PASS** (`STAY_BERANDA=True`)
- **Submenu Laporan**: `Beranda → Lainnya → Laporan & Ekspor → Back (Hub Lainnya) → Back (Beranda)` — **PASS** (`AT_REPORT=True`, `TO_HUB=True`, `TO_BERANDA=True`)
- **Form Transaksi (Bersih & Berubah)**:
  - Back pada form kosong menutup form kembali ke Beranda — **PASS** (`CLEAN_BACK=True`)
  - Back setelah mengubah nominal (`+10rb`) memunculkan dialog `"Batalkan perubahan?"` dengan tombol `SIMPAN DRAFT`, `BUANG PERUBAHAN`, `LANJUTKAN EDIT`, lalu `BUANG PERUBAHAN` kembali ke Beranda — **PASS** (`CONFIRM=True`, `DISCARD=True`, `BACK_BERANDA=True`)
- **Catatan Skenario Eksternal & Kunci**: Perilaku Back pada File Picker / Share Sheet / WhatsApp diserahkan ke OS Android karena `OnBackPressedCallback` hanya aktif saat `MainActivity` berada di foreground; proteksi Back pada layar Setup Awal, Migrasi Operator, dan Layar Kunci PIN telah diimplementasikan pada handler `KasTarApp.kt` (tidak keluar aplikasi dan tidak melewati gerbang keamanan) dan siap diuji langsung saat PIN diaktifkan atau pada instalasi baru.
