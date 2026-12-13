package com.mb.contact.app

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mb.contact.app.data.AppSettings
import com.mb.contact.app.data.CallEntry
import com.mb.contact.app.data.CallGroup
import com.mb.contact.app.data.CallLogRepository
import com.mb.contact.app.data.CallPrefsRepository
import com.mb.contact.app.data.ContactDetails
import com.mb.contact.app.data.ContactDetailsRepository
import com.mb.contact.app.data.Contact
import com.mb.contact.app.data.EmptyListModel
import com.mb.contact.app.data.ListModel
import com.mb.contact.app.data.buildContactsModel
import com.mb.contact.app.data.groupCalls
import com.mb.contact.app.data.ContactsDefaultPhone
import com.mb.contact.app.data.ContactsRepository
import com.mb.contact.app.data.DefaultPhoneOverrides
import com.mb.contact.app.data.withDefaultPhone
import com.mb.contact.app.data.FavoritesRepository
import com.mb.contact.app.data.SettingsRepository
import com.mb.contact.app.data.SystemBlocklist
import com.mb.contact.app.data.normalizePhone
import com.mb.contact.app.data.ContactStats
import com.mb.contact.app.data.ContactsViewOptions
import com.mb.contact.app.data.DuplicateGroup
import com.mb.contact.app.data.VcfPreview
import com.mb.contact.app.data.PhoneFormatHook
import com.mb.contact.app.data.PhoneFormatPreview
import com.mb.contact.app.data.applyPhoneFormat
import com.mb.contact.app.data.savePhoneTemplate
import com.mb.contact.app.data.scanPhoneFormat
import com.mb.contact.app.data.applyContactsView
import com.mb.contact.app.data.computeStats
import com.mb.contact.app.data.exportVcf
import com.mb.contact.app.data.findDuplicates
import com.mb.contact.app.data.importVcf
import com.mb.contact.app.data.mergeContacts
import com.mb.contact.app.data.readVcfPreview
import com.mb.contact.app.data.viewOptions
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Engelleme sonucu: sistem listesine mi, yalnızca uygulama içi listeye mi yazıldı. */
enum class BlockResult { SYSTEM, APP, MIXED }

