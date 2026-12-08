# Progress Implementasi — Android Digital Awareness Logger

**Repository:** `https://github.com/malikk02-code/screenawareness`  
**Tanggal Update:** 2026-12-09  
**Status:** Phase 1–4 Selesai (APK Debug Siap Install)

---

## Ringkasan Status Roadmap

| Phase | Lingkup | Status |
| :--- | :--- | :---: |
| **Phase 1** | Foundation, Room DB, Encrypted Settings, Permission Helper & `UsageStatsCollector` | ✅ Selesai |
| **Phase 2** | Context Capture (`ContextAccessibilityService`) khusus Brave & YouTube (+ deteksi Shorts) | ✅ Selesai |
| **Phase 3** | AI Categorization & Evaluation (`GeminiApiService` — `gemini-2.5-flash` Structured JSON) | ✅ Selesai |
| **Phase 4** | Notion Sync (`NotionApiService`), `DailySyncWorker` (WorkManager 23:55), Manual Sync & Retry | ✅ Selesai |

---

## Detail Implementasi per Phase

### Phase 1 — Foundation & Usage Tracker
- Inisialisasi proyek Android Native (**Gradle 9.3.1**, **AGP 9.0.1**, **Kotlin 2.2.10**, **KSP 2.3.6**, Min SDK 26, Target SDK 35).
- **Local Database (Room):** `AppDatabase`, `ContextLogEntity`, `SyncRecordEntity`, dan `LogDao`.
- **Encrypted Settings:** `SettingsRepository` menggunakan Jetpack DataStore + enkripsi **Android Keystore (AES-GCM)** untuk kredensial, dengan fallback default dari `local.properties` (`BuildConfig`, tidak di-commit ke Git).
- **Permission Helper:** Pengecekan & shortcut langsung ke pengaturan *Usage Access*, *Accessibility Service*, dan *Battery Optimization*.
- **Usage Tracker:** `UsageStatsCollector` memproses `UsageEvents` harian (`00:00` – sekarang) untuk menghitung durasi, *open count* (dengan debounce), dan waktu dominan (`Pagi`, `Siang`, `Sore`, `Malam`).
- **UI Jetpack Compose (Material 3):** 3 layar utama (`DashboardScreen`, `HistoryScreen`, `SettingsScreen`) dengan bottom navigation di `MainActivity`.

### Phase 2 — Context Capture (Brave & YouTube)
- **Parser Konteks (`ContextParsers`):**
  - **Brave (`com.brave.browser`):** Membaca `url_bar`, mengabaikan saat mengetik atau halaman internal (`brave://`, `chrome://`, `about:blank`), dan membersihkan query parameter & fragment sensitif (`domain + maks. 2 segmen path`).
  - **YouTube (`com.google.android.youtube`):** Mendeteksi **YouTube Shorts** lebih dulu dan menggabungkan sesi swipe berurutan menjadi satu sesi `YouTube Shorts`; untuk video reguler membaca judul video & nama channel hanya saat player video aktif.
- **Accessibility Service (`ContextAccessibilityService`):**
  - *Whitelist* ketat hanya Brave & YouTube (aplikasi lain diabaikan penuh).
  - *Throttling* 2,5 detik, filter durasi minimal **10 detik**, *foreground watchdog*, dan listener `ACTION_SCREEN_OFF`.
- **Dashboard Preview:** Ringkasan durasi Brave / YT Video / YT Shorts serta daftar log konteks harian.

### Phase 3 — AI Categorization & Evaluation (Gemini API)
- **Payload Builder (`DailyPayloadBuilder`):** Menggabungkan snapshot `UsageStatsCollector` dan agregasi `ContextLogEntity` (Brave domains, YouTube videos, YouTube Shorts).
- **Gemini Client (`GeminiApiService`):** Integrasi `gemini-2.5-flash` via OkHttp + Kotlinx Serialization dengan *system prompt* evaluasi jujur dan `responseSchema` ketat (enum 7 kategori, 3 dampak, 4 waktu dominan).
- **Preview Evaluasi AI:** Tombol *"Preview Evaluasi AI (Gemini)"* langsung di Dashboard.

### Phase 4 — Notion Sync & WorkManager Automation
- **Notion Database Setup:**
  - Database `Daily Summary` dan `Activity Log` (terhubung via `Relation`) sudah dibuat di Notion sesuai Bagian 6 blueprint dan sudah dihubungkan ke Developer Connection `Screen Awareness`.
- **Notion Client (`NotionApiService`):** Membuat baris di `Daily Summary`, mengambil `page_id`, lalu membuat baris-baris `Activity Log` berelasi ke `page_id` tersebut.
- **Automation & Retry (`DailySyncOrchestrator`, `DailySyncWorker`, `SyncScheduler`):**
  - Jadwal otomatis harian via `WorkManager` (`PeriodicWorkRequest`, default `23:55`, constraint jaringan, exponential backoff).
  - Tombol **Sync ke Notion Sekarang** di Dashboard, **Coba Sync Ulang** di Riwayat Sync, dan pembersihan otomatis log mentah lokal > 14 hari.

---

## Verifikasi & Artefak Build
- **Unit Tests (`.\gradlew.bat testDebugUnitTest`):** ✅ Lolos
  - `ContextParsersTest` (sanitasi URL Brave & filter halaman internal)
  - `DailyPayloadBuilderTest` (agregasi payload & decoding JSON schema Gemini)
  - `NotionApiServiceTest` (mapping properti Notion Daily Summary, Activity Log Relation, & kalkulasi delay jadwal harian)
- **Build Debug APK (`.\gradlew.bat assembleDebug`):** ✅ `BUILD SUCCESSFUL`
  - Lokasi APK: `app/build/outputs/apk/debug/app-debug.apk`

---

## Catatan Penggunaan di HP
1. Pindahkan dan install `app/build/outputs/apk/debug/app-debug.apk` ke HP Android.
2. Buka aplikasi → aktifkan 3 izin pada banner Dashboard (*Usage Access*, *Accessibility Service*, *Disable Battery Optimization*).
3. Kredensial default (Gemini API Key, Notion Token, dan kedua Database ID) sudah terisi otomatis dari konfigurasi lokal build; bisa dilihat/diubah kapan saja di tab **Pengaturan**.
4. Tes langsung dengan menekan **Sync ke Notion Sekarang** di Dashboard, lalu cek hasilnya di database `Daily Summary` & `Activity Log` di Notion.
