# Arus

APK Android pribadi untuk mencatat transaksi dari notifikasi blu, wondr, GoPay, dan DANA, lalu mencocokkannya dengan mutasi CSV/XLSX.

## Pakai

1. Pasang APK debug di Android 8.0 atau lebih baru.
2. Buka **Akun** dan isi saldo awal tiap akun yang dipakai.
3. Buka **Pengaturan → Aktifkan akses**, lalu izinkan **Arus — baca transaksi**. Matikan sumber yang tidak ingin dipantau pada layar yang sama.
4. Periksa tab **Aktivitas**, terutama transaksi bertanda **Perlu dicek**.
5. Impor mutasi dari tab **Akun**, tinjau transaksi yang akan dimasukkan, lalu cocokkan saldo dengan angka resmi.
6. Untuk mengumpulkan contoh format baru, aktifkan **Mode latihan** di **Pengaturan**. Selama aktif, pencatatan otomatis dijeda. Buka **Lihat laporan latihan**, periksa dan edit teks yang disamarkan, lalu **Salin** untuk ditempel di chat atau **Bagikan** lewat menu Android. Matikan mode latihan untuk melanjutkan pencatatan otomatis.
7. Jika contoh tidak muncul, buka **Pengaturan → Diagnostik notifikasi**. Lihat waktu listener tersambung dan status terakhir blu. **Uji teks notifikasi** bisa dipakai untuk mencoba parser dengan teks yang sudah disamarkan tanpa transaksi sungguhan.

Data tersimpan di perangkat. APK tidak meminta kata sandi bank dan tidak menggunakan server. Saldo di antara dua rekonsiliasi adalah perkiraan. Notifikasi berformat belum dikenal masuk **Perlu dicek** jika memuat nominal dan petunjuk transaksi, tanpa mengubah saldo sampai disetujui. Contoh notifikasi nyata yang sudah disamarkan tetap diperlukan untuk menyempurnakan dukungan tiap aplikasi.

Aturan arah transaksi: **transaksi berhasil** umumnya keluar; **diterima/dana masuk** masuk; **top up/isi ulang** masuk untuk GoPay dan DANA tetapi keluar untuk blu dan wondr. **Setor tunai** ke bank masuk. Petunjuk yang saling bertentangan atau beberapa nominal berbeda masuk **Perlu dicek**.

Mode latihan menyimpan maksimal 100 contoh notifikasi dari aplikasi yang diaktifkan, termasuk yang tidak memuat nominal atau belum dikenali. Pesan dengan petunjuk keamanan dilewati. Data latihan tersimpan lokal, bisa dihapus dari layar laporan, dan tidak dikirim otomatis. Penyamaran identitas bersifat upaya terbaik, jadi laporan perlu diperiksa sebelum dibagikan.

Sumber notifikasi dikenali lewat ID aplikasi Android yang persis: blu (`com.bcadigital.blu`), wondr (`id.bni.wondr`), GoPay konsumen (`com.gojek.gopay`), dan DANA (`id.dana`). Aplikasi merchant tidak dipantau. Jika versi lama telanjur mencatat GoPay Merchant, buka **Pengaturan → Bersihkan catatan GoPay lama** untuk menghapus semua data otomatis GoPay setelah membaca konfirmasinya, lalu cocokkan saldo GoPay lagi.

## Build

Proyek memakai Android Gradle Plugin 8.13.0, Kotlin 2.0.21, Compose Material 3 1.3.1, dan Android SDK 35. Jalankan `gradle :app:assembleDebug` dengan Gradle 8.14.3 dan JDK 21. APK keluar di `app/build/outputs/apk/debug/app-debug.apk`.

Contoh parser tersamarkan disimpan di `checks/notice-fixtures.tsv`. Jalankan `checks/FunctionalSmoke.java` setelah build untuk menguji format baru tanpa membuat transaksi asli. Jika ada notifikasi yang gagal, tambahkan contohnya ke file itu setelah menghapus nama, nomor rekening, dan data pribadi.