/** Silme sonucu: çağrı kaydından mı silindi, yalnızca uygulama listesinden mi kaldırıldı. */
enum class DeleteResult { SYSTEM, APP_ONLY }

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val settingsRepo = SettingsRepository(app)
    private val favoritesRepo = FavoritesRepository(app)
    private val callPrefs = CallPrefsRepository(app)
    private val phoneOverrides = DefaultPhoneOverrides(app)
    private val defaultPhoneLock = Mutex()

    private val _settings = MutableStateFlow<AppSettings?>(null)
    /** null = henüz diskten okunmadı. */
    val settings: StateFlow<AppSettings?> = _settings

    // ---- Önbellek: veriler ViewModel'de tutulur; sekme/menü değişince yeniden okunmaz. ----

    /** Rehberdeki TÜM kişiler (numarasız olanlar dahil), ham adlarıyla. İstatistik / bakım için. */
    var allContacts by mutableStateOf<List<Contact>>(emptyList())
        private set
    /** Kişiler sekmesinde gösterilen liste: filtre, isim biçimi ve sıralama uygulanmış. */
    var contacts by mutableStateOf<List<Contact>>(emptyList())
        private set
    /** Görünüm listesinin yalnızca numarası olan kişileri (tuş takımı ve arama geçmişi eşleşmesi için). */
    var phoneContacts by mutableStateOf<List<Contact>>(emptyList())
        private set
    /** Rehber yenileme (Kişileri Yönetin → Rehberi yenile) sürüyor mu. */
    var refreshing by mutableStateOf(false)
        private set
    /** Rehber okundu VE liste modeli hazır (arka planda üretildi). */
    var contactsLoaded by mutableStateOf(false)
        private set
    /** Kişiler sekmesi için hazır liste modeli (başlık, favoriler, harf başlıkları, kişiler). */
    var contactsModel by mutableStateOf(EmptyListModel)
        private set

    var calls by mutableStateOf<List<CallEntry>>(emptyList())
        private set
    /** Çağrı kaydı okundu VE gruplama bitti. */
    var callsLoaded by mutableStateOf(false)
        private set
    /** Kişi/numara başına tekilleştirilmiş, satır metinleri hazır arama grupları. */
    var callGroups by mutableStateOf<List<CallGroup>>(emptyList())
        private set
    /** Tuş takımı "son aranan" için. */
    var lastDialed by mutableStateOf<String?>(null)
        private set

    // Kişi detayları (e-posta, adres...): kişiye ilk dokunulunca çekilir, sonra önbellekten gelir.
    private val detailsCache = HashMap<Long, ContactDetails>()

    /** Rehber yeniden okununca artar; açık detay sayfası bunu görünce bilgilerini tazeler. */
    var detailsVersion by mutableStateOf(0)
        private set

    private var contactsRead = false
    private var callsRead = false

    /** Engelli numaralar (normalize, son 10 hane): sistem listesi (okunabiliyorsa) + uygulama içi liste. */
    var blockedNumbers by mutableStateOf<Set<String>>(emptySet())
        private set
    /** Yalnızca uygulama içi (dahili) engelli numaralar. */
    var appBlockedNumbers by mutableStateOf<Set<String>>(emptySet())
        private set
    /** Okunabildiyse sistem engel listesi. */
    var systemBlockedNumbers by mutableStateOf<Set<String>>(emptySet())
        private set

    var permissionAsked by mutableStateOf(false)
    var permanentlyDenied by mutableStateOf(false)

    /** Favori kişi kimlikleri, kullanıcının sırasıyla (ilk eleman en üstte). */
    var favoriteIds by mutableStateOf<List<Long>>(emptyList())
        private set

    private var favoritesRead = false
    private var favoritesInitialized = false

    private var loadJob: Job? = null
    private var callsJob: Job? = null
    private var groupsJob: Job? = null
    private var modelJob: Job? = null
    private var contactsReloadJob: Job? = null
    private var detailsJob: Job? = null
    private var callsReloadJob: Job? = null

    // Rehber / çağrı kaydı dışarıdan değişirse (yalnızca o zaman) kısa bir gecikmeyle yeniden okunur.
    private val mainHandler = Handler(Looper.getMainLooper())
    private val contactsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            if (contactsRead) scheduleContactsReload()
        }
    }
    private val callsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            if (callsRead) scheduleCallsReload()
        }
    }

    init {
        loadBlocked()
        try {
            val resolver = app.contentResolver
            resolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, contactsObserver)
            resolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, callsObserver)
        } catch (e: Exception) {
            // gözlemci kaydedilemezse veri yine açılışta/ihtiyaçta okunur
        }
        viewModelScope.launch {
            _settings.value = settingsRepo.settingsFlow.first()
            // Rehber ayarlardan önce okunduysa görünüm kayıtlı ayarlarla yeniden üretilir.
            refreshView()
            // Her değişiklik anında ekrana yansır, arka planda kalıcı olarak yazılır.
            _settings.filterNotNull().distinctUntilChanged().collectLatest {
                com.mb.contact.app.call.CallVibrator.dialEnabled = it.vibrateOnDial
                settingsRepo.save(it)
            }
        }
        viewModelScope.launch {
            val stored = favoritesRepo.favoritesFlow.first()
            favoritesRead = true
            if (stored != null) {
                favoriteIds = stored
                favoritesInitialized = true
                refreshContactsModel()
            }
            seedFavoritesIfNeeded()
        }
    }

    fun setSettings(new: AppSettings) {
        val old = _settings.value
        _settings.value = new.clamped()
        if (old != null && old.language != new.language) AppLanguage.apply(getApplication(), new.language)
        // Filtre / isim biçimi / sıralama değiştiyse liste anında (arka planda) yeniden üretilir.
        if (old == null || old.viewOptions() != new.viewOptions()) refreshView()
    }

    private fun currentViewOptions(): ContactsViewOptions =
        (_settings.value ?: AppSettings()).viewOptions()

    private var viewJob: Job? = null

    /** Ham listeden görünüm listesini Default dispatcher'da üretir; ardından liste modeli ve arama grupları. */
    private fun refreshView(onDone: (() -> Unit)? = null) {
        if (!contactsRead) return
        viewJob?.cancel()
        val all = allContacts
        val options = currentViewOptions()
        viewJob = viewModelScope.launch {
            val (shown, withPhone) = withContext(Dispatchers.Default) {
                val v = applyContactsView(all, options)
                v to (if (options.onlyWithPhone) v else v.filter { it.hasPhone })
            }
            contacts = shown
            phoneContacts = withPhone
            refreshContactsModel()
            refreshGroups()
            onDone?.invoke()
        }
    }

    override fun onCleared() {
        try {
            val resolver = getApplication<Application>().contentResolver
            resolver.unregisterContentObserver(contactsObserver)
            resolver.unregisterContentObserver(callsObserver)
        } catch (e: Exception) {
            // yoksay
        }
        super.onCleared()
    }

    private fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(getApplication(), permission) == PackageManager.PERMISSION_GRANTED

    /** Uygulama açılırken, ekranlar çizilmeden önce izinliyse veriyi arka planda hazırlar. */
    fun warmUp() {
        if (granted(Manifest.permission.READ_CONTACTS)) ensureContacts()
        if (granted(Manifest.permission.READ_CALL_LOG)) ensureCalls()
    }

    /** Önbellekteki kişi detayı (varsa anında); yoksa null. */
    fun cachedDetails(id: Long): ContactDetails? = detailsCache[id]

    /** Kişi detaylarını (arka planda) okur ve önbelleğe alır. */
    suspend fun loadDetails(id: Long): ContactDetails {
        detailsCache[id]?.let { return it }
        val details = ContactDetailsRepository.load(getApplication(), id)
        detailsCache[id] = details
        return details
    }

    /**
     * Kişinin varsayılan numarasını uygulama içinde ANINDA değiştirir (liste, arama, detay hemen
     * güncellenir). Rehbere yazma ayrı yapılır: [syncDefaultPhone]. Seçim, rehbere yazılana kadar
     * (yazılamazsa kalıcı olarak) uygulama içi kayıtta tutulur.
     */
    fun setDefaultPhone(contactId: Long, number: String) {
        val key = normalizePhone(number)
        if (key.isEmpty()) return
        phoneOverrides.put(contactId, key)
        val updated = allContacts.map { if (it.id == contactId) it.withDefaultPhone(key) else it }
        allContacts = updated
        // Açık kişi kartı ilk karede güncellensin: görünüm listeleri hemen yamalanır, ardından
        // tam yeniden üretim (liste modeli, arama grupları) arka planda yapılır.
        contacts = contacts.map { if (it.id == contactId) it.withDefaultPhone(key) else it }
        phoneContacts = phoneContacts.map { if (it.id == contactId) it.withDefaultPhone(key) else it }
        com.mb.contact.app.data.PhoneDisplay.setContacts(updated)
        refreshView()
    }

    /**
     * Varsayılan numarayı Android rehberine (IS_SUPER_PRIMARY / IS_PRIMARY) yazar. Başarılıysa
     * uygulama içi yedek kayıt silinir; değilse (izin yok, salt okunur hesap) seçim yalnızca
     * uygulama içinde kalır. [onDone] ana iş parçacığında, rehbere yazılıp yazılamadığıyla çağrılır.
     */
    fun syncDefaultPhone(contactId: Long, number: String, onDone: (Boolean) -> Unit) {
        val key = normalizePhone(number)
        viewModelScope.launch {
            val ok = defaultPhoneLock.withLock {
                withContext(Dispatchers.IO) { ContactsDefaultPhone.write(getApplication(), contactId, number) }
            }
            if (ok) phoneOverrides.remove(contactId, key)
            onDone(ok)
        }
    }

    /** Düzenleyiciden varsayılan numara rehbere yazıldı: eski uygulama içi seçim artık geçersizdir. */
    fun clearDefaultPhoneOverride(contactId: Long) {
        phoneOverrides.clear(contactId)
    }

    /** Rehber hiç okunmadıysa (ve okuma sürmüyorsa) okur; aksi halde önbellek kullanılır. */
    fun ensureContacts() {
        if (!contactsRead && loadJob?.isActive != true) loadContacts()
    }

    fun ensureCalls() {
        if (!callsRead && callsJob?.isActive != true) loadCalls()
    }

    /** Rehberi yeniden okur; liste (ve kart sürümü) güncellenene kadar bekler (en çok 5 sn). */
    suspend fun reloadContactsAndWait() {
        contactsReloadJob?.cancel()
        loadContacts()
        withTimeoutOrNull(5_000) {
            // Araya başka bir yenileme girerse sonuncusu beklenir.
            var job: Job?
            do {
                job = loadJob
                job?.join()
            } while (job !== loadJob)
            modelJob?.join()
        }
    }

    private fun scheduleContactsReload() {
        contactsReloadJob?.cancel()
        contactsReloadJob = viewModelScope.launch {
            delay(600)
            autoFormatRecent()
            loadContacts()
        }
    }

    /**
     * Uygulamadan yeni kişi eklendikten / kişi düzenlendikten sonra (yalnızca o sırada güncellenen
     * kişilerin) numaralarını ortak biçime çevirir. Yazma izni yoksa sessizce atlanır.
     */
    private suspend fun autoFormatRecent() {
        val since = PhoneFormatHook.since() ?: return
        if (!granted(Manifest.permission.READ_CONTACTS) || !granted(Manifest.permission.WRITE_CONTACTS)) return
        try {
            val preview = scanPhoneFormat(getApplication(), since)
            if (preview.changes.isNotEmpty()) applyPhoneFormat(getApplication(), preview.changes) { _, _ -> }
        } catch (e: Exception) {
            // otomatik biçimlendirme başarısız olursa kayıt olduğu gibi kalır
        }
    }

    private fun scheduleCallsReload() {
        callsReloadJob?.cancel()
        callsReloadJob = viewModelScope.launch {
            delay(500)
            loadCalls()
        }
    }

    /** Rehberi arka planda yeniden okur; önceki yükleme sürüyorsa iptal edip güncel veriyle yeniden başlar. */
    fun loadContacts() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val raw = ContactsRepository.load(getApplication())
            // Rehbere yazılamayan varsayılan numara seçimleri uygulama içinde korunur.
            val loaded = withContext(Dispatchers.Default) { phoneOverrides.applyTo(raw) }
            val options = currentViewOptions()
            val (shown, withPhone) = withContext(Dispatchers.Default) {
                val v = applyContactsView(loaded, options)
                v to (if (options.onlyWithPhone) v else v.filter { it.hasPhone })
            }
            allContacts = loaded
            com.mb.contact.app.data.PhoneDisplay.setContacts(loaded)
            contacts = shown
            phoneContacts = withPhone
            detailsCache.clear()
            detailsVersion++
            contactsRead = true
            refreshContactsModel()
            refreshGroups()
            seedFavoritesIfNeeded()
            preloadDetails()
        }
    }

    /** "Rehberi yenile": rehberi ve engel listesini arka planda baştan okur; bitince [onDone]. */
    fun refreshContacts(onDone: () -> Unit) {
        if (refreshing) return
        refreshing = true
        loadBlocked()
        loadContacts()
        val job = loadJob
        viewModelScope.launch {
            job?.join()
            modelJob?.join()
            refreshing = false
            onDone()
        }
    }

    /**
     * Liste ekrana geldikten sonra, tüm kişilerin e-posta / adres / özel gün / şirket / not /
     * WhatsApp bilgilerini TEK sorguyla arka planda (IO) okuyup önbelleğe koyar. Böylece kişi kartı
     * (ve WhatsApp bölümünün görünürlüğü) ek sorgu beklemeden ilk karede hazır gelir.
     */
    private fun preloadDetails() {
        detailsJob?.cancel()
        val ids = contacts.map { it.id }
        if (ids.isEmpty()) return
        detailsJob = viewModelScope.launch {
            // İlk çizim ve kaydırma önceliklidir: toplu okuma kısa bir an sonra başlar.
            delay(300)
            val all = ContactDetailsRepository.loadAll(getApplication(), ids)
            // Bu arada tek tek açılıp okunmuş kişiler korunur (ikisi de aynı veriyi içerir).
            for ((id, d) in all) if (!detailsCache.containsKey(id)) detailsCache[id] = d
        }
    }

    /** Arama geçmişini (READ_CALL_LOG izni varsa) arka planda yeniden okur. */
    fun loadCalls() {
        callsJob?.cancel()
        callsJob = viewModelScope.launch {
            val hidden = callPrefs.hiddenFlow.first()
            val loaded = withContext(Dispatchers.Default) {
                CallLogRepository.load(getApplication()).filter { it.id !in hidden }
            }
            calls = loaded
            callsRead = true
            refreshGroups()
        }
    }

    /** Kişiler listesi modelini Default dispatcher'da üretir; en son istek kazanır. */
    private fun refreshContactsModel() {
        modelJob?.cancel()
        val list = contacts
        val favs = favoriteIds
        modelJob = viewModelScope.launch {
            val model: ListModel = withContext(Dispatchers.Default) { buildContactsModel(list, favs) }
            contactsModel = model
            if (contactsRead) contactsLoaded = true
        }
    }

    /** Arama gruplarını (tekilleştirme + satır metinleri) Default dispatcher'da üretir; en son istek kazanır. */
    private fun refreshGroups() {
        groupsJob?.cancel()
        val c = calls
        val ct = phoneContacts
        groupsJob = viewModelScope.launch {
            val groups = withContext(Dispatchers.Default) { groupCalls(c, ct) }
            callGroups = groups
            lastDialed = c.firstOrNull { it.type == CallLog.Calls.OUTGOING_TYPE }?.number
            if (callsRead) callsLoaded = true
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Arama satırı menüsü: engelle / engeli kaldır / sil
    // ---------------------------------------------------------------------------------------------

    fun loadBlocked() {
        viewModelScope.launch {
            val system = withContext(Dispatchers.IO) { SystemBlocklist.loadAll(getApplication()) }
            val app = callPrefs.blockedFlow.first()
            appBlockedNumbers = app
            systemBlockedNumbers = system
            blockedNumbers = app + system
        }
    }

    fun isBlocked(number: String): Boolean = normalizePhone(number) in blockedNumbers

    /** Numaraları sistem engel listesine ekler; yazılamayanlar uygulama içi listeye kaydedilir. */
    fun blockNumbers(numbers: List<String>, onDone: (BlockResult) -> Unit) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val inApp = ArrayList<String>()
            var systemCount = 0
            for (n in numbers.distinctBy { normalizePhone(it) }) {
                val ok = withContext(Dispatchers.IO) { SystemBlocklist.block(app, n) }
                if (ok) systemCount++ else inApp += n
            }
            callPrefs.addBlocked(inApp)
            loadBlocked()
            onDone(
                when {
                    inApp.isEmpty() -> BlockResult.SYSTEM
                    systemCount == 0 -> BlockResult.APP
                    else -> BlockResult.MIXED
                }
            )
        }
    }

    /** Engeli kaldırır. Hâlâ engelli kalan (sistemden kaldırılamayan) numara varsa true döner. */
    fun unblockNumbers(numbers: List<String>, onDone: (stillBlocked: Boolean) -> Unit) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            withContext(Dispatchers.IO) { numbers.forEach { SystemBlocklist.unblock(app, it) } }
            callPrefs.removeBlocked(numbers)
            val system = withContext(Dispatchers.IO) { SystemBlocklist.loadAll(app) }
            val inApp = callPrefs.blockedFlow.first()
            appBlockedNumbers = inApp
            systemBlockedNumbers = system
            blockedNumbers = inApp + system
            onDone(numbers.any { isBlocked(it) })
        }
    }

    /**
     * Verilen arama kayıtlarını siler ve listeyi anında günceller. [hideOnly] true ise (izin yok)
     * çağrı kaydına dokunulmaz; kayıtlar yalnızca uygulama listesinden kaldırılır. Sistem silemezse
     * de aynı yedek uygulanır.
     */
    fun deleteCalls(entries: List<CallEntry>, hideOnly: Boolean, onDone: (DeleteResult) -> Unit) {
        viewModelScope.launch {
            val ids = entries.map { it.id }.toSet()
            val numbers = entries.map { it.number }
            val removed = if (hideOnly) -1 else CallLogRepository.delete(getApplication(), ids, numbers)
            val result = if (removed >= ids.size) {
                DeleteResult.SYSTEM
            } else {
                callPrefs.addHidden(ids)
                DeleteResult.APP_ONLY
            }
            // Liste ve üstteki sayaç anında güncellensin, ardından kayıt defteri yeniden okunur.
            calls = calls.filter { it.id !in ids }
            refreshGroups()
            loadCalls()
            onDone(result)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Favoriler
    // ---------------------------------------------------------------------------------------------

    /** İlk açılışta, sistem rehberinde yıldızlı olan kişileri A–Z sırasıyla favorilere bir kez aktarır. */
    private fun seedFavoritesIfNeeded() {
        if (!favoritesRead || favoritesInitialized || !contactsRead) return
        favoritesInitialized = true
        updateFavorites(contacts.filter { it.starred }.map { it.id })
    }

    private fun updateFavorites(ids: List<Long>) {
        val clean = ids.distinct()
        favoriteIds = clean
        favoritesInitialized = true
        refreshContactsModel()
        viewModelScope.launch { favoritesRepo.save(clean) }
    }

    fun isFavorite(id: Long): Boolean = id in favoriteIds

    /** Kişinin CONTACT_ID'si yeniden birleşme yüzünden değiştiyse favori kaydı yeni kimliğe taşınır. */
    fun migrateContactId(oldId: Long, newId: Long) {
        if (oldId == newId || oldId !in favoriteIds || newId in favoriteIds) return
        updateFavorites(favoriteIds.map { if (it == oldId) newId else it })
    }

    /** Favori durumunu değiştirir; yeni favori listenin en altına eklenir. Yeni durumu döndürür. */
    fun toggleFavorite(id: Long): Boolean {
        val nowFavorite = id !in favoriteIds
        updateFavorites(if (nowFavorite) favoriteIds + id else favoriteIds - id)
        return nowFavorite
    }

    /**
     * Favoriyi [delta] kadar yukarı (-) / aşağı (+) taşır. Rehberden silinmiş (görünmeyen) kayıtlar
     * sıralamayı bozmasın diye yalnızca görünen favoriler arasında taşınır.
     */
    fun moveFavorite(id: Long, delta: Int) {
        val existing = contacts.map { it.id }.toHashSet()
        val visible = favoriteIds.filter { it in existing }.toMutableList()
        val hidden = favoriteIds.filter { it !in existing }
        val from = visible.indexOf(id)
        if (from < 0) return
        val to = (from + delta).coerceIn(0, visible.size - 1)
        if (to == from) return
        visible.add(to, visible.removeAt(from))
        updateFavorites(visible + hidden)
    }

    /**
     * Sürükle-bırak sonrası favorilerin yeni sırası ([visibleOrder]: görünen favoriler, yukarıdan aşağı).
     * Rehberden silinmiş (görünmeyen) kayıtlar sona taşınarak korunur. Değişiklik yoksa yazılmaz.
     */
    fun reorderFavorites(visibleOrder: List<Long>) {
        val existing = contacts.map { it.id }.toHashSet()
        val current = favoriteIds.filter { it in existing }
        val clean = visibleOrder.distinct().filter { it in existing }
        if (clean.size != current.size || clean == current) return
        val hidden = favoriteIds.filter { it !in existing }
        updateFavorites(clean + hidden)
    }

    fun moveFavoriteToTop(id: Long) {
        val existing = contacts.map { it.id }.toHashSet()
        val index = favoriteIds.filter { it in existing }.indexOf(id)
        if (index > 0) moveFavorite(id, -index)
    }

    /** Favorileri yeniden alfabetik (A–Z) sıraya getirir. */
    fun resetFavoritesAlphabetical() {
        val favSet = favoriteIds.toHashSet()
        val existing = contacts.map { it.id }.toHashSet()
        // contacts zaten Türkçe A–Z sıralı gelir.
        val sorted = contacts.filter { it.id in favSet }.map { it.id }
        val hidden = favoriteIds.filter { it !in existing }
        updateFavorites(sorted + hidden)
    }

    // ---------------------------------------------------------------------------------------------
    // Kişileri Yönetin: istatistik, tekrarlananlar, .vcf aktarma
    // ---------------------------------------------------------------------------------------------

    fun stats(): ContactStats = computeStats(allContacts, favoriteIds, appBlockedNumbers)

    /** Arka planda (Default) tekrarlanan kişi gruplarını bulur. */
    suspend fun findDuplicateGroups(): List<DuplicateGroup> {
        val all = allContacts
        return withContext(Dispatchers.Default) { findDuplicates(all) }
    }

    /** Kişileri güvenli şekilde (veri silmeden) bağlar ve rehberi yeniden okur. */
    fun mergeGroup(ids: List<Long>, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = mergeContacts(getApplication(), ids)
            if (ok) {
                loadContacts()
                loadJob?.join()
                modelJob?.join()
            }
            onDone(ok)
        }
    }

    /** İşlem sürerken gösterilen ilerleme (null = işlem yok). */
    var transferProgress by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    var transferLabel by mutableStateOf("")
        private set
    private var transferJob: Job? = null

    val transferBusy: Boolean get() = transferJob?.isActive == true

    fun exportContacts(target: Uri, onDone: (Result<Int>) -> Unit) {
        if (transferBusy) return
        val list = allContacts
        transferLabel = str(R.string.exporting)
        transferProgress = 0 to list.size
        transferJob = viewModelScope.launch {
            val result = runCatching {
                exportVcf(getApplication(), list, target) { d, t ->
                    viewModelScope.launch { transferProgress = d to t }
                }
            }
            transferProgress = null
            onDone(result)
        }
    }

    fun previewImport(source: Uri, onDone: (Result<VcfPreview>) -> Unit) {
        if (transferBusy) return
        transferLabel = str(R.string.reading_file)
        transferProgress = 0 to 0
        val existing = allContacts
        transferJob = viewModelScope.launch {
            val result = runCatching { readVcfPreview(getApplication(), source, existing) }
            transferProgress = null
            onDone(result)
        }
    }

    fun runImport(preview: VcfPreview, skipExisting: Boolean, onDone: (Result<Int>) -> Unit) {
        if (transferBusy) return
        val entries = if (skipExisting) {
            preview.entries.filterIndexed { i, _ -> i !in preview.existingIndexes }
        } else preview.entries
        transferLabel = str(R.string.importing)
        transferProgress = 0 to entries.size
        transferJob = viewModelScope.launch {
            val result = runCatching {
                importVcf(getApplication(), entries) { d, t ->
                    viewModelScope.launch { transferProgress = d to t }
                }
            }
            transferProgress = null
            if (result.getOrDefault(0) > 0) loadContacts()
            onDone(result)
        }
    }

    /** Rehberdeki numaraları tarar; biçimi değişecekleri [onDone] ile döndürür (IO). */
    fun previewPhoneFormat(template: String, onDone: (Result<PhoneFormatPreview>) -> Unit) {
        if (transferBusy) return
        transferLabel = str(R.string.scanning_numbers)
        transferProgress = 0 to 0
        transferJob = viewModelScope.launch {
            val result = runCatching { scanPhoneFormat(getApplication(), template = template) }
            transferProgress = null
            onDone(result)
        }
    }

    /** Önizlenen numara biçimlerini rehbere yazar, rehber listesini yeniler. */
    fun runPhoneFormat(preview: PhoneFormatPreview, onDone: (Result<Int>) -> Unit) {
        if (transferBusy) return
        transferLabel = str(R.string.formatting_numbers)
        transferProgress = 0 to preview.changes.size
        // Sonradan eklenen/düzenlenen kişiler de aynı biçimi kullansın.
        savePhoneTemplate(getApplication(), preview.template)
        transferJob = viewModelScope.launch {
            val result = runCatching {
                applyPhoneFormat(getApplication(), preview.changes) { d, t ->
                    viewModelScope.launch { transferProgress = d to t }
                }
            }
            transferProgress = null
            if (result.getOrDefault(0) > 0) {
                loadContacts()
                loadJob?.join()
                modelJob?.join()
            }
            onDone(result)
        }
    }

    /** Numarayı dahili (uygulama içi) engel listesine ekler. */
    fun addAppBlocked(number: String) {
        viewModelScope.launch {
            callPrefs.addBlocked(listOf(number))
            loadBlocked()
        }
    }
}
