# Blueprint Aplikasi: Android Digital Awareness Logger (AI + Notion)

## 1. Ringkasan & Tujuan
Aplikasi Android pribadi (personal use, tidak untuk publikasi Play Store) yang secara otomatis melacak aktivitas penggunaan HP, menangkap konteks aktivitas pada aplikasi tertentu (**Brave Browser** & **YouTube**), lalu menggunakan **AI (Gemini API)** di akhir hari untuk mengelompokkan aktivitas, memberikan evaluasi jujur, dan menyimpannya ke dalam **Notion Database** yang terstruktur.

**Tujuan Utama:**
Membangun kesadaran diri (*self-awareness*) agar pengguna benar-benar menyadari pola kebiasaan buruk yang berulang—terutama *mindless scrolling*—melalui data yang konkret, konteks yang jelas, dan evaluasi harian yang jujur.

---

## 2. Tech Stack & Arsitektur
- **Platform:** Android Native (Min SDK 26 / Android 8.0+, Target SDK 34/35)
- **Bahasa & UI:** Kotlin + Jetpack Compose (Material 3)
- **Local Storage:** Room Database (SQLite) untuk menampung log mentah harian sebelum di-sync
- **Background Scheduler:** Android `WorkManager` (penjadwalan sync otomatis setiap malam)
- **System Tracking APIs:**
  - `UsageStatsManager` (durasi pemakaian, frekuensi buka aplikasi, dan distribusi waktu)
  - `AccessibilityService` (pembacaan konteks layar khusus aplikasi *whitelist*)
- **Networking:** Retrofit / OkHttp + Kotlinx Serialization
- **AI Engine:** Gemini API (`gemini-2.5-flash` dengan *Structured JSON Output*)
- **Database & Visualisasi:** Notion API (langsung dari HP, **tanpa backend server**)

```mermaid
flowchart TD
    A["UsageStatsManager<br/>(Semua App: Durasi & Frekuensi Buka)"] --> C["Room Database Lokal<br/>(Log Mentah Harian)"]
    B["AccessibilityService<br/>(Whitelist: Brave & YouTube)"] --> C
    C --> D["WorkManager / Manual Sync<br/>(Tiap Malam 23:55)"]
    D --> E["Gemini API<br/>(Kategorisasi & Evaluasi Jujur JSON)"]
    E --> F["Notion API"]
    F --> G["Notion DB 1: Daily Summary"]
    F --> H["Notion DB 2: Activity Log"]
```

---

## 3. Spesifikasi Pengumpulan Data (Tracking)

### A. `UsageStatsManager` (Semua Aplikasi)
Mengambil data penggunaan harian (`00:00` – waktu sync):
- Nama aplikasi & package name
- Total durasi penggunaan (menit)
- **Frekuensi buka aplikasi (*open count*)** — penting untuk mendeteksi refleks kambuh membuka aplikasi scrolling
- Distribusi waktu dominan: `Pagi (05–11)`, `Siang (11–15)`, `Sore (15–19)`, `Malam (19–05)`

### B. `AccessibilityService` (Khusus Whitelist — Privasi & Hemat Baterai)
Service **hanya** memproses event dari package berikut (aplikasi lain seperti WhatsApp, m-Banking, dll. **diabaikan total** isi layarnya):

1. **Brave Browser (`com.brave.browser`)**
   - Membaca node address bar (`com.brave.browser:id/url_bar`) untuk mengambil **domain/URL** (simpan domain + path singkat, bersihkan query parameter sensitif).
   - Mencatat estimasi durasi di setiap domain.
2. **YouTube (`com.google.android.youtube`)**
   - Mendeteksi apakah user sedang membuka **YouTube Shorts** (berdasarkan struktur/ID node player Shorts) → tandai langsung sebagai `YouTube Shorts`.
   - Jika video reguler: membaca **judul video** (dan nama channel jika tersedia) + durasi tonton.

> [!NOTE]
> Gunakan *throttling* (misal cek perubahan konten maksimal tiap 2–3 detik) dan hanya simpan log jika durasi di suatu halaman/video > 10 detik agar hemat baterai dan tidak penuh sampah data.

---

## 4. Sistem Kategori & Dampak
AI akan mengelompokkan semua aktivitas ke dalam kategori berikut berdasarkan **konteks**, bukan hanya nama aplikasi:

