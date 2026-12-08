package dev.luniko.thorsheet.dice

import java.security.SecureRandom

enum class Advantage { NORMAL, ADVANTAGE, DISADVANTAGE }

data class Roll(
    val label: String,
    val expression: String,
    val total: Int,
    val detail: String,
    /** Natural d20 kept, when the roll was a d20 test. */
    val natural: Int? = null,
    val time: Long = System.currentTimeMillis(),
) {
    val isCrit get() = natural == 20
    val isFumble get() = natural == 1
}

/** Dice notation: "1d20+5", "2d6+3", "d8", "4d6-1", "1d6+1d4+2". */
object Dice {
    private val rng = SecureRandom()
    private val term = Regex("""([+-]?)\s*(?:(\d*)d(\d+)|(\d+))""", RegexOption.IGNORE_CASE)

    fun die(sides: Int) = rng.nextInt(sides) + 1

    fun d20Test(label: String, modifier: Int, adv: Advantage): Roll {
        val a = die(20)
        val b = die(20)
        val kept = when (adv) {
            Advantage.NORMAL -> a
            Advantage.ADVANTAGE -> maxOf(a, b)
            Advantage.DISADVANTAGE -> minOf(a, b)
        }
        val dice = if (adv == Advantage.NORMAL) "$a" else "$a, $b → $kept"
        val tag = when (adv) { Advantage.ADVANTAGE -> " (adv)"; Advantage.DISADVANTAGE -> " (dis)"; else -> "" }
        return Roll(label + tag, "1d20${signed(modifier)}", kept + modifier, "[$dice]${signed(modifier)}", natural = kept)
    }

    fun roll(label: String, expression: String): Roll {
        var total = 0
        val parts = mutableListOf<String>()
        val clean = expression.replace(" ", "")
        var matched = 0
        for (m in term.findAll(clean)) {
            matched += m.value.length
            val sign = if (m.groupValues[1] == "-") -1 else 1
            if (m.groupValues[3].isNotEmpty()) {
                val count = m.groupValues[2].ifEmpty { "1" }.toInt().coerceIn(1, 100)
                val sides = m.groupValues[3].toInt().coerceIn(2, 1000)
                val faces = List(count) { die(sides) }
                total += sign * faces.sum()
                parts += (if (sign < 0) "-" else "") + faces.joinToString("+", "[", "]")
            } else {
                val n = m.groupValues[4].toInt()
                total += sign * n
                parts += (if (sign < 0) "-" else "+") + n
            }
        }
        require(matched == clean.length && matched > 0) { "Can't read \"$expression\"" }
        return Roll(label, clean, total, parts.joinToString(" "))
    }

    fun signed(n: Int) = if (n >= 0) "+$n" else "$n"
}
