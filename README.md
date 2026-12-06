# KasTar v3 — Aplikasi Buku Kas Khusus Bendahara Karang Taruna

**Versi:** 3.0.0  
**Platform Utama:** Android (Kotlin Multiplatform + Compose Multiplatform + SQLDelight SQLite)  
**Model Operasi:** Satu Bendahara, satu perangkat pencatatan resmi, **100% offline-only** tanpa server/sinkronisasi otomatis.

---

## Fitur Utama

1. **Pengalaman Satu Bendahara (4 Tab Utama)**
   - **Beranda**: Saldo kas organisasi (termasuk saldo akun arsip), saldo per akun, pengingat backup 30 hari, grafik arus kas interaktif + alternatif tabel angka, aksi cepat, dan aktivitas terakhir.
   - **Transaksi**: Uang Masuk (`+`), Uang Keluar (`-`), Pindah Uang (`⇄`), Draft, Void beralasan + Transaksi Pengganti (`replaces_transaction_id`), pencarian/filter, dan template pengisi form cepat.
   - **Iuran**: Sub-tab **Tagihan** (generate unik per anggota/jenis/periode dengan snapshot nominal, mode bayar cepat `Lunas` atomik, cicilan parsial berkali-kali, pembebasan `Waive` khusus tagihan tanpa histori bayar, dan kuitansi siap bagikan) serta sub-tab **Anggota**.
   - **Lainnya**: Laporan & Ekspor (`PDF`, `CSV`, `XLSX`), Backup & Restore paket `.kastar` (`KTENC02` + kompatibilitas pembaca `KTENC01`), Impor/Ekspor CSV terkontrol (*all-or-nothing* untuk keuangan), Kas Opname (`purpose = CASH_ADJUSTMENT`), Tutup Buku ber-revisi (`book_periods` & `period_events`), Kegiatan/RAB, Akun/Kategori/Template, serta Audit & Pengaturan.

2. **Integritas Finansial Mutlak**
   - Seluruh nominal disimpan sebagai integer 64-bit (`Long`) Rupiah bulat tanpa floating-point.
   - Saldo akun dihitung murni dari ledger transaksi `POSTED` non-void (`IN - OUT`).
   - Validasi saldo berjalan kronologis (*chronological running balance*) untuk transaksi bertanggal mundur maupun pembatalan pemasukan lama.
   - Batas cut-off akhir hari (`Asia/Jakarta`) mencegah tumpang tindih antara `OPENING_BALANCE` dan transaksi operasional.

3. **Keamanan & Portabilitas Offline**
   - Tidak meminta izin `android.permission.INTERNET`.
   - Paket `.kastar` divalidasi penuh pada database SQLite *staging* (`PRAGMA foreign_key_check`, `PRAGMA integrity_check`, SHA-256 checksum, anti-path-traversal, anti-zip-bomb) sebelum mengganti database aktif secara atomik.
   - Status `lastSuccessfulBackupAt` hanya diperbarui setelah OS mengonfirmasi penyimpanan berkas.

---

## Perintah Pengujian & Build (Windows PowerShell)

```powershell
.\gradlew.bat :shared:testDebugUnitTest
.\gradlew.bat :composeApp:assembleDebug
```

Lokasi APK Debug hasil build:
`composeApp/build/outputs/apk/debug/composeApp-debug.apk`

---

## Dokumen Referensi

- [Perancangan Lengkap KasTar v3](Perancangan_Lengkap_Bendahara_Karang_Taruna.md)
- [Indeks Spesifikasi KasTar v3](KasTar_INDEX.md)
- [Master Prompt Antigravity](KasTar_ANTIGRAVITY_PROMPT.md)
- [Hasil Audit Baseline vs Implementasi v3](AUDIT-RESULT.md)