| Dampak | Kategori | Contoh Aktivitas |
| :--- | :--- | :--- |
| **Positif** | `Kerja` | Tools kerja, email kerja, dokumen, coding/riset kerja di Brave/YouTube |
| **Positif** | `Belajar` | Video tutorial di YouTube, dokumentasi teknis, artikel edukasi di Brave |
| **Positif** | `Produktif` | Catatan, manajemen tugas, baca berita/buku bermanfaat |
| **Netral** | `Komunikasi` | WhatsApp, Telepon, Telegram |
| **Netral** | `Utilitas` | Maps, Gojek/Grab, m-Banking, Settings, Kalkulator |
| **Netral** | `Hiburan Wajar` | Menonton 1 video panjang/podcast/film utuh di YouTube |
| **Negatif** | `Scrolling (Hal Buruk)` | Instagram, TikTok, YouTube Shorts, situs hiburan tanpa tujuan |

---

## 5. Integrasi AI (Gemini API)

Saat proses sync berjalan, aplikasi mengirim ringkasan data lokal hari itu ke Gemini API dengan instruksi:
1. Gabungkan dan kelompokkan aktivitas berdasarkan konteks (misal: YouTube tutorial + Brave StackOverflow → `Belajar`).
2. Pisahkan YouTube Shorts ke kategori `Scrolling (Hal Buruk)`.
3. Hitung ringkasan metrik harian dan buat **Evaluasi Jujur** yang langsung menyoroti kebiasaan buruk berulang, jam rawan, dan 1 saran konkret untuk besok.
4. Kembalikan **wajib dalam format JSON terstruktur**:

```json
{
  "date": "2026-12-08",
  "summary": {
    "total_minutes": 360,
    "positive_minutes": 90,
    "scrolling_minutes": 210,
    "scrolling_open_count": 34,
    "awareness_score": 4,
    "honest_evaluation": "Hari ini 3.5 jam habis untuk scrolling (IG & YT Shorts), dengan 34 kali refleks buka aplikasi. Puncak kambuh terjadi jam 21.00-23.30.",
    "tomorrow_action": "Letakkan HP di luar jangkauan kasur mulai jam 21.00."
  },
  "activities": [
    {
      "source": "Instagram",
      "category": "Scrolling (Hal Buruk)",
      "impact": "Negatif",
      "duration_minutes": 180,
      "open_count": 28,
      "dominant_time": "Malam",
      "content_detail": "Scrolling feed/reels"
    },
    {
      "source": "YouTube",
      "category": "Belajar",
      "impact": "Positif",
      "duration_minutes": 45,
      "open_count": 2,
      "dominant_time": "Pagi",
      "content_detail": "Nonton: Tutorial Kotlin Jetpack Compose"
    },
    {
      "source": "Brave",
      "category": "Kerja",
      "impact": "Positif",
      "duration_minutes": 45,
      "open_count": 5,
      "dominant_time": "Siang",
      "content_detail": "github.com (30m), developer.android.com (15m)"
    }
  ]
}
```

---

## 6. Skema Notion Database (2 Tabel Terhubung)

### Database 1: `Daily Summary` (1 Baris / Hari)
| Nama Property | Tipe Notion | Keterangan |
| :--- | :--- | :--- |
| `Date Title` | Title | Format: `2026-12-08` |
| `Tanggal` | Date | Tanggal log |
| `Total Jam` | Number | Total screen time (jam, 1 desimal) |
| `Positif (Jam)` | Number | Total Kerja + Belajar + Produktif |
| `Scrolling (Jam)` | Number | Total kategori `Scrolling (Hal Buruk)` |
| `Refleks Buka Scrolling` | Number | Total frekuensi buka app scrolling |
| `Skor Kesadaran` | Number | Skala 1–10 dari AI |
| `Evaluasi AI` | Rich Text | Evaluasi jujur pola harian |
| `Saran Besok` | Rich Text | 1 aksi konkret untuk besok |

### Database 2: `Activity Log` (Detail Aktivitas / Hari)
| Nama Property | Tipe Notion | Keterangan |
| :--- | :--- | :--- |
| `Aktivitas` | Title | Nama sumber/app (misal `YouTube - Belajar`, `Instagram`) |
| `Daily Summary` | Relation | Relasi ke baris tanggal di `Daily Summary` |
| `Tanggal` | Date | Tanggal aktivitas |
| `Kategori` | Select | `Kerja`, `Belajar`, `Produktif`, `Komunikasi`, `Utilitas`, `Hiburan Wajar`, `Scrolling (Hal Buruk)` |
| `Dampak` | Select | `Positif`, `Netral`, `Negatif` |
| `Durasi (Menit)` | Number | Durasi dalam menit |
| `Frekuensi Buka` | Number | Jumlah kali app dibuka |
| `Waktu Dominan` | Select | `Pagi`, `Siang`, `Sore`, `Malam` |
| `Detail Konten` | Rich Text | Judul video YouTube / daftar domain Brave |

