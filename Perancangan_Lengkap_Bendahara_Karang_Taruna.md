# PERANCANGAN LENGKAP KASTAR — APLIKASI KHUSUS BENDAHARA KARANG TARUNA

**Versi dokumen master:** 3.0.0  
**Tanggal:** 6 Desember 2026  
**Status:** Spesifikasi target produk dan implementasi; bukan bukti bahwa fitur telah selesai di kode.  
**Model pengguna:** satu Bendahara, satu perangkat pencatatan resmi.  
**Mode v1:** offline-only, local-only, tanpa backend dan tanpa sinkronisasi otomatis.

> Dokumen ini menggantikan dokumen master perencanaan versi sebelumnya. Untuk rincian normatif, ikuti dokumen sumber kebenaran yang ditautkan. Jangan mempertahankan aturan multi-role, multi-user, atau sinkronisasi dari dokumen lama sebagai scope v1.

---

## 1. Ringkasan produk

KasTar adalah aplikasi pencatatan keuangan Karang Taruna yang dipakai oleh satu Bendahara pada satu perangkat Android. Aplikasi mengelola kas organisasi, akun tunai/bank/e-wallet, transaksi pemasukan dan pengeluaran, transfer antar-akun, anggota, tagihan dan pembayaran iuran, kegiatan/RAB, kas opname, laporan, ekspor-impor, serta backup-restore.

Aplikasi harus mudah dipakai oleh Bendahara yang tidak harus memahami istilah akuntansi. UI memakai Bahasa Indonesia, warna semantik, grafik yang dapat disentuh, tombol besar, dan alur input singkat. Meski visualnya penuh warna dan interaktif, angka keuangan tetap menjadi pusat kebenaran dan semua operasi uang wajib divalidasi pada domain/database.

### Tujuan utama

1. Mencatat uang masuk dan keluar dengan cepat.
2. Menampilkan saldo total dan saldo setiap akun secara akurat.
3. Memastikan transfer tidak dianggap pemasukan atau pengeluaran organisasi.
4. Mencatat pembayaran iuran penuh maupun parsial berkali-kali.
5. Menghasilkan kuitansi dan laporan yang konsisten.
6. Menyimpan data secara lokal dan tetap berfungsi tanpa internet.
7. Memindahkan seluruh data ke perangkat lain melalui file ekspor/backup yang tervalidasi.
8. Mengurangi risiko kesalahan melalui audit, idempotensi, rollback, dan pengujian.

## 2. Keputusan produk yang tidak boleh disimpangkan

| Area | Keputusan v1 |
|---|---|
| Pengguna | Satu Bendahara sebagai operator aplikasi |
| Peran UI | Tidak ada pemilih role, profil Ketua, Sekretaris, atau akun anggota |
| Profil teknis lama | Tabel `local_users` boleh dipertahankan sementara untuk kompatibilitas ID/audit/backup; UI tetap satu operator |
| Platform | Android target utama; iOS hanya dinyatakan siap setelah diuji di macOS/Xcode |
| Bahasa | Kotlin, Kotlin Multiplatform, Compose Multiplatform |
| Database | SQLite lokal melalui SQLDelight |
| Server | Tidak ada backend, API, cloud database, remote login, atau sinkronisasi otomatis |
| Mata uang | IDR, disimpan sebagai integer rupiah 64-bit |
| Saldo | Hasil kalkulasi ledger transaksi posted yang sah; bukan angka yang diedit bebas |
| Transaksi posted | Tidak dihapus permanen dan tidak diedit langsung; koreksi melalui void + transaksi pengganti |
| Ekspor tabel | CSV UTF-8 dengan preview dan validasi |
| Laporan | PDF, CSV, XLSX sesuai kemampuan platform yang diuji |
| Backup penuh | Paket portabel `.kastar` berisi manifest, data, lampiran, versi, checksum, dan opsi enkripsi yang sudah direview |
| Restore | Restore mengganti data lokal setelah preview dan validasi pada database staging; tidak melakukan merge otomatis |
| Berbagi | Android Share Intent/iOS Share Sheet; aplikasi tidak mengklaim pesan WhatsApp terkirim |

