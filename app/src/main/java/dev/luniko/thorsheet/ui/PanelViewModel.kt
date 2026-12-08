package dev.luniko.thorsheet.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.luniko.thorsheet.ScreenBus
import dev.luniko.thorsheet.ThorSheetApp
import dev.luniko.thorsheet.auth.NotSignedInException
import dev.luniko.thorsheet.data.CharacterSummary
import dev.luniko.thorsheet.data.LoadedCharacter
import dev.luniko.thorsheet.data.PcEdit
import dev.luniko.thorsheet.data.PcYaml
import dev.luniko.thorsheet.data.Sheet
import dev.luniko.thorsheet.dice.Advantage
import dev.luniko.thorsheet.dice.Dice
import dev.luniko.thorsheet.dice.Roll
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PanelState(
    val signedIn: Boolean = false,
    val busy: Boolean = false,
    val saving: Boolean = false,
    val pendingEdits: Int = 0,
    val message: String? = null,
    val characters: List<CharacterSummary> = emptyList(),
    val selectedId: String? = null,
    val character: LoadedCharacter? = null,
    val sheet: Sheet? = null,
    val slotTotals: Map<Int, Int> = emptyMap(),
    val rolls: List<Roll> = emptyList(),
    val advantage: Advantage = Advantage.NORMAL,
    val reloadTopAfterSave: Boolean = false,
)

class PanelViewModel(app: Application) : AndroidViewModel(app) {
    private val thor = app as ThorSheetApp
    private val repo = thor.repo
    private val auth = thor.auth
    private val prefs = app.getSharedPreferences("panel", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        PanelState(
            signedIn = auth.signedIn.value,
            selectedId = prefs.getString("selected", null),
            reloadTopAfterSave = prefs.getBoolean("reloadTop", false),
        )
    )
    val state: StateFlow<PanelState> = _state

    private val queue = mutableListOf<PcEdit>()
    private var localPc: MutableMap<String, Any?>? = null
    private var saveJob: Job? = null
    private val saveLock = Mutex()

    init {
        viewModelScope.launch {
            auth.signedIn.collect { signed ->
                _state.update { it.copy(signedIn = signed) }
                if (signed) refresh()
            }
        }
    }

    // --- sign-in -------------------------------------------------------------------------------

    suspend fun signInUri(): Uri? = runCatching { auth.createSignInUri() }
        .onFailure { e -> say("Couldn't start sign-in: ${e.message}") }
        .getOrNull()

    /** Called by the panel when Archivist redirects back to dev.luniko.thorsheet:/oauth2redirect. */
    fun handleRedirect(uri: Uri?): Boolean {
        if (!auth.isRedirect(uri)) return false
        viewModelScope.launch { finishSignIn(uri!!) }
        return true
    }

    private suspend fun finishSignIn(uri: Uri) {
        runCatching { auth.completeSignIn(uri) }
            .onSuccess { say("Signed in") }
            .onFailure { e -> say("Sign-in failed: ${e.message}") }
    }

    fun signOut() {
        auth.signOut()
        localPc = null
        queue.clear()
        _state.update { PanelState(signedIn = false) }
    }

    // --- loading -------------------------------------------------------------------------------

    fun refresh() = viewModelScope.launch {
        _state.update { it.copy(busy = true) }
        try {
            val list = repo.listCharacters()
            val chosen = _state.value.selectedId?.takeIf { id -> list.any { it.id == id } } ?: list.firstOrNull()?.id
            _state.update { it.copy(characters = list, selectedId = chosen) }
            if (chosen != null) load(chosen) else say("No characters on this Archivist account yet")
        } catch (e: Exception) {
            handle(e)
        } finally {
            _state.update { it.copy(busy = false) }
        }
    }