---

## 7. Antarmuka Aplikasi (UI Minimalis)
Cukup 3 layar utama menggunakan Jetpack Compose:
1. **Dashboard Hari Ini:**
   - Banner status izin (*Usage Access*, *Accessibility Service*, *Disable Battery Optimization*).
   - Ringkasan mentah hari ini (total jam, top app, daftar domain Brave & video YouTube yang tertangkap).
   - Tombol **"Sync ke Notion Sekarang"** + status/timestamp sync terakhir.
2. **Riwayat Sync:**
   - Daftar tanggal yang sudah berhasil/gagal di-sync (bisa *retry* jika gagal karena tidak ada internet).
3. **Pengaturan:**
   - Input `Gemini API Key` (simpan di EncryptedSharedPreferences / DataStore).
   - Input `Notion Integration Token`, `Daily Summary Database ID`, dan `Activity Log Database ID`.
   - Atur jam auto-sync harian (default `23:55`).

---

## 8. Struktur Folder Proyek Android
```text
app/src/main/java/com/personal/awareness/
├── data/
│   ├── local/
│   │   ├── AppDatabase.kt
│   │   ├── ContextLogEntity.kt      # Log Brave & YouTube dari AccessibilityService
│   │   ├── SyncRecordEntity.kt      # Riwayat sync harian
│   │   └── LogDao.kt
│   ├── remote/
│   │   ├── GeminiApiService.kt      # Request & response structured JSON
│   │   ├── NotionApiService.kt      # Create pages di Daily Summary & Activity Log
│   │   └── dto/                     # Model JSON Gemini & Notion
│   └── preferences/
│       └── SettingsRepository.kt    # API keys & jadwal sync
├── service/
│   ├── ContextAccessibilityService.kt  # Parser Brave URL & YouTube Title/Shorts
│   └── UsageStatsCollector.kt          # Query UsageStatsManager + open count
├── worker/
│   └── DailySyncWorker.kt              # WorkManager: Kumpul data -> Gemini -> Notion
├── ui/
│   ├── DashboardScreen.kt
│   ├── HistoryScreen.kt
│   ├── SettingsScreen.kt
│   └── MainActivity.kt
└── AwarenessApp.kt
```

---

## 9. Roadmap Implementasi (Untuk Antigravity CLI)

- **Phase 1 — Foundation & Usage Tracker**
  - Inisialisasi proyek Android (Kotlin + Jetpack Compose + Room + WorkManager).
  - Buat halaman Pengaturan & pengecekan izin (*Usage Access* + *Accessibility* + *Battery Optimization*).
  - Implementasi `UsageStatsCollector` untuk membaca durasi, frekuensi buka, dan waktu dominan hari ini, lalu tampilkan di Dashboard.
- **Phase 2 — Context Capture (Brave & YouTube)**
  - Implementasi `ContextAccessibilityService` khusus `com.brave.browser` dan `com.google.android.youtube` (termasuk deteksi Shorts).
  - Simpan log konteks ke Room DB dengan *throttling* dan filter durasi minimal 10 detik.
  - Tampilkan preview log Brave & YouTube di Dashboard untuk verifikasi.
- **Phase 3 — AI Categorization & Evaluation (Gemini)**
  - Integrasi Gemini API dengan *system prompt* dan *JSON schema enforcement*.
  - Gabungkan data `UsageStatsCollector` + Room `ContextLogEntity` menjadi payload harian untuk diproses AI.
- **Phase 4 — Notion Sync & Automation**
  - Integrasi Notion API: buat baris di `Daily Summary` dulu, ambil `page_id`-nya, lalu buat baris-baris di `Activity Log` dengan `Relation` ke `page_id` tersebut.
  - Pasang `DailySyncWorker` (`PeriodicWorkRequest` harian jam 23:55) + tombol *Manual Sync* & mekanisme *retry* jika offline.

---

## 10. Checklist Persiapan Sebelum Coding
- [ ] Buat API Key gratis di **Google AI Studio** (Gemini API).
- [ ] Buat **Internal Integration** di Notion (`notion.so/my-integrations`) dan salin *Internal Integration Secret*.
- [ ] Buat 2 Database di Notion (`Daily Summary` & `Activity Log`) sesuai skema di Bagian 6.
- [ ] Hubungkan (*Connections → Add connection*) kedua database tersebut ke Internal Integration yang sudah dibuat, lalu salin masing-masing **Database ID**-nya.
