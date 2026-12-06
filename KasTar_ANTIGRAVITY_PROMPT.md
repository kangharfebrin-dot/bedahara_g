# Master Prompt Antigravity — Penyempurnaan KasTar v3

> Prompt ini adalah instruksi kerja untuk repository yang sudah ada. Jalankan bertahap, audit kode sebelum mengubahnya, dan jangan mengklaim fitur selesai tanpa test/build aktual.

## Identitas proyek

- Nama: KasTar — Bendahara Karang Taruna.
- Repository: `https://github.com/kangharfebrin-dot/bedahara_karangtaruna`.
- Platform utama: Android.
- Bahasa: Kotlin + Compose Multiplatform.
- Database: SQLite lokal melalui SQLDelight.
- Model operasi: satu Bendahara, offline-only, satu perangkat aktif.

## Mandat

Audit dan selaraskan implementasi yang sudah ada agar menjadi aplikasi keuangan khusus satu Bendahara dengan algoritma kas yang akurat, flowchart lengkap, UI/UX penuh warna dan mudah dipahami, serta kemampuan ekspor/impor dan backup/restore yang aman.

**Jangan membangun ulang proyek dari nol apabila arsitektur saat ini dapat disempurnakan. Jangan menghapus data atau histori untuk menyederhanakan UI.**

## Dokumen wajib

Baca:
- `AGENTS.md`
- `README.md`
- `docs/INDEX.md`
- `docs/PRD.md`
- `docs/REQUIREMENTS.md`
- `docs/WORKFLOW-BENDAHARA.md`
- `docs/FINANCIAL-ALGORITHM.md`
- `docs/FINANCIAL-TEST-VECTORS.md`
- `docs/DATABASE.md`
- `docs/DATA-DICTIONARY.md`
- `docs/DIAGRAMS.md`
- `docs/STATE-MACHINES.md`
- `docs/ARCHITECTURE.md`
- `docs/UI-UX.md`
- `docs/ACCESSIBILITY.md`
- `docs/IMPORT-EXPORT.md`
- `docs/CSV-TEMPLATES.md`
- `docs/BACKUP-RESTORE.md`
- `docs/SECURITY.md`
- `docs/TESTING.md`
- `docs/ERROR-CATALOG.md`
- `docs/TRACEABILITY-MATRIX.md`
- `docs/IMPLEMENTATION-PLAN.md`
- `docs/REPOSITORY-AUDIT.md`

## Keputusan mutlak produk

1. UI hanya untuk satu Bendahara. Tidak ada pemilihan role, pergantian profil, multi-user, akun Ketua/Sekretaris/anggota, atau login online.
2. Offline-only: tidak ada backend/server/cloud database/API/sync/analytics/ads/telemetry. Fungsi inti harus berjalan dengan airplane mode.
3. SQLite + SQLDelight tetap dipakai. Jangan ganti database tanpa ADR dan persetujuan.
4. Nominal rupiah integer 64-bit; tidak ada floating point.
5. Saldo dihitung dari ledger posted non-void; tidak ada edit saldo manual.
6. Transaksi posted tidak bisa diedit/hapus; koreksi melalui void beralasan + pengganti.
7. Transfer dua ledger entry berpasangan dan atomik.
8. Pembayaran iuran boleh parsial berkali-kali; total status dihitung dari payment sah.
9. CSV bukan backup. Backup `.kastar` bukan sync dan restore bukan merge.
10. Tutup periode tidak menciptakan opening balance baru.
11. Tidak commit/push, membuat release, atau menghapus data tanpa instruksi.

## Tahap 0 — Audit tanpa perubahan

1. Periksa branch, commit, status working tree dan file lokal yang berubah.
2. Cocokkan path source aktual dengan `REPOSITORY-AUDIT.md`.
3. Audit navigasi, setup, session/profile, `PermissionPolicy`, domain use cases, schema SQLDelight, migrations, report/exporter, backup codec, attachment storage, dan tests.
4. Catat fitur yang sudah ada, tidak ada, sebagian, atau berbeda dari dokumen.
5. Jangan mulai refactor sebelum memberikan ringkasan gap dan risiko data.