Dokumen normatif: [PRD](docs/PRD.md), [Requirements](docs/REQUIREMENTS.md), [Architecture](docs/ARCHITECTURE.md), [Security](docs/SECURITY.md), [Backup & Restore](docs/BACKUP-RESTORE.md).

## 3. Navigasi aplikasi

Empat tab utama:

1. **Beranda** — saldo total/per akun, arus kas, tunggakan, grafik, aktivitas, aksi cepat, status backup.
2. **Transaksi** — pemasukan, pengeluaran, transfer, draft, riwayat, pencarian, filter, detail, void.
3. **Iuran** — sub-tab `Tagihan` dan `Anggota`; generate tagihan, bayar cepat, pembayaran parsial, kuitansi, histori.
4. **Lainnya** — kegiatan/RAB, laporan, kas opname, template, ekspor-impor, backup-restore, tutup buku, audit, pengaturan.

Anggota bukan tab utama. Pengelolaan anggota digabung ke menu Iuran karena kebutuhan Bendahara terhadap data anggota paling sering berkaitan dengan tagihan/pembayaran.

## 4. Alur operasional Bendahara

### Setup pertama

Bendahara mengisi nama Karang Taruna, nama Bendahara, akun kas utama, saldo riil saat cut-off akhir hari, tanggal cut-off, dan PIN opsional. Default cut-off adalah kemarin menurut `Asia/Jakarta`; transaksi operasional normal dimulai keesokan harinya. Detail alamat/wilayah/masa bakti dapat dilengkapi nanti. Setup membuat organisasi, profil operator tunggal, akun kas, setting, dan transaksi `OPENING_BALANCE` bila saldo lebih dari nol.

### Pencatatan transaksi

Bendahara memilih Uang Masuk, Uang Keluar, atau Pindah Uang. Form menonjolkan nominal, akun, kategori, tanggal, dan keterangan. Tombol utama `Simpan & Posting`; `Simpan Draft` menjadi tindakan sekunder. Posting melakukan validasi domain dan operasi database atomik, lalu memperbarui ringkasan saldo dari ledger.

### Pembayaran iuran

Bendahara memilih periode dan jenis iuran, memilih akun kas penerima sekali, lalu menekan `Lunas` untuk membayar sisa tagihan atau `Bayar Sebagian` untuk memasukkan nominal. Pembayaran membuat payment, transaksi pemasukan, ledger IN, serta audit dalam satu transaksi database. Repository wajib membaca ulang sisa di dalam transaksi database agar dua ketukan/request bersamaan tidak menggandakan pembayaran.

### Tutup buku

Bendahara meninjau transaksi, draft, tagihan, kas opname, dan laporan. Aplikasi membuat snapshot periode dengan revision dan audit, kemudian mengunci tanggal dalam periode itu. Pembukaan kembali memerlukan alasan. Tutup buku tidak membuat transaksi saldo awal baru; saldo awal periode berikutnya dihitung dari ledger.

### Pindah perangkat/serah terima

Bendahara membuat backup penuh, memindahkan file secara manual, lalu restore pada instalasi baru. Aplikasi menampilkan identitas backup dan ringkasan data sebelum mengganti database lokal. Tidak ada sinkronisasi otomatis antara perangkat lama dan baru.

Rincian: [Workflow Bendahara](docs/WORKFLOW-BENDAHARA.md), [User Guide](docs/USER-GUIDE.md), [Diagrams](docs/DIAGRAMS.md), [State Machines](docs/STATE-MACHINES.md).

## 5. Algoritma perhitungan uang — aturan ringkas

KasTar menggunakan buku kas berbasis arus uang (*cash-basis cash book*), bukan jurnal ganda perusahaan. Semua nominal adalah rupiah bulat positif; tanda masuk/keluar berasal dari arah ledger.

### Saldo akun

`Saldo Akun = Total Ledger IN sah - Total Ledger OUT sah`

Transaksi sah adalah header berstatus `POSTED` yang tidak `VOIDED`. Draft dan void tidak dihitung. Total organisasi adalah jumlah saldo semua akun yang memiliki saldo/histori, termasuk akun yang diarsipkan; akun nonaktif tidak boleh menerima transaksi baru.

### Jenis transaksi

