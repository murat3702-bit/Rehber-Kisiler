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

## Çağrı arayüzü (Gelen arama / Konuşma)
- `ui/CallScreens.kt`: uygulama içi tam ekran **Gelen arama** (HD rozeti, kişi fotoğrafı/adı/numarası, "Son arama", Cevapla / Reddet, Mesaj gönder) ve **Konuşma** (canlı süre sayacı, Çağrı ekle / Beklet / Bluetooth / Hoparlör / Sessiz / Klavye, kırmızı Kapat) ekranları.
- Ayarlar > Arama ekranları bölümünden önizlenir; Cevapla önizlemede konuşma ekranına geçirir. Kontroller durum tutar (aktifken yeşil vurgu + durum metni + Toast). Eylemler `try/catch` ile korunur.
- Not: bu ekranlar gerçek şebeke çağrısına bağlı değildir; gerçek çağrı için uygulamanın varsayılan telefon uygulaması olması ve `InCallService` kaydı gerekir.

## Varsayılan telefon uygulaması ve gerçek çağrılar (InCallService)
- `call/CallInService.kt`: `InCallService`; Telecom tüm gelen/giden çağrıları buraya bağlar (Manifest: `BIND_INCALL_SERVICE`, `IN_CALL_SERVICE_UI=true`).
- `call/CallManager.kt`: `Call` nesnelerini `CallUiState`'e çevirir. Cevapla `answer()`, Reddet `reject()`, Kapat `disconnect()`, Beklet `hold()/unhold()`, Sessiz `setMuted()`, Hoparlör/Bluetooth `setAudioRoute()`, Klavye `playDtmfTone()/stopDtmfTone()`. Rehberden isim/fotoğraf ve çağrı kaydından "Son arama" bilgisi arka planda (`Dispatchers.IO`) çözülür.
- `call/CallActivity.kt`: Callin.ui ekranı; `showWhenLocked` + `turnScreenOn`. Gelen çağrıda tam ekran bildirim (`CallNotifier`) ile açılır; bildirimde Cevapla/Reddet/Kapat düğmeleri vardır.
- `call/DialerRole.kt` + `MainActivity`: ilk açılışta ve Ayarlar > Telefon uygulaması satırıyla `RoleManager.ROLE_DIALER` istenir (rol yoksa `ACTION_CHANGE_DEFAULT_DIALER`). `DIAL` (tel: ve şemasız) ve `CALL_BUTTON` intent'leri tuş takımını numara yazılı açar.
- Önizleme ekranları (Ayarlar > Arama ekranları) gerçek çağrıdan bağımsız olarak çalışmaya devam eder.

## Çağrı cevaplama ve titreşim
- Ayarlar > Çağrı cevaplama: **Dokunarak** (varsayılan) veya **Kaydırarak** cevapla/reddet; seçim DataStore'da kalıcıdır. Kaydırmada düğme yukarı sürüklenir; eşik (96 dp) geçilince eylem çalışır, altında bırakılırsa başlangıca döner. Erişilebilirlik hizmetleri için kaydırmasız eşdeğer eylem de vardır.
- **Titreşim** anahtarı: görüşme cevaplandığında (tek kısa) ve bittiğinde (iki kısa) `VibratorManager` ile titreşir; o alınamazsa `Vibrator` hizmetine düşer (`try/catch` korumalı).
- **Aramalarda kişi resmini göster** (Ayarlar > Çağrı cevaplama, varsayılan açık): gelen arama ve konuşma ekranında rehberde kayıtlı resim 112 dp dairede, ekran çözünürlüğünde gösterilir. Resim yoksa veya ayar kapalıysa gelen aramada aynı boyutta kişi ikonu görünür; konuşma ekranında daire gösterilmez (klavye açıkken de gizlenir).
- Gelen arama düğmeleri: dolu yeşil (Cevapla) / kırmızı (Reddet) daire, ince yarı saydam gri halka ve beyaz, yuvarlak hatlı ahize (`AppIcons.IncomingAnswer` / `AppIcons.IncomingDecline`).

- Konuşma ekranı klavyesi: girilen dizinin sağında geri (sil) tuşu (uzun basış tümünü siler); sistem geri tuşu klavyeyi kapatır. Tuşlar 80×56 dp, rakamlar 28 sp.