Output: `AUDIT-RESULT.md` dengan path file konkret dan temuan yang dapat diverifikasi.

## Tahap 1 — Pengalaman satu Bendahara

1. Sederhanakan UI menjadi empat tab: Beranda, Transaksi, Iuran, Lainnya.
2. Pindahkan Anggota menjadi sub-tab Tagihan/Anggota di menu Iuran.
3. Ubah setup menjadi satu layar singkat dengan nama Karang Taruna, nama Bendahara, akun kas utama, saldo awal, tanggal cut-off akhir hari, dan PIN opsional. Default tanggal cut-off adalah kemarin menurut `Asia/Jakarta`; transaksi operasional normal dimulai pada tanggal berikutnya (`transaction_date > cut_off_date`). Jangan membuat saldo awal seolah-olah berlaku pada awal tanggal cut-off. Impor histori sebelum/sampai cut-off harus melalui wizard khusus dan mode impor yang tidak tumpang tindih.
4. Hilangkan UI multi-role, tetapi jangan drop `local_users` atau menghapus record yang dirujuk histori.
5. Buat migrasi session/profile aman: pilih satu operator, pertahankan ID/hash/audit links, nonaktifkan profil lain, dan minta konfirmasi jika pilihan ambigu.
6. Jangan bypass domain PermissionPolicy hanya dengan menyembunyikan tombol.

Test: setup baru, setup lama, upgrade DB lama, restore backup lama, operator tunggal dan audit references.

## Tahap 2 — Fondasi hitung uang

1. Jadikan `FINANCIAL-ALGORITHM.md` sebagai satu-satunya sumber rumus.
2. Audit parser rupiah, `BalanceCalculator`, report model, transaction repository, DuesUseCases dan SQL constraints.
3. Pastikan nilai Long, positive amount, overflow guard, dan date-only.
4. Implementasikan/validasi income, expense, transfer, opening balance, adjustment, draft, posting, void, correction, idempotency, dan chronological balance.
5. Validasi tanggal mundur terhadap saldo berjalan kronologis, bukan hanya current balance.
6. Transfer harus membuat satu header + tepat dua ledger; rollback bila salah satu gagal.
7. Semua transaksi lintas tabel harus atomik.
8. Dashboard, detail akun, laporan, PDF, CSV, XLSX memakai calculator/query yang sama.

Test: `TV-001..TV-005`, `TV-011`, `TV-015`, `TV-022` (batas tanggal cut-off dan transaksi hari pertama setelah cut-off).

## Tahap 3 — Iuran dan anggota

1. Anggota menjadi sub-tab dalam Iuran.
2. Pastikan invoice unique per member/type/period dan nominal invoice adalah snapshot.
3. Mendukung banyak payment records untuk satu invoice.
4. Tombol Lunas membayar sisa terbaru di dalam transaksi DB.
5. Tombol Parsial memvalidasi amount > 0 dan <= sisa.
6. Payment harus membuat `dues_payment`, income posted, ledger IN dan audit atomik.
7. Void payment harus menghitung ulang status/sisa invoice.
8. Waive hanya invoice tanpa histori payment; waive penuh saja. Baseline use case/repository belum mencegah waive pada status PARTIAL; perbaiki dan lakukan guard ulang di dalam transaksi database.
9. Kuitansi tampil setelah commit dan bisa dibagikan via Share Sheet.

Test: `TV-006..TV-009`, duplicate quick pay/concurrency, foreign key, rollback.

## Tahap 4 — Impor dan ekspor

