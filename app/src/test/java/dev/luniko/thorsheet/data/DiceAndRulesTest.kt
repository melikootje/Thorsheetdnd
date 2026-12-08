package dev.luniko.thorsheet.data

import dev.luniko.thorsheet.dice.Advantage
import dev.luniko.thorsheet.dice.Dice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiceAndRulesTest {
    @Test
    fun poolRollsEveryDieAndAddsTheModifier() {
        repeat(200) {
            val r = Dice.pool(mapOf(6 to 2, 4 to 1), 3, Advantage.NORMAL)
            assertEquals(3, r.faces.size)
            assertEquals(r.faces.sumOf { it.value } + 3, r.total)
            assertTrue(r.faces.all { it.value in 1..it.sides })
        }
        assertEquals("2d6 + 1d4 + 3", Dice.notation(mapOf(6 to 2, 4 to 1), 3))
        assertEquals("1d20 − 1", Dice.notation(mapOf(20 to 1), -1))
    }

    @Test
    fun singleD20PoolUsesAdvantage() {
        repeat(200) {
            val r = Dice.pool(mapOf(20 to 1), 2, Advantage.ADVANTAGE)
            assertEquals(2, r.faces.size)
            val kept = r.faces.single { !it.dropped }
            assertEquals(r.faces.maxOf { it.value }, kept.value)
            assertEquals(kept.value + 2, r.total)
            assertEquals(kept.value, r.natural)
        }
    }

    @Test
    fun criticalDoublesTheDiceNotTheModifier() {
        repeat(100) {
            val r = Dice.roll("Scimitar damage", "1d6+4", critical = true)
            assertEquals(2, r.faces.size)
            assertEquals(r.faces.sumOf { it.value } + 4, r.total)
            assertTrue(r.label.endsWith("(crit)"))
        }
    }

    @Test
    fun slotToSpendPicksTheLowestFreeSlot() {
        val totals = mapOf(1 to 4, 2 to 2)
        assertEquals(1, Rules.slotToSpend(1, totals, mapOf(1 to 3)))
        assertEquals(2, Rules.slotToSpend(1, totals, mapOf(1 to 4)))
        assertNull(Rules.slotToSpend(1, totals, mapOf(1 to 4, 2 to 2)))
        assertNull(Rules.slotToSpend(3, totals, emptyMap()))
    }

    @Test
    fun weaponDamageUsesTheBetterOfStrAndDexForFinesse() {
        val c = Computed(abilities = mapOf("STR" to 15, "DEX" to 18))
        val d = Details(items = mapOf("x" to ItemInfo("x", "Scimitar", "weapon", 3.0, "", "1d6", "slashing",
            listOf("Finesse", "Light"), category = "Martial melee")))
        assertEquals("1d6+4" to "slashing", Rules.weaponDamage(c, d, "Scimitar"))
        assertEquals("3" to "bludgeoning", Rules.weaponDamage(c, d, "Unarmed Strike"))
    }

    @Test
    fun longRestRestoresTheLivePlayState() {
        val pc = PcYaml.parse("""
            name: T
            edition: "2024"
            state:
              hp: {current: 3, max: 13, temp: 4}
              spell_slots:
                '1': {used: 2, total: 2}
              concentration: srd-2024_spell_ensnaring-strike
              exhaustion: 2
              death_saves: {successes: 1, failures: 2}
              hit_dice:
                d10: {used: 1, total: 1}
        """.trimIndent())
        Edits.longRest(13)(pc)
        val s = Sheet.from(pc, Computed(hitPointMax = 13))
        assertEquals(13, s.hp)
        assertEquals(0, s.tempHp)
        assertEquals(0, s.slotsUsed[1])
        assertNull(s.concentration)
        assertEquals(1, s.exhaustion)
        assertEquals(0, s.deathFailures)
        @Suppress("UNCHECKED_CAST")
        val hd = ((pc["state"] as Map<String, Any?>)["hit_dice"] as Map<String, Map<String, Any?>>).getValue("d10")
        assertEquals(0, hd["used"])
    }
}
