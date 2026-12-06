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
import com.example.buyukrehber.data.Contact
import com.example.buyukrehber.data.ContactsRepository
import com.example.buyukrehber.data.SettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val settingsRepo = SettingsRepository(app)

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

    var permissionAsked by mutableStateOf(false)
    var permanentlyDenied by mutableStateOf(false)

    private var loadJob: Job? = null
    private var callsJob: Job? = null

    init {
        viewModelScope.launch {
            _settings.value = settingsRepo.settingsFlow.first()
            // Her değişiklik anında ekrana yansır, arka planda kalıcı olarak yazılır.
            _settings.filterNotNull().distinctUntilChanged().collectLatest {
                settingsRepo.save(it)
            }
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
        }
    }

    /** Arama geçmişini (READ_CALL_LOG izni varsa) yeniden okur. */
    fun loadCalls() {
        callsJob?.cancel()
        callsJob = viewModelScope.launch {
            calls = CallLogRepository.load(getApplication())
            callsLoaded = true
        }
    }
}
