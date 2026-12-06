# Indeks Spesifikasi KasTar v3

Dokumen master `../Perancangan_Lengkap_Bendahara_Karang_Taruna.md` adalah pintu masuk tunggal; dokumen v3 menjadi spesifikasi terpadu untuk aplikasi khusus satu Bendahara, offline-only, dengan ekspor/impor yang terkontrol.

## Urutan baca wajib

1. `../README.md` — ringkasan dan keputusan produk.
2. `../AGENTS.md` — aturan kerja coding agent.
3. `PRD.md` — tujuan, pengguna, scope, dan prioritas.
4. `REQUIREMENTS.md` — ID kebutuhan dan acceptance criteria.
5. `WORKFLOW-BENDAHARA.md` — alur pekerjaan nyata.
6. `FINANCIAL-ALGORITHM.md` — sumber kebenaran rumus uang.
7. `FINANCIAL-TEST-VECTORS.md` — angka contoh untuk test.
8. `DATABASE.md` + `DATA-DICTIONARY.md` — entitas, relasi, kolom, constraints.
9. `DIAGRAMS.md` + `STATE-MACHINES.md` + `SCREEN-FLOW-CATALOG.md` — flowchart, status, dan katalog layar.
10. `ARCHITECTURE.md` — pembagian lapisan dan modul.
11. `UI-UX.md` + `ACCESSIBILITY.md` — layar, warna, interaksi, aksesibilitas.
12. `IMPORT-EXPORT.md` + `CSV-TEMPLATES.md` — pertukaran tabel.
13. `BACKUP-RESTORE.md` + `SECURITY.md` — backup penuh dan keamanan.
14. `TESTING.md` + `ERROR-CATALOG.md` + `TRACEABILITY-MATRIX.md` — test dan keterlacakan.
15. `IMPLEMENTATION-PLAN.md` + `TASKS.md` + `RELEASE.md` — tahapan pengerjaan.

## Peta dokumen

| Area | Dokumen |
|---|---|
| Produk | `PRD.md`, `REQUIREMENTS.md`, `WORKFLOW-BENDAHARA.md`, `GLOSSARY.md` |
| Finansial | `FINANCIAL-ALGORITHM.md`, `FINANCIAL-TEST-VECTORS.md`, `STATE-MACHINES.md` |
| Teknis | `ARCHITECTURE.md`, `DATABASE.md`, `DATA-DICTIONARY.md`, `CONFIGURATION.md`, `CODING-STANDARDS.md` |
| Alur/visual | `DIAGRAMS.md`, `STATE-MACHINES.md`, `SCREEN-FLOW-CATALOG.md`, `UI-UX.md`, `ACCESSIBILITY.md` |
| Data portabel | `IMPORT-EXPORT.md`, `CSV-TEMPLATES.md`, `BACKUP-RESTORE.md`, `SECURITY.md`, `PRIVACY.md` |
| Kualitas | `TESTING.md`, `ERROR-CATALOG.md`, `TRACEABILITY-MATRIX.md`, `RELEASE.md` |
| Eksekusi | `ANTIGRAVITY-PROMPT.md`, `IMPLEMENTATION-PLAN.md`, `TASKS.md`, `CHANGELOG.md` |

## Status dokumen vs implementasi

Dokumen adalah target. Fitur tidak boleh dianggap sudah terimplementasi sampai diverifikasi pada source code, database, test, dan build aktual. `REPOSITORY-AUDIT.md` mencatat kondisi baseline yang diketahui per 6 Desember 2026.

## Aturan perubahan

Perubahan aturan finansial harus memperbarui sekaligus algoritma, database bila perlu, flowchart, test vectors, testing, dan matriks keterlacakan. Perubahan UI harus memperbarui UI-UX dan screenshot/test terkait. Perubahan backup atau impor harus menyertakan uji kompatibilitas versi lama.
