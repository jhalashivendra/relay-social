package com.teamrelay.android

import android.app.Application
import androidx.compose.runtime.*
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class Page {
    Home, Explore, Clips, Profile, Create, Chat, Messages, View, Stories, Detail, Search,
    EditProfile, Settings, People, Activity
}

data class Route(val page: Page, val id: String = "", val extra: String = "", val key: Int = 0)
enum class Panel { Comments, More, Report, Edit, Delete, Share, Liked, Block, Reset, Logout }
data class Overlay(val panel: Panel, val id: String)

class RelayModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    private val gate = Mutex()
    private val prefs = app.getSharedPreferences("seen", 0)
    val client get() = store.http
    val events = Channel<String>(Channel.BUFFERED)
    var state by mutableStateOf<SocialState?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var busy by mutableStateOf(false)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var authEmail by mutableStateOf("")
        private set
    var authError by mutableStateOf("")
        private set
    var canResume by mutableStateOf(false)
        private set
    var disconnected by mutableStateOf(false)
        private set
    var now by mutableLongStateOf(System.currentTimeMillis())
    var overlay by mutableStateOf<Overlay?>(null)
    var tab by mutableStateOf(Page.Home)
        private set
    private var sequence = 10
    var stack by mutableStateOf(emptyList<Route>())
        private set
    var homeJump by mutableIntStateOf(0)
        private set
    var seen by mutableStateOf(setOf<String>())
        private set
    var activityRead by mutableStateOf(setOf<String>())
        private set

    val route get() = stack.lastOrNull() ?: Route(tab, key = tab.ordinal)
    fun go(page: Page, id: String = "", extra: String = "") {
        overlay = null
        stack = stack + Route(page, id, extra, sequence++)
    }
    fun back() {
        if (overlay != null) overlay = null
        else if (stack.isNotEmpty()) stack = stack.dropLast(1)
        else select(Page.Home)
    }
    fun select(page: Page) {
        if (page == Page.Home) homeJump++
        tab = page
        stack = emptyList()
        overlay = null
    }
    fun show(panel: Panel, id: String = "") { overlay = Overlay(panel, id) }
    fun profile(id: String) = go(Page.Profile, id)
    fun open(p: Post) = when (p.kind) {
        "clip" -> go(Page.Clips, p.id)
        "story" -> go(Page.Stories, p.id)
        else -> go(Page.Detail, p.id)
    }
    fun notify(text: String) { events.trySend(text) }
    fun like(p: Post) = act(Action("like", p.id, on = state?.me !in p.likes))
    fun save(p: Post) = act(Action("save", p.id, on = p.id !in state!!.saved))
    fun follow(id: String) = act(Action("follow", id, on = id !in state!!.self.following))

    private fun accept(data: SocialState) {
        if (state?.me != data.me) {
            seen = prefs.getStringSet("stories-${data.me}", emptySet()).orEmpty().toSet()
            activityRead = prefs.getStringSet("activity-${data.me}", emptySet()).orEmpty().toSet()
        }
        canResume = false
        state = data
        now = System.currentTimeMillis()
        disconnected = false
    }
    fun markSeen(id: String) {
        seen = seen.intersect(state?.stories()?.map { it.id }.orEmpty().toSet()) + id
        prefs.edit { putStringSet("stories-${state?.me}", seen) }
    }
    fun markRead(ids: Set<String>) {
        activityRead = ids
        prefs.edit { putStringSet("activity-${state?.me}", ids) }
    }
    private fun signedOut() {
        canResume = false
        state = null
        authEmail = ""
        authError = ""
        disconnected = false
        select(Page.Home)
    }
    private fun work(lockUi: Boolean = false, action: suspend () -> Unit) {
        if (lockUi && busy) return
        if (lockUi) busy = true
        viewModelScope.launch {
            try {
                gate.withLock { action() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is RelayError && e.expired) signedOut()
                val message = (e as? RelayError)?.reason ?: if (isDemo) "Couldn’t save changes on this device."
                    else "Couldn’t complete the request. Check your connection and try again."
                if (state == null) authError = message else notify(message)
            } finally {
                if (lockUi) busy = false
                loading = false
            }
        }
    }
    init { start() }
    fun start() = work(true) {
        if (withContext(Dispatchers.IO) { store.resume() }) {
            canResume = !isDemo
            loadSession()
        }
    }
    private suspend fun loadSession() {
        val data = withContext(Dispatchers.IO) { store.fetch() }
        accept(data)
        if (!isDemo && data.self.city.isBlank() && data.self.zone == "UTC") go(Page.EditProfile)
    }
    fun changeEmail() { authEmail = ""; authError = "" }
    fun request(email: String) = work(true) {
        authError = ""
        withContext(Dispatchers.IO) { store.requestCode(email) }
        if (email == authEmail) notify("A new code was requested.")
        authEmail = email
    }
    fun verify(code: String) = work(true) {
        authError = ""
        withContext(Dispatchers.IO) { store.verify(authEmail, code) }
        canResume = true
        loadSession()
    }
    fun logout() = work(true) {
        val ok = withContext(Dispatchers.IO) { runCatching { store.logout() }.isSuccess }
        signedOut()
        if (!ok) authError = "Signed out locally. The server session could not be revoked."
    }
    fun resetDemo() = work(true) {
        val data = withContext(Dispatchers.IO) {
            store.resetDemo()
            listOf("post","story","clip").forEach { clearDraft(getApplication(), it) }
            store.fetch()
        }
        prefs.edit { clear() }
        seen = emptySet()
        activityRead = emptySet()
        accept(data)
        select(Page.Home)
    }

    fun refresh(manual: Boolean = false) {
        if (state == null || gate.isLocked) return
        work {
            if (state == null) return@work
            refreshing = manual
            try {
                accept(withContext(Dispatchers.IO) { store.fetch() })
            } catch (e: Exception) {
                if ((e is RelayError && e.expired) || e is CancellationException) throw e
                disconnected = true
                if (manual) throw e
            } finally { refreshing = false }
        }
    }

    fun act(action: Action, lock: Boolean = false, done: () -> Unit = {}) = work(lock) {
        if (state == null) return@work
        withContext(Dispatchers.IO) { store.mutate(action) }
        // A committed write must never be resubmitted if the separate refresh fails.
        try {
            accept(withContext(Dispatchers.IO) { store.fetch() })
        } catch (e: Exception) {
            if ((e is RelayError && e.expired) || e is CancellationException) throw e
            disconnected = true
            notify("Saved. Waiting for the feed to refresh.")
        }
        done()
    }
}
