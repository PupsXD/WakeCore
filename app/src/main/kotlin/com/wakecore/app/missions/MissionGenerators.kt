package com.wakecore.app.missions

import com.wakecore.app.domain.model.Difficulty
import kotlin.math.sqrt
import kotlin.random.Random

data class MathProblem(val expression: String, val answer: Int)

fun generateMathProblem(difficulty: Difficulty, random: Random = Random.Default): MathProblem =
    when (difficulty) {
        Difficulty.EASY -> {
            val a = random.nextInt(10, 50)
            val b = random.nextInt(10, 50)
            MathProblem("$a + $b", a + b)
        }
        Difficulty.MEDIUM -> {
            val a = random.nextInt(25, 100)
            val b = random.nextInt(25, 100)
            if (random.nextBoolean()) {
                val c = random.nextInt(25, 100)
                MathProblem("$a + $b − $c", a + b - c)
            } else {
                MathProblem("$a + $b", a + b)
            }
        }
        Difficulty.HARD -> {
            val a = random.nextInt(6, 16)
            val b = random.nextInt(4, 10)
            val c = random.nextInt(12, 66)
            MathProblem("$a × $b + $c", a * b + c)
        }
        Difficulty.BRUTAL -> {
            val a = random.nextInt(12, 20)
            val b = random.nextInt(6, 10)
            val c = random.nextInt(25, 71)
            val d = random.nextInt(15, 56)
            MathProblem("($a × $b) − $c + $d", a * b - c + d)
        }
    }

data class MemoryRound(val rows: Int, val cols: Int, val targetIndices: Set<Int>)

fun generateMemoryRound(difficulty: Difficulty, random: Random = Random.Default): MemoryRound {
    val (size, targets) = when (difficulty) {
        Difficulty.EASY -> 3 to 3
        Difficulty.MEDIUM -> 4 to 5
        Difficulty.HARD -> 4 to 7
        Difficulty.BRUTAL -> 5 to 9
    }
    return MemoryRound(size, size, (0 until size * size).shuffled(random).take(targets).toSet())
}

private val easyPhrases = listOf("Пора вставать", "Доброе утро", "Начинается день", "Открой окно")
private val mediumPhrases = listOf(
    "Утро начинается с движения",
    "Открой окно и вдохни глубже",
    "Сделай первый шаг к новому дню",
    "Стакан воды и можно начинать",
)
private const val CODE_LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ"
private const val CODE_DIGITS = "23456789"

fun generateTypingPrompt(
    difficulty: Difficulty,
    customPhrase: String? = null,
    random: Random = Random.Default,
): String {
    if (!customPhrase.isNullOrBlank()) {
        return customPhrase.trim().replace(Regex("\\s+"), " ")
    }
    return when (difficulty) {
        Difficulty.EASY -> easyPhrases.random(random)
        Difficulty.MEDIUM -> mediumPhrases.random(random)
        Difficulty.HARD, Difficulty.BRUTAL -> {
            val size = if (difficulty == Difficulty.HARD) 8 else 12
            List(size) { index ->
                when (index) {
                    0 -> CODE_LETTERS.random(random)
                    1 -> CODE_DIGITS.random(random)
                    else -> (CODE_LETTERS + CODE_DIGITS).random(random)
                }
            }.shuffled(random).joinToString("")
        }
    }
}

private fun String.isTypingCode(): Boolean =
    isNotEmpty() && all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' } &&
        any { it in '0'..'9' } && any { it !in '0'..'9' }

internal fun typingCaseSensitive(target: String, customPhrase: String? = null): Boolean =
    customPhrase.isNullOrBlank() && target.isTypingCode()

fun normalizeTypingCompare(input: String, target: String): Boolean =
    normalizeTypingCompare(input, target, typingCaseSensitive(target))

internal fun normalizeTypingCompare(input: String, target: String, caseSensitive: Boolean): Boolean {
    if (caseSensitive) return input == target
    return input.trim().equals(target.trim(), ignoreCase = true)
}

fun isTypingEditAllowed(previous: String, proposed: String): Boolean {
    val prefixLength = previous.commonPrefixWith(proposed).length
    val oldTail = previous.substring(prefixLength)
    val newTail = proposed.substring(prefixLength)
    val added = newTail.length - oldTail.commonSuffixWith(newTail).length
    return added <= 2
}

enum class StroopColor(val labelRu: String, val colorArgb: Long) {
    RED("КРАСНЫЙ", 0xFFE44A52),
    BLUE("СИНИЙ", 0xFF3788F8),
    GREEN("ЗЕЛЁНЫЙ", 0xFF229556),
    YELLOW("ЖЁЛТЫЙ", 0xFFB38700),
    PURPLE("ФИОЛЕТОВЫЙ", 0xFF9B5BDA),
}

data class StroopRound(
    val wordText: String,
    val inkColor: StroopColor,
    val askInkColor: Boolean,
    val options: List<StroopColor>,
    val correctOption: StroopColor,
    val timeLimitMs: Long,
)

