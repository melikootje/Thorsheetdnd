package dev.luniko.thorsheet.data

data class CharacterSummary(val id: String, val name: String)

/** What Archivist's engine works out for the sheet (read from get_character's summary lines). */
data class Computed(
    val armorClass: Int? = null,
    val hitPointMax: Int? = null,
    val speed: String? = null,
    val initiative: Int? = null,
    val passivePerception: Int? = null,
    val spellSaveDc: Int? = null,
    val spellAttack: Int? = null,
    val abilities: Map<String, Int> = emptyMap(),
    val saves: Map<String, Int> = emptyMap(),
    val skills: List<Pair<String, Int>> = emptyList(),
    val attacks: List<Pair<String, Int>> = emptyList(),
)

data class LoadedCharacter(
    val id: String,
    val name: String,
    val revision: Int,
    val computed: Computed,
    val note: String,
    val pc: Map<String, Any?>,
    /** Long notes arrive in parts; we never write those back, to be safe. */
    val readOnly: Boolean,
    val appUrl: String?,
)

data class SpellRow(
    val index: Int,
    val slug: String,
    val name: String,
    val prepared: Boolean,
    val alwaysPrepared: Boolean,
)

/** The live-play view of a character: computed numbers plus the editable `state`. */
data class Sheet(
    val name: String,
    val hp: Int,
    val hpMax: Int,
    val tempHp: Int,
    val conditions: List<String>,
    val exhaustion: Int,
    val inspiration: Int,
    val deathSuccesses: Int,
    val deathFailures: Int,
    val slotsUsed: Map<Int, Int>,
    val slotTotalsStored: Map<Int, Int>,
    val concentration: String?,
    val spells: List<SpellRow>,
    val gold: Map<String, Int>,
) {
    companion object {
        val CONDITIONS = listOf(
            "blinded", "charmed", "deafened", "frightened", "grappled", "incapacitated", "invisible",
            "paralyzed", "petrified", "poisoned", "prone", "restrained", "stunned", "unconscious",
        )

        @Suppress("UNCHECKED_CAST")
        fun from(pc: Map<String, Any?>, computed: Computed): Sheet {
            val state = pc["state"] as? Map<String, Any?> ?: emptyMap()
            val hp = state["hp"] as? Map<String, Any?> ?: emptyMap()
            val death = state["death_saves"] as? Map<String, Any?> ?: emptyMap()
            val slots = state["spell_slots"] as? Map<String, Any?> ?: emptyMap()
            val known = (pc["spells"] as? Map<String, Any?>)?.get("known") as? List<Any?> ?: emptyList()
            val spells = known.mapIndexedNotNull { i, entry ->
                when (entry) {
                    is String -> SpellRow(i, entry, prettySlug(entry), prepared = false, alwaysPrepared = false)
                    is Map<*, *> -> {
                        val slug = entry["spell"] as? String ?: return@mapIndexedNotNull null
                        SpellRow(i, slug, prettySlug(slug), entry["prepared"] == true, entry["always_prepared"] == true)
                    }
                    else -> null
                }
            }
            val currency = pc["currency"] as? Map<String, Any?> ?: emptyMap()
            return Sheet(
                name = pc["name"] as? String ?: "Character",
                hp = hp.int("current") ?: 0,
                hpMax = computed.hitPointMax ?: hp.int("max") ?: 0,
                tempHp = hp.int("temp") ?: 0,
                conditions = (state["conditions"] as? List<Any?>)?.mapNotNull { it?.toString() } ?: emptyList(),
                exhaustion = state.int("exhaustion") ?: 0,
                inspiration = state.int("inspiration") ?: 0,
                deathSuccesses = death.int("successes") ?: 0,
                deathFailures = death.int("failures") ?: 0,
                slotsUsed = slots.entries.mapNotNull { (k, v) ->
                    val level = k.toIntOrNull() ?: return@mapNotNull null
                    level to ((v as? Map<String, Any?>)?.int("used") ?: 0)
                }.toMap(),
                slotTotalsStored = slots.entries.mapNotNull { (k, v) ->
                    val level = k.toIntOrNull() ?: return@mapNotNull null
                    val total = (v as? Map<String, Any?>)?.int("total") ?: return@mapNotNull null
                    level to total
                }.toMap(),
                concentration = state["concentration"] as? String,
                spells = spells,
                gold = listOf("pp", "gp", "ep", "sp", "cp").associateWith { currency.int(it) ?: 0 },
            )
        }

        /** "[[srd-2024_spell_cure-wounds]]" -> "Cure Wounds". */
        fun prettySlug(link: String): String {
            val slug = link.removePrefix("[[").removeSuffix("]]").substringBefore('|')
            val tail = slug.substringAfterLast("_spell_", slug.substringAfterLast('_'))
            return tail.split('-').filter { it.isNotBlank() }
                .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
        }
    }
}

internal fun Map<String, Any?>.int(key: String): Int? = when (val v = this[key]) {
    is Number -> v.toInt()
    is String -> v.toIntOrNull()
    else -> null
}
