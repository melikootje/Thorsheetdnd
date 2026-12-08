package dev.luniko.thorsheet.dice

import java.security.SecureRandom

enum class Advantage { NORMAL, ADVANTAGE, DISADVANTAGE }

/** One die on the tray. [dropped] is the lower/higher d20 set aside by advantage/disadvantage. */
data class Face(val sides: Int, val value: Int, val dropped: Boolean = false)

data class Roll(
    val label: String,
    val expression: String,
    val total: Int,
    val detail: String,
    /** Natural d20 kept, when the roll was a d20 test. */
    val natural: Int? = null,
    val faces: List<Face> = emptyList(),
    val modifier: Int = 0,
    val time: Long = System.currentTimeMillis(),
) {
    val isCrit get() = natural == 20
    val isFumble get() = natural == 1
}

/** Dice notation: "1d20+5", "2d6+3", "d8", "4d6-1", "1d6+1d4+2". */
object Dice {
    private val rng = SecureRandom()
    private val term = Regex("""([+-]?)\s*(?:(\d*)d(\d+)|(\d+))""", RegexOption.IGNORE_CASE)

    val TRAY = listOf(4, 6, 8, 10, 12, 20, 100)

    fun die(sides: Int) = rng.nextInt(sides) + 1

    fun d20Test(label: String, modifier: Int, adv: Advantage): Roll {
        val a = die(20)
        val b = die(20)
        val kept = when (adv) {
            Advantage.NORMAL -> a
            Advantage.ADVANTAGE -> maxOf(a, b)
            Advantage.DISADVANTAGE -> minOf(a, b)
        }
        val faces = if (adv == Advantage.NORMAL) listOf(Face(20, a)) else {
            val keepFirst = kept == a
            listOf(Face(20, a, dropped = !keepFirst), Face(20, b, dropped = keepFirst))
        }
        val dice = if (adv == Advantage.NORMAL) "$a" else "$a, $b → $kept"
        val tag = when (adv) { Advantage.ADVANTAGE -> " (adv)"; Advantage.DISADVANTAGE -> " (dis)"; else -> "" }
        return Roll(label + tag, "1d20${signedOrEmpty(modifier)}", kept + modifier, "[$dice]${signedOrEmpty(modifier)}",
            natural = kept, faces = faces, modifier = modifier)
    }

    /**
     * Rolls a pool built on the tray: dice by sides plus a flat modifier. A pool that is a single
     * d20 is a d20 test, so advantage, crits and fumbles apply.
     */
    fun pool(dice: Map<Int, Int>, modifier: Int, adv: Advantage, label: String? = null): Roll {
        val counts = dice.filterValues { it > 0 }.toSortedMap()
        val notation = notation(counts, modifier)
        if (counts == sortedMapOf(20 to 1)) return d20Test(label ?: notation, modifier, adv)
        val faces = counts.flatMap { (sides, n) -> List(n) { Face(sides, die(sides)) } }
        val total = faces.sumOf { it.value } + modifier
        val detail = faces.joinToString("+", "[", "]") { "${it.value}" } + signedOrEmpty(modifier)
        return Roll(label ?: notation, notation, total, detail, faces = faces, modifier = modifier)
    }

    fun roll(label: String, expression: String, critical: Boolean = false): Roll {
        var total = 0
        var modifier = 0
        val faces = mutableListOf<Face>()
        val parts = mutableListOf<String>()
        val clean = expression.replace(" ", "")
        var matched = 0
        for (m in term.findAll(clean)) {
            matched += m.value.length
            val sign = if (m.groupValues[1] == "-") -1 else 1
            if (m.groupValues[3].isNotEmpty()) {
                // A critical hit rolls every damage die twice.
                val count = m.groupValues[2].ifEmpty { "1" }.toInt().coerceIn(1, 100) * (if (critical) 2 else 1)
                val sides = m.groupValues[3].toInt().coerceIn(2, 1000)
                val rolled = List(count) { die(sides) }
                faces += rolled.map { Face(sides, it) }
                total += sign * rolled.sum()
                parts += (if (sign < 0) "-" else "") + rolled.joinToString("+", "[", "]")
            } else {
                val n = m.groupValues[4].toInt()
                total += sign * n
                modifier += sign * n
                parts += (if (sign < 0) "-" else "+") + n
            }
        }
        require(matched == clean.length && matched > 0) { "Can't read \"$expression\"" }
        return Roll(if (critical) "$label (crit)" else label, clean, total, parts.joinToString(" "),
            faces = faces, modifier = modifier)
    }

    fun notation(dice: Map<Int, Int>, modifier: Int): String {
        val d = dice.filterValues { it > 0 }.toSortedMap(compareByDescending { it })
            .entries.joinToString(" + ") { (s, n) -> "${n}d$s" }
        return when {
            d.isEmpty() -> signed(modifier)
            modifier == 0 -> d
            else -> d + " " + (if (modifier > 0) "+ $modifier" else "− ${-modifier}")
        }
    }

    fun signed(n: Int) = if (n >= 0) "+$n" else "$n"
    private fun signedOrEmpty(n: Int) = if (n == 0) "" else signed(n)
}
