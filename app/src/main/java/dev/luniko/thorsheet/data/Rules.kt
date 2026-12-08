package dev.luniko.thorsheet.data

import dev.luniko.thorsheet.dice.Dice

/** Small 5e rules helpers shared by both screens. */
object Rules {
    val ABILITIES = listOf("STR", "DEX", "CON", "INT", "WIS", "CHA")

    val ABILITY_NAMES = mapOf(
        "STR" to "Strength", "DEX" to "Dexterity", "CON" to "Constitution",
        "INT" to "Intelligence", "WIS" to "Wisdom", "CHA" to "Charisma",
    )

    val SKILL_ABILITY = mapOf(
        "acrobatics" to "DEX", "animal handling" to "WIS", "arcana" to "INT", "athletics" to "STR",
        "deception" to "CHA", "history" to "INT", "insight" to "WIS", "intimidation" to "CHA",
        "investigation" to "INT", "medicine" to "WIS", "nature" to "INT", "perception" to "WIS",
        "performance" to "CHA", "persuasion" to "CHA", "religion" to "INT", "sleight of hand" to "DEX",
        "stealth" to "DEX", "survival" to "WIS",
    )

    fun mod(c: Computed, ability: String) = c.abilities[ability]?.let { Math.floorDiv(it - 10, 2) } ?: 0

    fun weaponFor(d: Details?, attackName: String): ItemInfo? =
        d?.items?.values?.firstOrNull { it.name.equals(attackName, true) && it.damageDice != null }

    /** Weapon damage: its die plus Str (Dex for finesse if higher, Dex for ranged). Unarmed: 1 + Str. */
    fun weaponDamage(c: Computed, d: Details?, attackName: String): Pair<String, String?>? {
        if (attackName.equals("Unarmed Strike", true)) return "${maxOf(1 + mod(c, "STR"), 1)}" to "bludgeoning"
        val weapon = weaponFor(d, attackName) ?: return null
        val dice = weapon.damageDice ?: return null
        val ranged = weapon.category?.contains("ranged", true) == true
        val finesse = weapon.properties.any { it.equals("Finesse", true) }
        val m = when {
            ranged -> mod(c, "DEX")
            finesse -> maxOf(mod(c, "STR"), mod(c, "DEX"))
            else -> mod(c, "STR")
        }
        return (dice + if (m != 0) Dice.signed(m) else "") to weapon.damageType
    }

    /** Lowest slot level at or above [level] that still has a slot free, or null. */
    fun slotToSpend(level: Int, totals: Map<Int, Int>, used: Map<Int, Int>): Int? =
        totals.keys.sorted().firstOrNull { it >= level && (used[it] ?: 0) < totals.getValue(it) }
}