    fun select(id: String) {
        prefs.edit().putString("selected", id).apply()
        queue.clear()
        _state.update { it.copy(selectedId = id, pendingEdits = 0) }
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try { load(id) } catch (e: Exception) { handle(e) } finally { _state.update { it.copy(busy = false) } }
            ScreenBus.post(ScreenBus.Event.OpenInWeb("#/characters/$id"))
        }
    }

    private suspend fun load(id: String) {
        val c = repo.getCharacter(id)
        show(c)
        if (c.readOnly) say("Read-only: this character can't be changed from the panel")
    }

    private fun show(c: LoadedCharacter) {
        val pc = PcYaml.deepCopy(c.pc) as MutableMap<String, Any?>
        queue.forEach { it(pc) }
        localPc = pc
        val sheet = Sheet.from(pc, c.computed)
        _state.update { it.copy(character = c, sheet = sheet, slotTotals = slotTotals(c.id, sheet)) }
    }

    // --- editing -------------------------------------------------------------------------------

    /** Applies an edit on screen at once and saves shortly after the last tap. */
    fun edit(e: PcEdit) {
        val c = _state.value.character ?: return
        if (c.readOnly) { say("This character is read-only here"); return }
        val pc = localPc ?: return
        e(pc)
        queue += e
        _state.update { it.copy(sheet = Sheet.from(pc, c.computed), pendingEdits = queue.size) }
        saveJob?.cancel()
        saveJob = viewModelScope.launch { delay(1200); flush() }
    }

    fun flushNow() { saveJob?.cancel(); viewModelScope.launch { flush() } }

    private suspend fun flush() = saveLock.withLock {
        val id = _state.value.character?.id ?: return@withLock
        if (queue.isEmpty()) return@withLock
        val batch = queue.toList()
        _state.update { it.copy(saving = true) }
        try {
            val saved = repo.save(id, batch)
            queue.removeAll(batch.toSet())
            show(saved)
            ScreenBus.post(ScreenBus.Event.CharacterSaved)
            if (_state.value.reloadTopAfterSave) ScreenBus.post(ScreenBus.Event.ReloadWeb)
        } catch (e: Exception) {
            // Drop the edits and show what Archivist really has, so the screen never lies.
            queue.removeAll(batch.toSet())
            handle(e, prefix = "Not saved")
            runCatching { show(repo.getCharacter(id)) }
        } finally {
            _state.update { it.copy(saving = false, pendingEdits = queue.size) }
        }
    }

    fun setReloadTop(on: Boolean) {
        prefs.edit().putBoolean("reloadTop", on).apply()
        _state.update { it.copy(reloadTopAfterSave = on) }
    }

    // --- spell slot totals ---------------------------------------------------------------------
    // get_character doesn't report slot counts, so totals come from the note's cache or are set here once.

    private fun slotTotals(id: String, sheet: Sheet): Map<Int, Int> = (1..9).mapNotNull { level ->
        val local = prefs.getInt("slots_${id}_$level", -1)
        val total = if (local >= 0) local else sheet.slotTotalsStored[level] ?: 0
        if (total > 0) level to total else null
    }.toMap()

    fun setSlotTotal(level: Int, total: Int) {
        val c = _state.value.character ?: return
        prefs.edit().putInt("slots_${c.id}_$level", total.coerceIn(0, 9)).apply()
        _state.value.sheet?.let { s -> _state.update { it.copy(slotTotals = slotTotals(c.id, s)) } }
    }

    // --- dice ----------------------------------------------------------------------------------

    fun setAdvantage(a: Advantage) = _state.update { it.copy(advantage = a) }

    fun rollTest(label: String, modifier: Int) = push(Dice.d20Test(label, modifier, _state.value.advantage))

    fun rollExpression(label: String, expression: String) {
        runCatching { Dice.roll(label, expression) }
            .onSuccess(::push)
            .onFailure { say(it.message ?: "Can't roll that") }
    }

    private fun push(r: Roll) = _state.update { it.copy(rolls = (listOf(r) + it.rolls).take(50)) }

    fun clearRolls() = _state.update { it.copy(rolls = emptyList()) }

    // --- messages ------------------------------------------------------------------------------

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun say(m: String) = _state.update { it.copy(message = m) }

    private fun handle(e: Exception, prefix: String? = null) {
        if (e is NotSignedInException) {
            _state.update { it.copy(signedIn = false) }
            say("Please sign in to Archivist again")
            return
        }
        say(listOfNotNull(prefix, e.message ?: e.javaClass.simpleName).joinToString(": "))
    }
}
