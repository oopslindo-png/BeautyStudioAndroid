# Beauty Studio Pro (Android / Jetpack Compose)

Proyek Android siap *build* di GitHub Actions menggunakan workflow `.github/workflows/build-apk.yml`.

## Fitur Utama
- **20 Filter Wajah & Kamera:** `Auto`, `Beauty Plus`, `Beauty Pro`, `Studio Glow`, `Porcelain`, `Peach Blush`, `Natural HD`, `Glow`, `Apple`, `Classic`, `Film`, `Timestamp`, `Rose Quartz`, `Soft Matte`, `Golden Hour`, `Clean Portrait`, `Fill Light`, `Low-Light`, `Velvet Skin`, `Dewy Glass`.
- **Deteksi & Segmentasi ML Kit:** Menggabungkan `face-detection` + `segmentation-selfie` + masker `YCbCr` + *edge-preserving mask*.
- **Swipe & Auto-Apply:** Geser kiri/kanan pada pratinjau untuk mengganti filter; filter aktif tetap dipertahankan setelah foto diambil dan ikut tersimpan ke `Pictures/BeautyStudio`.
- **Kontrol Intensitas:** Slider *Brightness*, *Saturation*, *Soft Skin*, dan *Filter Strength*.

## Cara Build di GitHub
1. *Push* atau *upload* isi repositori ini ke branch `main` atau `master`.
2. Buka tab **Actions** → workflow **Build Debug APK** (atau jalankan manual via `workflow_dispatch`).
3. Unduh artefak **`BeautyStudioPro-debug-apk`** setelah selesai.