| Jenis | Dampak |
|---|---|
| `OPENING_BALANCE` | Satu ledger IN untuk posisi saldo pada tanggal cut-off awal |
| `INCOME` | Satu ledger IN ke akun penerima |
| `EXPENSE` | Satu ledger OUT dari akun sumber |
| `TRANSFER` | Satu OUT dari akun asal dan satu IN ke akun tujuan, nominal sama; netral bagi total organisasi |
| `INCOME` dengan `purpose=CASH_ADJUSTMENT` | Penyesuaian kas lebih; dipisahkan dari pemasukan operasional |
| `EXPENSE` dengan `purpose=CASH_ADJUSTMENT` | Penyesuaian kas kurang; dipisahkan dari pengeluaran operasional |

`TransactionType` tetap empat nilai yang sudah ada di source code. Kas opname memakai `purpose=CASH_ADJUSTMENT` pada INCOME/EXPENSE, bukan enum baru, agar migrasi lebih kompatibel. Purpose adjustment wajib terkait catatan cash count.

### Saldo awal dan tanggal mundur

Saldo awal hanya dicatat saat setup/migrasi untuk uang yang belum diwakili histori. Dilarang memasukkan saldo akhir histori sebagai saldo awal lalu mengimpor histori yang sama. Setiap transaksi bertanggal mundur harus menghitung ulang saldo kronologis sejak tanggal terdampak; saldo saat ini yang cukup tidak otomatis berarti transaksi valid. Default kebijakan saldo negatif adalah tidak diizinkan.

### Iuran

`Total Dibayar = SUM(payment yang transaksi INCOME-nya POSTED dan tidak VOIDED)`  
`Sisa Tagihan = max(0, amount_due - Total Dibayar)`

Status diturunkan dari data: `UNPAID`, `PARTIAL`, `PAID`, `WAIVED`, atau `OVERPAID` hanya untuk data lama/kebijakan eksplisit. Default v1 menolak pembayaran melebihi sisa. Pembebasan `WAIVED` hanya berlaku untuk tagihan penuh yang belum pernah memiliki payment record. Tagihan parsial tidak boleh dialihkan ke WAIVED pada v1.

### Laporan

`Saldo Akhir = Saldo Awal + Pemasukan Operasional - Pengeluaran Operasional + Penyesuaian Bersih`

Transfer ditampilkan terpisah dan tidak memengaruhi total organisasi. Total sisa tagihan dibedakan dari tunggakan yang sudah jatuh tempo. Anggaran kegiatan tidak pernah menambah saldo kas.

Cut-off merupakan akhir hari; transaksi pertama pada hari setelah cut-off sudah memasukkan opening balance ke saldo awal laporan.

Rumus lengkap dan angka fixture: [Financial Algorithm](docs/FINANCIAL-ALGORITHM.md) dan [Financial Test Vectors](docs/FINANCIAL-TEST-VECTORS.md).

## 6. Model data dan arsitektur

Lapisan UI Compose hanya menyajikan state dan mengirim event. Use case/domain memvalidasi bisnis serta menghitung uang. Repository mengelola SQLite melalui SQLDelight. Lampiran disimpan sebagai file privat; database menyimpan metadata/hash/path relatif. Backup, CSV, PDF, dan XLSX bekerja lokal.

Entitas utama:
- organization, local operator, settings;
- cash accounts, categories;
- transaction headers, ledger entries;
- members, dues types, dues invoices, dues payments;
- activities, budget items, attachments, audit logs;
- transaction templates, cash counts;
- book periods, period events;
- import batches, import row results, backup history.

Model konseptual v3 tidak boleh diterapkan dengan rename/drop tabel secara destruktif. Repositori saat ini memakai nama seperti `local_users`, `transactions`, `dues_bills`, dan tabel lain; migrasi harus mempertahankan ID dan referensi historis. Semua operasi multi-tabel harus atomik.

Rincian: [Architecture](docs/ARCHITECTURE.md), [Database](docs/DATABASE.md), [Data Dictionary](docs/DATA-DICTIONARY.md), [Repository Audit](docs/REPOSITORY-AUDIT.md).

## 7. Ekspor, impor, backup, dan restore

### CSV