fun generateStroopRound(difficulty: Difficulty, random: Random = Random.Default): StroopRound {
    val word = StroopColor.entries.random(random)
    val ink = StroopColor.entries.filter { it != word }.random(random)
    val askInk = difficulty == Difficulty.EASY || random.nextBoolean()
    val correct = if (askInk) ink else word
    val options = if (difficulty <= Difficulty.MEDIUM) {
        val omitted = StroopColor.entries.filter { it != word && it != ink }.random(random)
        StroopColor.entries.filter { it != omitted }.shuffled(random)
    } else {
        StroopColor.entries.shuffled(random)
    }
    val timeLimit = when (difficulty) {
        Difficulty.EASY -> 6_000L
        Difficulty.MEDIUM -> 4_500L
        Difficulty.HARD -> 3_300L
        Difficulty.BRUTAL -> 2_500L
    }
    return StroopRound(word.labelRu, ink, askInk, options, correct, timeLimit)
}

data class SchulteGrid(val size: Int, val numbers: List<Int>)

fun generateSchulteGrid(difficulty: Difficulty, random: Random = Random.Default): SchulteGrid {
    val size = when (difficulty) {
        Difficulty.EASY -> 3
        Difficulty.MEDIUM, Difficulty.HARD -> 4
        Difficulty.BRUTAL -> 5
    }
    return SchulteGrid(size, (1..size * size).shuffled(random))
}

private const val GRAVITY = 9.81f

class ShakeDetector(difficulty: Difficulty) {
    private val threshold = when (difficulty) {
        Difficulty.EASY -> 9.5f
        Difficulty.MEDIUM -> 12.5f
        Difficulty.HARD -> 15.5f
        Difficulty.BRUTAL -> 19.0f
    }
    private var lastShakeMs: Long? = null
    private var armed = true
    var count: Int = 0
        private set

    fun onSample(x: Float, y: Float, z: Float, timestampMs: Long): Boolean {
        val acceleration = sqrt(x * x + y * y + z * z) - GRAVITY
        if (!acceleration.isFinite()) return false
        if (acceleration < threshold * 0.55f) armed = true
        if (acceleration < threshold || !armed) return false
        armed = false
        if (lastShakeMs?.let { timestampMs - it < 220L } == true) return false
        lastShakeMs = timestampMs
        count++
        return true
    }
}

class SquatStepDetector(difficulty: Difficulty) {
    private val threshold = when (difficulty) {
        Difficulty.EASY -> 0.55f
        Difficulty.MEDIUM -> 0.75f
        Difficulty.HARD -> 0.95f
        Difficulty.BRUTAL -> 1.15f
    }
    private var gravityX = 0f
    private var gravityY = 0f
    private var gravityZ = GRAVITY
    private var vertical = 0f
    private var lastSampleMs: Long? = null
    private var downSinceMs: Long? = null
    private var lastUpMs: Long? = null
    private var lastRepMs: Long? = null
    val expectsUp: Boolean get() = downSinceMs != null
    var count: Int = 0
        private set

    fun onSample(x: Float, y: Float, z: Float, timestampMs: Long): Boolean {
        val magnitude = sqrt(x * x + y * y + z * z)
        if (!magnitude.isFinite()) return false
        val previous = lastSampleMs
        if (previous != null && timestampMs <= previous) return false
        lastSampleMs = timestampMs
        if (previous == null || timestampMs - previous > 350L) {
            if (magnitude in 7f..13f) {
                gravityX = x
                gravityY = y
                gravityZ = z
            }
            vertical = 0f
            downSinceMs = null
            lastUpMs = null
            return false
        }

        val elapsed = (timestampMs - previous).toFloat()
        val gravityLength = sqrt(gravityX * gravityX + gravityY * gravityY + gravityZ * gravityZ)
        val projected = (x * gravityX + y * gravityY + z * gravityZ) / gravityLength
        val smoothing = elapsed / (elapsed + 65f)
        vertical += smoothing * (projected - gravityLength - vertical)
        if (magnitude in 7f..13f) {
            val drift = elapsed / (elapsed + 1_250f)
            gravityX += drift * (x - gravityX)
            gravityY += drift * (y - gravityY)
            gravityZ += drift * (z - gravityZ)
        }

        val down = downSinceMs
        if (down == null || timestampMs - down > 3_500L) {
            downSinceMs = timestampMs.takeIf { vertical <= -threshold }
            lastUpMs = null
            return false
        }

        if (vertical >= threshold) lastUpMs = timestampMs
        val up = lastUpMs ?: return false
        if (timestampMs - down < 450L || timestampMs - up > 120L || vertical < -threshold) return false
        if (lastRepMs?.let { timestampMs - it < 450L } == true) return false
        downSinceMs = null
        lastUpMs = null
        lastRepMs = timestampMs
        count++
        return true
    }
}

