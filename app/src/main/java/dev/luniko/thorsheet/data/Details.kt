package dev.luniko.thorsheet.data

/** Everything the full sheet shows beyond what get_character works out, read from the compendium. */
data class Details(
    val raceName: String? = null,
    val backgroundName: String? = null,
    val classLine: String = "",
    val totalLevel: Int = 0,
    val proficiencyBonus: Int = 2,
    val hitDice: List<Pair<String, Int>> = emptyList(),
    val slotTable: Map<Int, Int> = emptyMap(),
    val saveProficiencies: Set<String> = emptySet(),
    val senses: List<String> = emptyList(),
    val size: String? = null,
    val languages: List<String> = emptyList(),
    val armor: List<String> = emptyList(),
    val weapons: List<String> = emptyList(),
    val tools: List<String> = emptyList(),
    val features: List<Feature> = emptyList(),
    val spells: Map<String, SpellInfo> = emptyMap(),
    val items: Map<String, ItemInfo> = emptyMap(),
)

data class Feature(val source: String, val name: String, val description: String)

data class SpellInfo(
    val slug: String,
    val name: String,
    val level: Int,
    val school: String,
    val castingTime: String,
    val range: String,
    val components: String,
    val duration: String,
    val concentration: Boolean,
    val ritual: Boolean,
    val description: String,
    val higherLevels: String,
    val damageRoll: String?,
    val damageTypes: List<String>,
    val save: String?,
)

data class ItemInfo(
    val slug: String,
    val name: String,
    val kind: String,
    val weight: Double?,
    val description: String,
    /** Weapons only. */
    val damageDice: String? = null,
    val damageType: String? = null,
    val properties: List<String> = emptyList(),
    val mastery: List<String> = emptyList(),
    val category: String? = null,
    val range: String? = null,
    /** Armor only. */
    val armorClass: String? = null,
)

@Suppress("UNCHECKED_CAST")
object DetailsLoader {

    private val ORDINALS = listOf("1st", "2nd", "3rd", "4th", "5th", "6th", "7th", "8th", "9th")