CSV dipakai untuk pertukaran tabel tertentu, misalnya anggota, akun, kategori, jenis iuran, transaksi yang didukung, serta pembayaran yang sudah dipetakan ke invoice. Setiap impor harus melalui parse, validasi, deduplikasi, pratinjau, konfirmasi, lalu commit. Batch transaksi keuangan bersifat all-or-nothing. Opening balance tidak boleh masuk CSV transaksi standar; gunakan wizard cut-off khusus. Jangan impor saldo akhir/berjalan sebagai sumber kebenaran.

### Backup `.kastar`

Backup penuh berisi manifest, version, JSON data, lampiran yang direferensikan, ukuran, checksum, dan metadata enkripsi. Restore memvalidasi file, ukuran, versi, path traversal, checksum, hubungan data, ledger, payment, file, foreign key, dan integrity check pada database staging. Database aktif hanya diganti setelah seluruh tahap lulus. Backup bukan sync dan restore bukan merge.

### Kriptografi

Source saat ini memiliki codec legacy `KTENC01` berbasis ChaCha20 + HMAC-SHA256 Encrypt-then-MAC dengan PBKDF2-HMAC-SHA256 60.000 iterasi. Itu adalah fakta implementasi lama, bukan bukti bahwa parameter/konstruksi sudah layak untuk rilis baru. Pertahankan pembacaan backup legacy yang didukung dan lakukan review independen sebelum memakai/menetapkan format enkripsi baru. Jangan menulis cipher sendiri atau mengubah format byte tanpa versioning.

Rincian: [Import/Export](docs/IMPORT-EXPORT.md), [CSV Templates](docs/CSV-TEMPLATES.md), [Backup/Restore](docs/BACKUP-RESTORE.md), [Security](docs/SECURITY.md), [Privacy](PRIVACY.md).

## 8. UI/UX

Desain harus mobile-first, penuh warna tetapi tidak berlebihan, dan mudah dipahami.
- Biru: identitas dan aksi utama.
- Hijau: uang masuk.
- Merah/coral: uang keluar dan tindakan berbahaya.
- Ungu: iuran/tagihan.
- Oranye/amber: peringatan/jatuh tempo/backup.
- Cyan/teal: informasi akun dan transfer.
- Warna selalu disertai ikon, label, atau tanda nominal; jangan mengandalkan warna saja.

Beranda memprioritaskan saldo total, saldo per akun, arus kas, iuran, aksi cepat, transaksi terakhir, dan status backup. Form transaksi memprioritaskan keypad nominal, akun, kategori, tanggal, dan keterangan. Iuran menyediakan mode rapat/bayar cepat. Semua layar mempunyai loading, empty, success, error, disabled, dan conflict states. Grafik harus memiliki alternatif angka/tabel. Target sentuh minimal 48dp, dukungan TalkBack, font scaling, dark theme, dan reduced motion.

Rincian layar, token warna, microcopy, motion, dan aksesibilitas: [UI-UX](docs/UI-UX.md), [Accessibility](docs/ACCESSIBILITY.md).

## 9. Keamanan, audit, dan privasi

- PIN lokal opsional; hash + salt, tidak ada PIN/password dalam log.
- Database dan lampiran dalam penyimpanan privat aplikasi.
- Semua impor/backup dianggap input tidak tepercaya.
- Tidak ada jaringan, analytics, ads, telemetry, remote config, atau auto-upload.
- Audit wajib untuk posting, void, payment, waive, adjustment, import, restore, close/reopen, dan perubahan setting sensitif.
- PII anggota diminimalkan pada ekspor dan ringkasan grup.
- Operasi gagal tidak boleh meninggalkan status transaksi yang ambigu.

## 10. Pengujian dan Definition of Done

Semua test vectors keuangan TV-001 sampai TV-022 wajib menjadi test yang dapat direproduksi. Test meliputi:
- saldo, transfer, draft, void, backdate, overflow, idempotency;
- pembayaran parsial, quick pay, double request, race payment-vs-waive, void payment;
- akun/anggota arsip, kas opname, close/reopen;
- CSV parse, duplicate, formula injection, cut-off, rollback;
- backup, wrong password, corrupt ZIP, path traversal, staging failure, kompatibilitas legacy;
- airplane mode, UI states, accessibility, performa, dan device test.

Perintah baseline Windows:

```powershell
.\gradlew.bat :shared:testDebugUnitTest
.\gradlew.bat :composeApp:assembleDebug
```

