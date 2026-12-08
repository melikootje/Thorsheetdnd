package dev.luniko.thorsheet.ui

import android.content.Context
import android.net.Uri
import dev.luniko.thorsheet.ScreenBus
import dev.luniko.thorsheet.auth.AuthManager
import dev.luniko.thorsheet.auth.NotSignedInException
import dev.luniko.thorsheet.data.ArchivistRepository
import dev.luniko.thorsheet.data.CharacterSummary
import dev.luniko.thorsheet.data.CompendiumRepository
import dev.luniko.thorsheet.data.Details
import dev.luniko.thorsheet.data.DetailsLoader
import dev.luniko.thorsheet.data.LoadedCharacter
import dev.luniko.thorsheet.data.PcEdit
import dev.luniko.thorsheet.data.PcYaml
import dev.luniko.thorsheet.data.Sheet
import dev.luniko.thorsheet.dice.Advantage
import dev.luniko.thorsheet.dice.Dice
import dev.luniko.thorsheet.dice.Roll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
    val details: Details? = null,
    val detailsLoading: Boolean = false,
    val slotTotals: Map<Int, Int> = emptyMap(),
    val rolls: List<Roll> = emptyList(),
    val advantage: Advantage = Advantage.NORMAL,
)

/**
 * One live session shared by both screens: the signed-in account, the open character,
 * pending edits and the roll log. The top sheet and the bottom panel both read it.
 */