    suspend fun load(pc: Map<String, Any?>, compendium: EntrySource): Details {
        val features = mutableListOf<Feature>()
        val languages = linkedSetOf<String>()
        val armor = linkedSetOf<String>()
        val weapons = linkedSetOf<String>()
        val tools = linkedSetOf<String>()
        val senses = mutableListOf<String>()
        val origin = pc["origin_choices"] as? Map<String, Any?> ?: emptyMap()

        // Species
        val race = compendium.entry(pc["race"] as? String)
        val raceName = race?.str("name") ?: (pc["race"] as? String)?.let(Sheet::prettySlug)
        race?.let { r ->
            (r["traits"] as? List<Map<String, Any?>>)?.forEach { t ->
                val name = t.str("name") ?: return@forEach
                if (name in setOf("Creature Type", "Size", "Darkvision")) return@forEach // shown elsewhere
                features += Feature("Species · ${raceName}", name, t.str("description").orEmpty())
            }
            (r["vision"] as? Map<String, Any?>)?.forEach { (k, v) -> senses += "${k.cap()} ${v} ft." }
            ((r["languages"] as? Map<String, Any?>)?.get("fixed") as? List<Any?>)?.forEach { languages += it.toString().cap() }
        }
        (origin["race:languages"] as? List<Any?>)?.forEach { languages += it.toString().cap() }

        // Background and its origin feat
        val bg = compendium.entry(pc["background"] as? String)
        val bgName = bg?.str("name") ?: (pc["background"] as? String)?.let(Sheet::prettySlug)
        bg?.let { b ->
            b.str("description")?.takeIf { it.isNotBlank() }?.let { features += Feature("Background", bgName ?: "Background", it) }
            (origin["background:feat:tools"] as? List<Any?>)?.forEach { tools += it.toString().words() }
            (b["tool_proficiencies"] as? List<Any?>)?.forEach { t ->
                if (t is String) tools += t.words()
                else (t as? Map<String, Any?>)?.let { m ->
                    val from = m["from"] as? List<Any?>
                    if (from != null && from.size == 1) tools += from[0].toString().words()
                }
            }
            (b["language_proficiencies"] as? List<Any?>)?.filterIsInstance<String>()?.forEach { languages += it.cap() }
            compendium.entry(b.str("origin_feat"))?.let { feat ->
                features += Feature("Origin feat", feat.str("name") ?: "Feat", feat.str("description").orEmpty())
            }
        }

        // Classes and subclasses
        val classes = pc["class"] as? List<Map<String, Any?>> ?: emptyList()
        val classParts = mutableListOf<String>()
        val hitDice = mutableListOf<Pair<String, Int>>()
        val saves = linkedSetOf<String>()
        var slotTable = emptyMap<Int, Int>()
        var profBonus: Int? = null
        val totalLevel = classes.sumOf { it.int("level") ?: 0 }
        val casters = mutableListOf<Map<String, Any?>>()

        classes.forEachIndexed { i, c ->
            val level = c.int("level") ?: 1
            val entry = compendium.entry(c["name"] as? String)
            val className = entry?.str("name") ?: (c["name"] as? String)?.let(Sheet::prettySlug) ?: "Class"
            val sub = compendium.entry(c["subclass"] as? String)
            classParts += buildString {
                append("$className $level")
                sub?.str("name")?.let { append(" ($it)") }
            }
            entry ?: return@forEachIndexed
            entry.str("hit_die")?.let { hitDice += it to level }
            if (i == 0) (entry["saving_throws"] as? List<Any?>)?.forEach { saves += it.toString().uppercase() }
            val prof = entry["proficiencies"] as? Map<String, Any?>
            (prof?.get("armor") as? List<Any?>)?.forEach { armor += it.toString().cap() }
            ((prof?.get("weapons") as? Map<String, Any?>)?.get("categories") as? List<Any?>)?.forEach { weapons += it.toString().cap() }
            ((prof?.get("weapons") as? Map<String, Any?>)?.get("items") as? List<Any?>)?.forEach { weapons += it.toString().words() }

            val table = entry["table"] as? Map<String, Any?>
            val row = table?.get(level.toString()) as? Map<String, Any?>
            if (i == 0) profBonus = row?.int("prof_bonus")
            if (entry["spellcasting"] != null) {
                casters += entry
                val cols = row?.get("columns") as? Map<String, Any?>
                if (cols != null) slotTable = ORDINALS.mapIndexedNotNull { idx, key ->
                    cols[key]?.toString()?.toIntOrNull()?.takeIf { it > 0 }?.let { idx + 1 to it }
                }.toMap()
            }
            collectFeatures(entry, level, "$className", features)
            sub?.let { collectFeatures(it, level, it.str("name") ?: "Subclass", features) }
        }
        // Several caster classes: their combined slots come from the multiclass table, which we don't
        // compute here, so fall back to the note's cache or the panel's numbers.
        if (casters.size > 1) slotTable = emptyMap()

        // DM grants
        (pc["additional_features"] as? List<Any?>)?.forEach { g ->
            val link = (g as? String) ?: (g as? Map<String, Any?>)?.str("feature")
            compendium.entry(link)?.let { e ->
                features += Feature("Granted", e.str("name") ?: "Feature", e.str("description").orEmpty())
            }
        }

        // Spells
        val spells = linkedMapOf<String, SpellInfo>()
        val known = (pc["spells"] as? Map<String, Any?>)?.get("known") as? List<Any?> ?: emptyList()
        for (k in known) {
            val link = (k as? String) ?: (k as? Map<String, Any?>)?.str("spell") ?: continue
            val slug = CompendiumRepository.slugOf(link) ?: continue
            compendium.entry(slug)?.let { spells[slug] = spell(slug, it) }
        }

        // Items
        val items = linkedMapOf<String, ItemInfo>()
        val equipment = pc["equipment"] as? List<Map<String, Any?>> ?: emptyList()
        for (e in equipment) {
            val slug = CompendiumRepository.slugOf(e["item"] as? String) ?: continue
            if (slug in items) continue
            compendium.entry(slug)?.let { items[slug] = item(slug, it) }
        }

        return Details(
            raceName = raceName,
            backgroundName = bgName,
            classLine = classParts.joinToString(" / "),
            totalLevel = totalLevel,
            proficiencyBonus = profBonus ?: (2 + (maxOf(totalLevel, 1) - 1) / 4),
            hitDice = hitDice,
            slotTable = slotTable,
            saveProficiencies = saves,
            senses = senses,
            size = race?.str("size")?.cap(),
            languages = languages.toList(),
            armor = armor.toList(),
            weapons = weapons.toList(),
            tools = tools.toList(),
            features = features,
            spells = spells,
            items = items,
        )
    }

