# Rehber

Kotlin + Jetpack Compose (Material 3), minSdk 33, tamamen çevrimdışı büyük fontlu rehber.

- Kişi adı / telefon numarası / arama kutusu: 16–32 sp (Ayarlar'dan). Butonlar, sekmeler ve menüler sabit standart boyuttadır.
- Kişiler sekmesi: kompakt başlık (24 sp), kişi sayısı, arama + ⋮ menüsü, avatarlar, A–Z şerit, mavi + butonu.
- Aramalar sekmesi: arama geçmişi (READ_CALL_LOG). Satıra uzun basınca Engelle / Rehbere ekle / Sil menüsü (WRITE_CALL_LOG yalnızca silmede istenir; sistem engeli/silme reddedilirse uygulama içi yedek kullanılır).
- Detay sayfası: Ara (CALL_PHONE → ACTION_CALL, yoksa ACTION_DIAL), Mesaj gönder, Düzenle, Numarayı kopyala.

## Derleme
- Android Studio: projeyi açın, Run.
- Komut satırı: `gradle wrapper --gradle-version 8.9` (bir kez) ardından `./gradlew assembleDebug`
- GitHub: push edin; `.github/workflows/android.yml` APK'yı derler ve "app-debug" artifact'i olarak yükler.

## Performans notları
- Rehber ve çağrı kaydı `Dispatchers.IO`'da okunur; gruplama, liste modeli ve arama/tuş takımı filtreleri `Dispatchers.Default`'ta üretilir.
- Veriler `MainViewModel`'de önbelleklenir (`contacts`, `contactsModel`, `calls`, `callGroups`); sekme değişince yeniden okunmaz. Rehber/çağrı kaydı yalnızca dışarıdan değişirse (ContentObserver, debounce) yenilenir. `MainActivity` açılışta (izinliyse) veriyi önceden hazırlar.
- Satır metinleri (tarih, özet, normalize arama alanları, T9) okuma/gruplama sırasında hazırlanır; modeller `@Immutable` olduğundan Compose değişmeyen satırları atlar.
- Avatarlar en fazla 256 px'e küçültülerek çözülür ve LruCache'te tutulur.

## Sürüm ve Hakkında
- Ayarlar > Uygulama > **Hakkında**: `Yapım Murat BOSTANCI ® 2026 Vers. x.xx` (x.xx = `BuildConfig.VERSION_NAME`).
- `app/build.gradle.kts` içindeki `versionCode` / `versionName` değerleri GitHub Actions'ta her çalıştırmada otomatik artırılır (1.13 → 1.14 …, `.99` sonrası bir üst ana sürüm), repoya `[skip ci]` commit'i olarak geri yazılır, ardından derleme bu yeni değerle yapılır.