class Session(
    context: Context,
    private val auth: AuthManager,
    private val repo: ArchivistRepository,
    private val compendium: CompendiumRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences("panel", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        PanelState(signedIn = auth.signedIn.value, selectedId = prefs.getString("selected", null))
    )
    val state: StateFlow<PanelState> = _state

    private val queue = mutableListOf<PcEdit>()
    private var localPc: MutableMap<String, Any?>? = null
    private var saveJob: Job? = null
    private var detailsJob: Job? = null
    private val saveLock = Mutex()

    init {
        scope.launch {
            auth.signedIn.collect { signed ->
                _state.update { it.copy(signedIn = signed) }
                if (signed && _state.value.character == null) refresh()
            }
        }
    }

    /** For screenshot tests only. */
    internal fun replaceStateForTest(s: PanelState) { _state.value = s }

    // --- sign-in -------------------------------------------------------------------------------

    suspend fun signInUri(): Uri? = runCatching { auth.createSignInUri() }
        .onFailure { e -> say("Couldn't start sign-in: ${e.message}") }
        .getOrNull()

    /** Called when Archivist redirects back to dev.luniko.thorsheet:/oauth2redirect. */
    fun handleRedirect(uri: Uri?): Boolean {
        if (!auth.isRedirect(uri)) return false
        scope.launch {
            runCatching { auth.completeSignIn(uri!!) }
                .onSuccess { say("Signed in") }
                .onFailure { e -> say("Sign-in failed: ${e.message}") }
        }
        return true
    }

    fun signOut() {
        auth.signOut()
        localPc = null
        queue.clear()
        _state.update { PanelState(signedIn = false) }
    }

    // --- loading -------------------------------------------------------------------------------

    fun refresh() = scope.launch {
        _state.update { it.copy(busy = true) }
        compendium.forgetHomebrew()
        try {
            val list = repo.listCharacters()
            val chosen = _state.value.selectedId?.takeIf { id -> list.any { it.id == id } } ?: list.firstOrNull()?.id
            _state.update { it.copy(characters = list, selectedId = chosen) }
            if (chosen != null) load(chosen, withDetails = true) else say("No characters on this Archivist account yet")
        } catch (e: Exception) {
            handle(e)
        } finally {
            _state.update { it.copy(busy = false) }
        }
    }

    fun select(id: String) {
        prefs.edit().putString("selected", id).apply()
        queue.clear()
        _state.update { it.copy(selectedId = id, pendingEdits = 0, details = null) }
        scope.launch {
            _state.update { it.copy(busy = true) }
            try { load(id, withDetails = true) } catch (e: Exception) { handle(e) } finally { _state.update { it.copy(busy = false) } }
        }
    }

    private suspend fun load(id: String, withDetails: Boolean) {
        val c = repo.getCharacter(id)
        show(c)
        if (c.readOnly) say("Read-only: this character can't be changed from here")
        if (withDetails) loadDetails(c)
    }

    /** Spells, items, features and the slot table, from the compendium. Runs in the background. */
    private fun loadDetails(c: LoadedCharacter) {
        detailsJob?.cancel()
        detailsJob = scope.launch {
            _state.update { it.copy(detailsLoading = true) }
            try {
                val d = DetailsLoader.load(c.pc, compendium)
                if (_state.value.character?.id == c.id) {
                    _state.update { s -> s.copy(details = d, slotTotals = slotTotals(c.id, s.sheet, d)) }
                }
            } catch (e: Exception) {
                handle(e, prefix = "Couldn't load spell and feature details")
            } finally {
                _state.update { it.copy(detailsLoading = false) }
            }
        }
    }

    private fun show(c: LoadedCharacter) {
        val pc = PcYaml.deepCopy(c.pc) as MutableMap<String, Any?>
        queue.forEach { it(pc) }
        localPc = pc
        val sheet = Sheet.from(pc, c.computed)
        _state.update { it.copy(character = c, sheet = sheet, slotTotals = slotTotals(c.id, sheet, it.details)) }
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
        saveJob = scope.launch { delay(1200); flush() }
    }

    fun flushNow() { saveJob?.cancel(); scope.launch { flush() } }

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
        } catch (e: Exception) {
            // Drop the edits and show what Archivist really has, so the screen never lies.
            queue.removeAll(batch.toSet())
            handle(e, prefix = "Not saved")
            runCatching { show(repo.getCharacter(id)) }
        } finally {
            _state.update { it.copy(saving = false, pendingEdits = queue.size) }
        }
    }

    // --- spell slot totals ---------------------------------------------------------------------
    // Order: a number set on the panel, then the class table, then the note's own cache.

    private fun slotTotals(id: String, sheet: Sheet?, details: Details?): Map<Int, Int> = (1..9).mapNotNull { level ->
        val local = prefs.getInt("slots_${id}_$level", -1)
        val total = when {
            local >= 0 -> local
            details?.slotTable?.containsKey(level) == true -> details.slotTable.getValue(level)
            else -> sheet?.slotTotalsStored?.get(level) ?: 0
        }
        if (total > 0) level to total else null
    }.toMap()

    fun setSlotTotal(level: Int, total: Int) {
        val c = _state.value.character ?: return
        prefs.edit().putInt("slots_${c.id}_$level", total.coerceIn(0, 9)).apply()
        _state.update { it.copy(slotTotals = slotTotals(c.id, it.sheet, it.details)) }
    }

    fun resetSlotTotals() {
        val c = _state.value.character ?: return
        prefs.edit().apply { (1..9).forEach { remove("slots_${c.id}_$it") } }.apply()
        _state.update { it.copy(slotTotals = slotTotals(c.id, it.sheet, it.details)) }
    }

    // --- dice ----------------------------------------------------------------------------------

    fun setAdvantage(a: Advantage) = _state.update { it.copy(advantage = a) }

    fun rollTest(label: String, modifier: Int) = push(Dice.d20Test(label, modifier, _state.value.advantage))

    fun rollPool(dice: Map<Int, Int>, modifier: Int, label: String? = null) =
        push(Dice.pool(dice, modifier, _state.value.advantage, label))

    /** Damage and other dice expressions. [critical] doubles the dice. */
    fun rollExpression(label: String, expression: String, critical: Boolean = false) {
        runCatching { Dice.roll(label, expression, critical) }
            .onSuccess(::push)
            .onFailure { say(it.message ?: "Can't roll that") }
    }

    private fun push(r: Roll) = _state.update { it.copy(rolls = (listOf(r) + it.rolls).take(50)) }

    /** Re-throws the last roll the same way. */
    fun reroll() {
        val last = _state.value.rolls.firstOrNull() ?: return
        val adv = _state.value.advantage
        val r = when {
            last.natural != null -> Dice.d20Test(last.label.substringBefore(" (").trim(), last.modifier, adv)
            last.faces.isNotEmpty() -> runCatching {
                Dice.roll(last.label.removeSuffix(" (crit)"), last.expression, last.label.endsWith("(crit)"))
            }.getOrNull()
            else -> null
        } ?: return
        push(r)
    }

    /**
     * Casts a spell: spends the lowest free slot of its level or higher, starts concentration if
     * it needs it, and rolls its damage if it has any.
     */
    fun cast(info: dev.luniko.thorsheet.data.SpellInfo) {
        val s = _state.value
        val sheet = s.sheet ?: return
        if (info.level > 0) {
            val level = dev.luniko.thorsheet.data.Rules.slotToSpend(info.level, s.slotTotals, sheet.slotsUsed)
            if (level == null) { say("No spell slots left for ${info.name}"); return }
            val total = s.slotTotals.getValue(level)
            edit(dev.luniko.thorsheet.data.Edits.slotUsed(level, (sheet.slotsUsed[level] ?: 0) + 1, total))
            if (level > info.level) say("${info.name} cast with a level $level slot")
        }
        if (info.concentration) edit(dev.luniko.thorsheet.data.Edits.concentrate(info.slug))
        info.damageRoll?.let { rollExpression(info.name, it) }
    }

    fun clearRolls() = _state.update { it.copy(rolls = emptyList()) }

    // --- messages ------------------------------------------------------------------------------

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun say(m: String) = _state.update { it.copy(message = m) }

    private fun handle(e: Exception, prefix: String? = null) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        if (e is NotSignedInException) {
            _state.update { it.copy(signedIn = false) }
            say("Please sign in to Archivist again")
            return
        }
        say(listOfNotNull(prefix, e.message ?: e.javaClass.simpleName).joinToString(": "))
    }
}
