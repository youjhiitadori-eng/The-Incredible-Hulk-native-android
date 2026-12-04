# Hulk Android Port - The Incredible Hulk (2008)

Port Android native (C++ NDK) untuk game **The Incredible Hulk (2008, PC)**.
Engine: SDL2 + OpenGL ES 2.0 + miniaudio + stb_image.

> Proyek penggemar, tidak resmi. The Incredible Hulk dan semua asetnya milik pemilik masing-masing
> (Sega, Edge of Reality, Marvel). **Aset dan file game tidak disertakan**: kamu harus punya salinan game sendiri.

---

## Cerita game

Bruce Banner adalah ilmuwan yang tubuhnya berubah akibat radiasi gamma. Setiap kali amarahnya memuncak,
ia berubah menjadi Hulk, raksasa hijau dengan kekuatan nyaris tanpa batas. Banner hanya ingin hidup tenang
dan mencari cara menyembuhkan diri, tapi militer terus memburunya karena menganggap Hulk senjata sekaligus ancaman.

Game ini mengikuti momen-momen dari film The Incredible Hulk (2008), lalu menambahkan alur dan karakter dari
dunia komik. Kamu berperan sebagai Hulk di sebuah kota Manhattan yang bisa dijelajahi bebas (dunia terbuka),
dengan musuh yang makin besar: pasukan militer, robot Hulkbuster, makhluk raksasa seperti Abomination dan Bi-Beast,
sampai ancaman tertinggi berupa Tony Stark dengan armor Hulkbuster.

## Cara mainin game (game aslinya)

- **Dunia terbuka**: jelajahi Manhattan dan hancurkan apa saja di jalanmu, dari tiang lampu, mobil, sampai gedung.
- **Kemampuan Hulk**: berbagai serangan dan kemampuan terbuka serta meningkat seiring kamu maju dalam cerita.
- **Rage (amarah)**: serangan yang lebih kuat butuh jumlah rage tertentu, jadi bertarunglah agresif untuk mengisinya.
- **Misi dan sampingan**: selain misi utama ada sub-quest dan minigame.

> **Status port ini**: gameplay penuh (level/dunia, animasi, physics, audio, logika game) **belum ada**.
> Untuk saat ini yang jalan adalah menu, viewer model 3D dan viewer tekstur. Lihat bagian "Status".

---

## Cara pasang dan main (port Android)

### 1. Pasang APK
Build dari GitHub (lihat bagian "Build APK"), download APK-nya, lalu install di HP.

### 2. Taruh data game di HP
Dari game aslinya (folder `TheIncredibleHulk/data`), untuk tahap ini cukup 3 file:

- `index.ind`
- `TEXTURES.ARC`
- `MODELS.ARC`

(Menyalin seluruh folder `data` juga boleh.) Nama file harus persis, huruf besar/kecil berpengaruh.
Taruh di salah satu lokasi ini:

- `/sdcard/Hulk/data/`
  Aktifkan dulu: **Pengaturan > Aplikasi > Hulk Port > Akses semua file** (All files access).
- `/sdcard/Android/data/com.hulk.port/files/data/`
  Tanpa izin khusus, tapi di Android 11+ sebagian file manager tidak bisa menulis ke sini.

### 3. Buka app
- **Layar merah** = folder data tidak ditemukan. Cek lokasi dan nama file di atas.
  Path yang dicari tercetak di logcat: `adb logcat -s SDL`.
- Kalau data ketemu, kamu masuk ke menu.

---

## Kontrol

### Layar sentuh
| Aksi | Fungsi |
|---|---|
| Ketuk layar di menu | Masuk viewer model |
| Ketuk sepertiga kiri / kanan | Model atau tekstur sebelumnya / berikutnya |
| Ketuk tengah | Pindah viewer Model <-> Tekstur |
| Geser jari | Putar model |
| Tombol Back HP | Kembali ke menu |

### Gamepad (PS4/PS5 lewat Bluetooth atau kabel; Xbox dan lainnya juga jalan lewat SDL)
| Tombol | Fungsi |
|---|---|
| X | Mulai / kembali dari layar merah |
| Bulat | Kembali ke menu |
| D-pad kiri/kanan atau L1/R1 | Sebelumnya / berikutnya |
| Segitiga | Pindah viewer model / tekstur |
| Stik kanan | Putar model |
| Stik kiri atas/bawah | Zoom |

---

## Menu, video latar, dan pengaturan

**PENGATURAN** (tersimpan otomatis di `settings.cfg` di folder data app):

- Resolusi internal: Asli atau 360p sampai 1080p (dirender kecil lalu diperbesar)
- FPS: 20 / 24 / 30 / 60
- Aspect Ratio: isi layar / 16:9
- Screen Refresh Rate: Auto / 60 / 90 / 120 Hz (tergantung HP)
- Kualitas Tekstur
- Tampilkan FPS
- Video latar nyala/mati

**Video latar di dalam APK**: taruh `bg.mp4` di `app/src/main/assets/bg.mp4` lalu build ulang.
Disarankan di bawah 20 MB (720p, 10-20 detik, H.264, tanpa audio).

**Video latar dari penyimpanan** (tanpa build ulang): taruh `bg.mp4` (H.264, disarankan 16:9, 720p) di
`/sdcard/Hulk/bg.mp4` atau `/sdcard/Android/data/com.hulk.port/files/bg.mp4`. File ini menimpa yang di APK.
Tanpa video, latarnya gradien hijau bergerak. Video diputar loop tanpa suara dan digelapkan 45%
supaya logo terbaca (ubah `videoDim` di `main.cpp`).

**Logo dan avatar**: `app/src/main/assets/pp.png` dan `title.png`. Timpa dengan gambar lain (nama sama).

**Teks "Created by"**: ubah konstanta `CREATED_BY` di `app/src/main/cpp/main.cpp`.

---

## Status

Milestone 3: menu (video latar + logo), viewer model 3D bertekstur, dan viewer tekstur.

Sudah jalan:
- Membaca `index.ind` dan arsip `.ARC` milik game.
- 1365 tekstur tampil (DXT1/DXT3/DXT5/RGB32).
- 1543 model (4578 mesh) terbaca dan tampil dengan tekstur asli (pose bawaan, tanpa animasi).

Belum ada: animasi, level/dunia, physics, audio, dan logika game.

---

## Build APK via GitHub (tanpa setup lokal)

1. Upload semua isi folder proyek ke repo GitHub baru.
2. Tab **Actions** > **Build APK** > **Run workflow**.
3. Download APK dari **Artifacts** (`hulk-debug-apk`).

**Jangan upload aset atau file game ke repo.** Hanya kode engine.

## Tool PC / Termux

Format arsip hasil analisis dijelaskan di komentar `engine/arc.h`:
`index.ind` berisi 26 section (Textures, Models, Animations, Sounds, ...) berisi daftar (offset, size) ke file
`<NAMA8>.ARC`. Tiap entry diawali nama aset (string C). Tekstur = pembungkus `TXFL` + file DDS biasa.

```
cd tools/arc_dump && cmake -B build && cmake --build build
./build/arc_dump /path/data sections
./build/arc_dump /path/data list Textures 20
./build/arc_dump /path/data tex 10 out.ppm

# uji parser model (butuh g++)
g++ -std=c++17 -O2 -o model_dump model_dump.cpp
./model_dump /path/data stats
./build/model_dump /path/data stats
./build/model_dump /path/data obj 0 out.txt
```

---

## Kredit

Created by **why01**
- WhatsApp: https://wa.me/6282128556103
- Saweria: https://saweria.co/why01

Unofficial port. The Incredible Hulk belongs to its respective owners.
