# Firebase Storage Setup

Error "object does not exist at location" menunjukkan Firebase Storage belum dikonfigurasi dengan benar.

## Langkah-langkah Setup Firebase Storage:

1. **Buka Firebase Console** (https://console.firebase.google.com)

2. **Pilih Project Anda** (travelupa)

3. **Aktifkan Firebase Storage:**
   - Klik menu "Storage" di sidebar kiri
   - Klik tombol "Get Started"
   - Pilih lokasi server (misalnya: asia-southeast1)
   - Klik "Done"

4. **Konfigurasi Storage Rules:**
   - Di halaman Storage, klik tab "Rules"
   - Ganti rules dengan:
   ```
   rules_version = '2';
   service firebase.storage {
     match /b/{bucket}/o {
       match /{allPaths=**} {
         allow read, write: if true;
       }
     }
   }
   ```
   - Klik "Publish"
   
   **Note:** Rules di atas mengizinkan semua akses (untuk development). 
   Untuk production, gunakan rules yang lebih aman:
   ```
   rules_version = '2';
   service firebase.storage {
     match /b/{bucket}/o {
       match /travel_images/{imageId} {
         allow read: if true;
         allow write: if request.auth != null;
       }
     }
   }
   ```

5. **Verifikasi google-services.json:**
   - Pastikan file `app/google-services.json` ada dan up-to-date
   - Download ulang dari Firebase Console jika perlu

6. **Sync Gradle:**
   - Sync project di Android Studio

7. **Test Aplikasi:**
   - Jalankan aplikasi dan coba upload gambar
