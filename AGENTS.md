# AGENTS.md — Aturan Kerja Coding Agent KasTar v3

1. **Satu Bendahara & Offline-Only**: Jangan menambahkan pemilihan role multi-user di UI, login online, cloud sync, analytics, ads, atau izin `INTERNET`.
2. **Kebenaran Uang**: Semua nominal Rupiah wajib `Long` 64-bit bulat positif. Jangan gunakan `Float` atau `Double` untuk uang.
3. **Imutabilitas Transaksi Tercatat**: Transaksi `POSTED` tidak pernah diedit atau dihapus langsung; gunakan `VOID` wajib alasan minimal 3 karakter dan buat transaksi pengganti bila diperlukan.
4. **Atomisitas Database**: Operasi lintas tabel (transfer 2 ledger, pembayaran iuran + transaksi pemasukan + ledger + audit, kas opname + penyesuaian, tutup buku + event snapshot, impor CSV keuangan, dan restore backup) wajib berjalan dalam satu transaksi SQLite atomik.
5. **Keamanan Backup & Impor**: Anggap semua file `.kastar` dan `.csv` sebagai input tidak tepercaya. Validasi ukuran, path traversal, checksum SHA-256, dan integritas staging DB sebelum menyentuh database aktif.
6. **Verifikasi Aktual**: Jangan mengklaim fitur atau build selesai sebelum menjalankan `:shared:testDebugUnitTest` dan `:composeApp:assembleDebug`. Jangan melakukan `git commit` atau `git push` tanpa instruksi eksplisit pemilik.