    private fun collectFeatures(entry: Map<String, Any?>, level: Int, source: String, out: MutableList<Feature>) {
        val byLevel = entry["features_by_level"] as? Map<String, Any?> ?: return
        for (l in 1..level) {
            (byLevel[l.toString()] as? List<Map<String, Any?>>)?.forEach { f ->
                val name = f.str("name") ?: return@forEach
                out += Feature("$source $l", name, f.str("description").orEmpty())
            }
        }
    }

    fun spell(slug: String, m: Map<String, Any?>): SpellInfo {
        val components = when (val c = m["components"]) {
            is List<*> -> c.joinToString(", ")
            null -> ""
            else -> c.toString()
        } + (m.str("material")?.let { " ($it)" } ?: "")
        val higher = when (val h = m["at_higher_levels"]) {
            is List<*> -> h.joinToString("\n")
            null -> ""
            else -> h.toString()
        }
        return SpellInfo(
            slug = slug,
            name = m.str("name") ?: Sheet.prettySlug(slug),
            level = m.int("level") ?: 0,
            school = m.str("school")?.cap().orEmpty(),
            castingTime = m.str("casting_time")?.words().orEmpty(),
            range = m.str("range").orEmpty(),
            components = components,
            duration = m.str("duration").orEmpty(),
            concentration = m["concentration"] == true,
            ritual = m["ritual"] == true,
            description = m.str("description").orEmpty(),
            higherLevels = higher,
            damageRoll = m.str("damage_roll"),
            damageTypes = ((m["damage"] as? Map<String, Any?>)?.get("types") as? List<Any?>)?.map { it.toString() } ?: emptyList(),
            save = ((m["saving_throw"] as? Map<String, Any?>)?.str("ability"))?.cap(),
        )
    }

    fun item(slug: String, m: Map<String, Any?>): ItemInfo {
        val dmg = m["damage"] as? Map<String, Any?>
        val range = (m["range"] as? Map<String, Any?>)?.let { r ->
            listOfNotNull(r.int("normal"), r.int("long")).joinToString("/").takeIf { it.isNotEmpty() }?.let { "$it ft." }
        } ?: m.str("range")
        val ac = m["ac"]?.let { a ->
            if (a is Map<*, *>) listOfNotNull(a["base"]?.toString(), (a["dex"] ?: a["add_dex"])?.let { "+ Dex" }).joinToString(" ")
            else a.toString()
        }
        return ItemInfo(
            slug = slug,
            name = m.str("name") ?: Sheet.prettySlug(slug),
            kind = slug.substringAfter('_').substringBefore('_'),
            weight = (m["weight"] as? Number)?.toDouble() ?: m.str("weight")?.toDoubleOrNull(),
            description = m.str("description").orEmpty(),
            damageDice = dmg?.str("dice"),
            damageType = dmg?.str("type"),
            properties = (m["properties"] as? List<Any?>)?.map { it.toString().words() } ?: emptyList(),
            mastery = (m["mastery"] as? List<Any?>)?.map { it.toString().cap() } ?: emptyList(),
            category = m.str("category")?.words(),
            range = range,
            armorClass = ac,
        )
    }

    private fun Map<String, Any?>.str(key: String): String? = this[key]?.toString()
    private fun String.cap() = replaceFirstChar { it.uppercase() }
    private fun String.words() = split('-', '_').joinToString(" ").cap()
}