Jangan menyatakan test/build lulus tanpa output aktual. iOS hanya dinyatakan siap setelah build, signing, simulator, dan pengujian di macOS/Xcode.

## 11. Prioritas implementasi

- **P0 — integritas data/keuangan:** audit baseline, setup satu Bendahara, database migration aman, ledger, saldo, pemasukan, pengeluaran, transfer, void/koreksi, tanggal mundur, tutup periode, idempotency, backup/restore tervalidasi, dan test keuangan.
- **P1 — operasi Bendahara:** iuran, anggota, bayar cepat, kuitansi, laporan, ekspor/impor CSV terkontrol, Share Sheet, pengingat backup.
- **P2 — peningkatan operasional/UX:** kegiatan/RAB, kas opname, template transaksi, grafik lanjutan, dan polish visual non-kritis.

Setiap tahap harus diawali audit source. Jangan membangun ulang proyek dari nol bila arsitektur yang sudah ada dapat disempurnakan.

## 12. Peta dokumen lengkap

Mulai dari `README.md`, `AGENTS.md`, dan [Indeks Dokumentasi](docs/INDEX.md). Dokumen utama:

| Kebutuhan | Dokumen normatif |
|---|---|
| Tujuan dan scope | [PRD](docs/PRD.md), [Requirements](docs/REQUIREMENTS.md) |
| Alur kerja Bendahara | [Workflow](docs/WORKFLOW-BENDAHARA.md), [User Guide](docs/USER-GUIDE.md) |
| Rumus uang | [Financial Algorithm](docs/FINANCIAL-ALGORITHM.md), [Test Vectors](docs/FINANCIAL-TEST-VECTORS.md) |
| Database | [Database](docs/DATABASE.md), [Data Dictionary](docs/DATA-DICTIONARY.md) |
| Flowchart | [Diagrams](docs/DIAGRAMS.md), [State Machines](docs/STATE-MACHINES.md), [Screen Flow Catalog](docs/SCREEN-FLOW-CATALOG.md) |
| UI/UX | [UI-UX](docs/UI-UX.md), [Accessibility](docs/ACCESSIBILITY.md) |
| Ekspor/impor | [Import/Export](docs/IMPORT-EXPORT.md), [CSV Templates](docs/CSV-TEMPLATES.md) |
| Backup dan keamanan | [Backup/Restore](docs/BACKUP-RESTORE.md), [Security](docs/SECURITY.md), [Privacy](PRIVACY.md) |
| Audit dan kualitas | [Repository Audit](docs/REPOSITORY-AUDIT.md), [Error Catalog](docs/ERROR-CATALOG.md), [Testing](docs/TESTING.md), [Traceability](docs/TRACEABILITY-MATRIX.md) |
| Implementasi dan rilis | [Implementation Plan](docs/IMPLEMENTATION-PLAN.md), [Tasks](docs/TASKS.md), [Release](docs/RELEASE.md), [Antigravity Prompt](ANTIGRAVITY-PROMPT.md) |

## 13. Riwayat keputusan dan batas audit

- Dokumen master versi sebelumnya memuat model multi-role lokal dan beberapa desain lama yang tidak lagi sesuai dengan kebutuhan terbaru. Untuk v3, seluruh UI operasional ditetapkan khusus satu Bendahara. Struktur `local_users` dapat dipertahankan sementara hanya untuk kompatibilitas data, audit, dan migrasi.
- Repository baseline telah diperiksa melalui GitHub pada branch `main`, commit `f0cdb32ba8b58f8c90f8b8b02cff2ee62cf6badf`. Audit source bukan build/test atau review menyeluruh semua baris kode.
- Temuan spesifik dan gap implementasi dicatat di `docs/REPOSITORY-AUDIT.md`.
- Tidak ada kode repository yang diubah sebagai bagian dari paket dokumentasi ini. Tidak ada commit atau push.

---

**Aturan terakhir:** bila algoritma uang, UI, database, diagram, test, dan laporan berbeda, jangan memilih yang paling mudah. Ikuti `docs/FINANCIAL-ALGORITHM.md` sebagai sumber kebenaran keuangan, buat perubahan terdokumentasi, dan perbarui seluruh artefak terkait dalam satu rangkaian pekerjaan.
