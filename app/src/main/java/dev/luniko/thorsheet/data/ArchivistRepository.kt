package dev.luniko.thorsheet.data

import dev.luniko.thorsheet.mcp.McpClient
import dev.luniko.thorsheet.mcp.McpException
import org.json.JSONObject

/** One change to a character's pc map. Edits are replayed on the freshest copy before saving. */
typealias PcEdit = (MutableMap<String, Any?>) -> Unit

class ArchivistRepository(private val mcp: McpClient) {

    suspend fun whoami(): String = mcp.callTool("whoami").text.lineSequence().firstOrNull().orEmpty()

    suspend fun listCharacters(): List<CharacterSummary> {
        val r = mcp.callTool("list_characters")
        if (r.isError) throw McpException(r.text)
        return CharacterParser.parseList(r.text)
    }

    suspend fun getCharacter(id: String): LoadedCharacter {
        val first = mcp.callTool("get_character", JSONObject().put("characterId", id))
        if (first.isError) throw McpException(first.text)
        var text = first.text
        var multipart = false
        var next = CharacterParser.hasNextPart(text)
        while (next != null && next <= 100) {
            multipart = true
            val more = mcp.callTool("get_character", JSONObject().put("characterId", id).put("part", next))
            if (more.isError) throw McpException(more.text)
            text += "\n" + more.text
            next = CharacterParser.hasNextPart(more.text)
        }
        return CharacterParser.parseCharacter(id, text, multipart)
    }

    /**
     * Saves edits safely: reads the current note (so changes made in the web app meanwhile are kept),
     * replays [edits] on it, and writes it with the revision just read. Archivist refuses the save if
     * the result does not read, so a bad edit never lands.
     */
    suspend fun save(id: String, edits: List<PcEdit>): LoadedCharacter {
        val fresh = getCharacter(id)
        check(!fresh.readOnly) { "This character can't be changed from the panel (read-only or too long)." }
        val pc = PcYaml.deepCopy(fresh.pc) as MutableMap<String, Any?>
        edits.forEach { it(pc) }
        val text = PcYaml.rebuild(fresh.note, pc)
        val r = mcp.callTool(
            "update_character",
            JSONObject().put("characterId", id).put("text", text).put("baseRev", fresh.revision),
        )
        if (r.isError) throw McpException(r.text.take(600))
        return getCharacter(id)
    }
}

/** The edits the panel can make. Each touches only live-play keys. */
@Suppress("UNCHECKED_CAST")
object Edits {
    private fun MutableMap<String, Any?>.child(key: String): MutableMap<String, Any?> =
        (this[key] as? MutableMap<String, Any?>) ?: LinkedHashMap<String, Any?>().also { this[key] = it }

    private fun state(pc: MutableMap<String, Any?>) = pc.child("state")

    fun hp(current: Int, temp: Int): PcEdit = { pc ->
        val hp = state(pc).child("hp")
        hp["current"] = current
        hp["temp"] = temp.coerceAtLeast(0)
        if (hp["max"] !is Number) hp["max"] = current
    }

    fun setCondition(condition: String, on: Boolean): PcEdit = { pc ->
        val s = state(pc)
        val list = (s["conditions"] as? List<Any?>)?.map { it.toString() }?.toMutableList() ?: mutableListOf()
        val has = list.any { it.equals(condition, ignoreCase = true) }
        if (has && !on) {
            list.removeAll { it.equals(condition, ignoreCase = true) }
            (s["condition_notes"] as? MutableMap<String, Any?>)?.remove(condition)
        } else if (!has && on) {
            list += condition
        }
        if (list.isEmpty()) s.remove("conditions") else s["conditions"] = list
    }

    fun exhaustion(level: Int): PcEdit = { pc -> state(pc)["exhaustion"] = level.coerceIn(0, 6) }

    fun inspiration(count: Int): PcEdit = { pc -> state(pc)["inspiration"] = count.coerceAtLeast(0) }

    fun deathSaves(successes: Int, failures: Int): PcEdit = { pc ->
        val ds = state(pc).child("death_saves")
        ds["successes"] = successes.coerceIn(0, 3)
        ds["failures"] = failures.coerceIn(0, 3)
    }

    fun slotUsed(level: Int, used: Int, total: Int): PcEdit = { pc ->
        val slots = state(pc).child("spell_slots")
        // Keys may have been read as numbers or text; drop either before writing.
        val existing = slots.remove(level.toString()) ?: (slots as MutableMap<Any?, Any?>).remove(level)
        val slot = (existing as? MutableMap<String, Any?>) ?: LinkedHashMap()
        slot["used"] = used.coerceIn(0, total.coerceAtLeast(0))
        slot["total"] = total.coerceAtLeast(0)
        slots[level.toString()] = slot
    }

    /**
     * Long rest: full HP, no temp HP, slots back, concentration ends, one exhaustion level off,
     * death saves cleared, Hit Dice back (all under 2024 rules, half under 2014).
     */
    fun longRest(hpMax: Int): PcEdit = { pc ->
        val s = state(pc)
        val hp = s.child("hp")
        hp["current"] = hpMax
        hp["temp"] = 0
        (s["spell_slots"] as? MutableMap<String, Any?>)?.values?.forEach { (it as? MutableMap<String, Any?>)?.set("used", 0) }
        (s["spell_slots_pact"] as? MutableMap<String, Any?>)?.set("used", 0)
        s["concentration"] = null
        (s["exhaustion"] as? Number)?.let { s["exhaustion"] = maxOf(0, it.toInt() - 1) }
        s.remove("death_saves")
        val edition2024 = pc["edition"]?.toString() == "2024"
        (s["hit_dice"] as? MutableMap<String, Any?>)?.values?.forEach { d ->
            val die = d as? MutableMap<String, Any?> ?: return@forEach
            val used = (die["used"] as? Number)?.toInt() ?: 0
            val total = (die["total"] as? Number)?.toInt() ?: used
            die["used"] = if (edition2024) 0 else maxOf(0, used - maxOf(1, total / 2))
        }
    }

    fun endConcentration(): PcEdit = { pc -> state(pc)["concentration"] = null }

    fun concentrate(slug: String): PcEdit = { pc -> state(pc)["concentration"] = slug.removePrefix("[[").removeSuffix("]]") }

    /** Absolute, matched by spell link, so it replays correctly even if the list changed meanwhile. */
    fun setPrepared(slug: String, prepared: Boolean): PcEdit = { pc ->
        val known = (pc["spells"] as? MutableMap<String, Any?>)?.get("known") as? MutableList<Any?>
        val i = known?.indexOfFirst { e ->
            (e as? String ?: (e as? Map<*, *>)?.get("spell") as? String) == slug
        } ?: -1
        if (known != null && i >= 0) {
            known[i] = when (val e = known[i]) {
                is String -> linkedMapOf<String, Any?>("spell" to e, "prepared" to prepared)
                is MutableMap<*, *> -> (e as MutableMap<String, Any?>).also { it["prepared"] = prepared }
                else -> e
            }
        }
    }
}
