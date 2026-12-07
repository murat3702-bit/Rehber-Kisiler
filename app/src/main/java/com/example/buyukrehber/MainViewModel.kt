package com.example.buyukrehber

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.buyukrehber.data.AppSettings
import com.example.buyukrehber.data.CallEntry
import com.example.buyukrehber.data.CallLogRepository
import com.example.buyukrehber.data.CallPrefsRepository
import com.example.buyukrehber.data.Contact
import com.example.buyukrehber.data.ContactsRepository
import com.example.buyukrehber.data.FavoritesRepository
import com.example.buyukrehber.data.SettingsRepository
import com.example.buyukrehber.data.SystemBlocklist
import com.example.buyukrehber.data.normalizePhone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Engelleme sonucu: sistem listesine mi, yalnızca uygulama içi listeye mi yazıldı. */
enum class BlockResult { SYSTEM, APP, MIXED }

/** Silme sonucu: çağrı kaydından mı silindi, yalnızca uygulama listesinden mi kaldırıldı. */
enum class DeleteResult { SYSTEM, APP_ONLY }

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val settingsRepo = SettingsRepository(app)
    private val favoritesRepo = FavoritesRepository(app)
    private val callPrefs = CallPrefsRepository(app)

    private val _settings = MutableStateFlow<AppSettings?>(null)
    /** null = henüz diskten okunmadı. */
    val settings: StateFlow<AppSettings?> = _settings

    var contacts by mutableStateOf<List<Contact>>(emptyList())
        private set
    var contactsLoaded by mutableStateOf(false)
        private set

    var calls by mutableStateOf<List<CallEntry>>(emptyList())
        private set
    var callsLoaded by mutableStateOf(false)
        private set

    /** Engelli numaralar (normalize, son 10 hane): sistem listesi (okunabiliyorsa) + uygulama içi liste. */
    var blockedNumbers by mutableStateOf<Set<String>>(emptySet())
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

    init {
        loadBlocked()
        viewModelScope.launch {
            _settings.value = settingsRepo.settingsFlow.first()
            // Her değişiklik anında ekrana yansır, arka planda kalıcı olarak yazılır.
            _settings.filterNotNull().distinctUntilChanged().collectLatest {
                settingsRepo.save(it)
            }
        }
        viewModelScope.launch {
            val stored = favoritesRepo.favoritesFlow.first()
            favoritesRead = true
            if (stored != null) {
                favoriteIds = stored
                favoritesInitialized = true
            }
            seedFavoritesIfNeeded()
        }
    }

    fun setSettings(new: AppSettings) {
        _settings.value = new
    }

    /** Rehberi yeniden okur; önceki yükleme sürüyorsa iptal edip güncel veriyle yeniden başlar. */
    fun loadContacts() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            contacts = ContactsRepository.load(getApplication())
            contactsLoaded = true
            seedFavoritesIfNeeded()
        }
    }

    /** Arama geçmişini (READ_CALL_LOG izni varsa) yeniden okur. */
    fun loadCalls() {
        callsJob?.cancel()
        callsJob = viewModelScope.launch {
            val hidden = callPrefs.hiddenFlow.first()
            calls = CallLogRepository.load(getApplication()).filter { it.id !in hidden }
            callsLoaded = true
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Arama satırı menüsü: engelle / engeli kaldır / sil
    // ---------------------------------------------------------------------------------------------

    fun loadBlocked() {
        viewModelScope.launch {
            val system = withContext(Dispatchers.IO) { SystemBlocklist.loadAll(getApplication()) }
            blockedNumbers = callPrefs.blockedFlow.first() + system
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
            blockedNumbers = callPrefs.blockedFlow.first() + system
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
            loadCalls()
            onDone(result)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Favoriler
    // ---------------------------------------------------------------------------------------------

    /** İlk açılışta, sistem rehberinde yıldızlı olan kişileri A–Z sırasıyla favorilere bir kez aktarır. */
    private fun seedFavoritesIfNeeded() {
        if (!favoritesRead || favoritesInitialized || !contactsLoaded) return
        favoritesInitialized = true
        updateFavorites(contacts.filter { it.starred }.map { it.id })
    }

    private fun updateFavorites(ids: List<Long>) {
        val clean = ids.distinct()
        favoriteIds = clean
        favoritesInitialized = true
        viewModelScope.launch { favoritesRepo.save(clean) }
    }

    fun isFavorite(id: Long): Boolean = id in favoriteIds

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
}