1. Implementasikan kontrak `CSV-TEMPLATES.md` dan `IMPORT-EXPORT.md` secara persis.
2. CSV parser harus menangani UTF-8/BOM, quote, koma, newline dan cell kosong.
3. Tampilkan preview, invalid rows, duplicates, cutoff, dan jumlah record.
4. financial import wajib all-or-nothing.
5. Transaksi CSV standar hanya INCOME/EXPENSE/TRANSFER; opening balance/adjustment harus wizard khusus.
6. Payment CSV harus match invoice; jangan auto-create invoice dari nominal payment.
7. Formula-safe CSV export; PDF/XLSX dari report model bersama.
8. Tidak ada saldo berjalan/closing balance yang diimpor sebagai sumber kebenaran.

Test malformed files, duplicates, `TV-014`, cut-off boundary `TV-022`, formula injection, all-or-nothing rollback.

## Tahap 5 — Backup dan restore

1. Pertahankan reader backup legacy yang didukung.
2. Audit `EncryptedBackupCodec` saat ini sebelum menyebutnya aman atau membuat format baru.
3. Jangan menulis cipher sendiri atau mengganti byte format tanpa menaikkan version.
4. Backup harus snapshot konsisten, serialisasi seluruh tabel, lampiran, manifest dan checksum.
5. Restore harus memeriksa versi, size limits, path traversal, checksums, relasi, ledger, payments, lampiran, foreign key dan integrity check.
6. Import ke staging DB; swap aktif hanya setelah semua pemeriksaan lulus.
7. Gagal restore tidak boleh mengubah database aktif.
8. `lastSuccessfulBackupAt` hanya berubah setelah file save terkonfirmasi OS, bukan setelah Share Sheet terbuka.

Test TV-021, wrong password, corrupted/truncated/oversized ZIP, path traversal, manifest invalid, staging failure, old backup migration.

## Tahap 6 — Periode, kas opname dan fitur operasional

1. Tambahkan/validasi `book_periods` dan `period_events`.
2. Close menyimpan snapshot revision dan mengunci tanggal periode.
3. Reopen wajib alasan; snapshot close lama tidak ditimpa.
4. Periode baru tidak membuat opening balance baru.
5. Kas opname menghitung fisik - sistem; adjustment dibuat hanya setelah konfirmasi dan alasan.
6. Kegiatan/RAB tidak menambah saldo; realisasi berasal dari expense posted.
7. Template hanya mengisi form, bukan posting.
8. Backup reminder 30 hari; transaksi tutup buku tidak otomatis berjalan tanpa konfirmasi.

Test `TV-012`, `TV-013`, period lock/reopen, snapshot revisions.

## Tahap 7 — UI/UX polish

1. Terapkan sistem warna dan semantik `UI-UX.md`.
2. Gunakan kartu yang bersih, hirarki nominal jelas, ikon + label, warna bukan satu-satunya sinyal.
3. Implementasikan loading/empty/error/success/disabled/conflict state.
4. Terapkan grafik interaktif dengan alternatif ringkasan tabel/teks.
5. Implementasikan Share Sheet untuk ringkasan kas dan kuitansi; jangan menyatakan pesan terkirim.
6. Terapkan TalkBack, font scaling 200%, target 48dp, contrast AA, dark theme dan reduced motion.
7. Jangan merusak alur input karena animasi atau refresh.

## Tahap 8 — Validasi akhir dan laporan

Jalankan minimal:

```powershell
.\\gradlew.bat :shared:testDebugUnitTest
.\\gradlew.bat :composeApp:assembleDebug
```

Tambahkan task migrasi/connected tests yang relevan. iOS hanya boleh diklaim setelah build dan test di macOS/Xcode.

Hasil akhir yang wajib dilaporkan:
- Daftar file yang diubah.
- Migrasi schema dan cara kompatibilitas data lama.
- Fitur terimplementasi / belum / blocked.
- Hasil setiap test dengan output aktual.
- Status build APK dan lokasi file aktual jika berhasil.
- Risiko tersisa, terutama backup crypto, import, dan data integrity.
- Jangan commit/push tanpa instruksi pemilik.
