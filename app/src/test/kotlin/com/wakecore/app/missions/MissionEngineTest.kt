package com.wakecore.app.missions

import com.wakecore.app.domain.model.Difficulty
import com.wakecore.app.domain.model.MissionConfig
import com.wakecore.app.domain.model.MissionType
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MissionEngineTest {
    @Test
    fun catalogProvidesRussianMetadataAndValidDefaults() {
        assertEquals(listOf("Лёгкий", "Средний", "Сложный", "Брутальный"), Difficulty.entries.map { it.labelRu })
        assertEquals(MissionType.entries.size, MissionType.entries.map { it.titleRu }.toSet().size)
        MissionType.entries.forEach { type ->
            assertTrue(type.titleRu.isNotBlank())
            assertTrue(type.shortDescRu.isNotBlank())
            assertTrue(type.unitLabelRu.isNotBlank())
            Difficulty.entries.forEach { assertTrue(type.defaultCount(it) in type.countRange) }
        }
    }

    @Test
    fun chainProgressesAndAccumulatesStatsExactlyOncePerMission() {
        val missions = listOf(MissionConfig("shake", MissionType.SHAKE), MissionConfig("squat", MissionType.SQUATS))
        val chain = MissionChainController(missions)
        assertEquals(2, chain.totalCount)
        assertEquals(missions[0], chain.currentMission)
        assertFalse(chain.completeCurrent(MissionCompletionStats(stepsLogged = 2)))
        assertEquals(1, chain.currentIndex)
        assertEquals(missions[1], chain.currentMission)
        assertTrue(chain.completeCurrent(MissionCompletionStats(squatsLogged = 8, stepsLogged = 3)))
        assertTrue(chain.isComplete)
        assertEquals(2, chain.currentIndex)
        assertNull(chain.currentMission)
        assertTrue(chain.completeCurrent(MissionCompletionStats(20, 20)))
        assertEquals(MissionCompletionStats(8, 5), chain.accumulatedStats)
    }

    @Test
    fun chainStartsCompleteWhenEmpty() {
        val chain = MissionChainController(emptyList())
        assertEquals(0, chain.totalCount)
        assertNull(chain.currentMission)
        assertTrue(chain.isComplete)
        assertTrue(chain.completeCurrent(MissionCompletionStats(1, 1)))
        assertEquals(MissionCompletionStats(), chain.accumulatedStats)
    }

    @Test
    fun chainResumesAtStoredIndexAndClampsInvalidIndices() {
        val missions = listOf(MissionConfig("math", MissionType.MATH), MissionConfig("memory", MissionType.MEMORY_TILES))
        assertEquals(missions[1], MissionChainController(missions, 1).currentMission)
        assertEquals(0, MissionChainController(missions, -5).currentIndex)
        assertTrue(MissionChainController(missions, 10).isComplete)
    }

    @Test
    fun easyMathAddsTwoTwoDigitNumbers() {
        verifyMath(Difficulty.EASY, listOf(10..49, 10..49), "[0-9]+ \\+ [0-9]+")
    }

    @Test
    fun mediumMathGeneratesBothVariantsAndNegativeAnswers() {
        val problems = verifyMath(Difficulty.MEDIUM, List(3) { 25..99 }, "[0-9]+ \\+ [0-9]+( − [0-9]+)?")
        assertTrue(problems.any { '−' !in it.expression })
        assertTrue(problems.any { '−' in it.expression })
        assertTrue(problems.any { it.answer < 0 })
    }

    @Test
    fun hardMathUsesMultiplicationBeforeAdding() {
        verifyMath(Difficulty.HARD, listOf(6..15, 4..9, 12..65), "[0-9]+ × [0-9]+ \\+ [0-9]+")
    }

    @Test
    fun brutalMathSubtractsAndAddsAfterParenthesizedMultiplication() {
        verifyMath(
            Difficulty.BRUTAL, listOf(12..19, 6..9, 25..70, 15..55),
            "\\([0-9]+ × [0-9]+\\) − [0-9]+ \\+ [0-9]+",
        )
    }

    private fun verifyMath(difficulty: Difficulty, ranges: List<IntRange>, shape: String): List<MathProblem> {
        val random = Random(31)
        val format = Regex(shape)
        val number = Regex("[0-9]+")
        val product = Regex("\\(?([0-9]+) × ([0-9]+)\\)?")
        return List(300) {
            generateMathProblem(difficulty, random).also { problem ->
                assertTrue(problem.expression, format.matches(problem.expression))
                val operands = number.findAll(problem.expression).map { it.value.toInt() }.toList()
                operands.forEachIndexed { index, value -> assertTrue(value in ranges[index]) }
                val simplified = product.replace(problem.expression) { match ->
                    (match.groupValues[1].toInt() * match.groupValues[2].toInt()).toString()
                }
                val expected = simplified.replace(" − ", " + -").split(" + ").sumOf(String::toInt)
                assertEquals(problem.expression, expected, problem.answer)
            }
        }
    }

    @Test
    fun memoryTargetsAreUniqueWithinEachDifficultyGrid() {
        val dimensions = listOf(3 to 3, 4 to 5, 4 to 7, 5 to 9)
        Difficulty.entries.zip(dimensions).forEach { (difficulty, dimension) ->
            val (size, targets) = dimension
            val random = Random(78)
            repeat(40) {
                val round = generateMemoryRound(difficulty, random)
                assertEquals(size, round.rows)
                assertEquals(size, round.cols)
                assertEquals(targets, round.targetIndices.size)
                assertTrue(round.targetIndices.all { it in 0 until size * size })
            }
        }
    }

    @Test
    fun seededGeneratorsAreReproducible() {
        Difficulty.entries.forEach { difficulty ->
            assertEquals(generateMathProblem(difficulty, Random(1)), generateMathProblem(difficulty, Random(1)))
            assertEquals(generateMemoryRound(difficulty, Random(2)), generateMemoryRound(difficulty, Random(2)))
            assertEquals(generateTypingPrompt(difficulty, null, Random(3)), generateTypingPrompt(difficulty, null, Random(3)))
            assertEquals(generateStroopRound(difficulty, Random(4)), generateStroopRound(difficulty, Random(4)))
            assertEquals(generateSchulteGrid(difficulty, Random(5)), generateSchulteGrid(difficulty, Random(5)))
        }
    }

    @Test
    fun stroopConflictsAndCorrectOptionMatchThePrompt() {
        val random = Random(45)
        var previousLimit = Long.MAX_VALUE
        Difficulty.entries.forEach { difficulty ->
            val rounds = List(60) { generateStroopRound(difficulty, random) }
            val optionCount = if (difficulty <= Difficulty.MEDIUM) 4 else 5
            assertTrue(rounds.first().timeLimitMs in 1 until previousLimit)
            previousLimit = rounds.first().timeLimitMs
            rounds.forEach { round ->
                val word = StroopColor.entries.single { it.labelRu == round.wordText }
                assertNotEquals(word, round.inkColor)
                assertEquals(optionCount, round.options.size)
                assertEquals(optionCount, round.options.toSet().size)
                assertEquals(if (round.askInkColor) round.inkColor else word, round.correctOption)
                assertTrue(word in round.options && round.inkColor in round.options)
            }
            if (difficulty != Difficulty.EASY) {
                assertTrue(rounds.any { it.askInkColor })
                assertTrue(rounds.any { !it.askInkColor })
            }
        }
    }

    @Test
    fun schulteGridsContainEveryNumberExactlyOnce() {
        Difficulty.entries.zip(listOf(3, 4, 4, 5)).forEach { (difficulty, size) ->
            val random = Random(90)
            val grids = List(10) { generateSchulteGrid(difficulty, random) }
            assertTrue(grids.distinct().size > 1)
            grids.forEach { grid ->
                assertEquals(size, grid.size)
                assertEquals((1..size * size).toList(), grid.numbers.sorted())
            }
        }
    }

    @Test
    fun shakesFilterGravityAndRespectEachThreshold() {
        val thresholds = listOf(9.5f, 12.5f, 15.5f, 19.0f)
        Difficulty.entries.zip(thresholds).forEach { (difficulty, threshold) ->
            val detector = ShakeDetector(difficulty)
            assertFalse(detector.onSample(9.81f, 0f, 0f, 0))
            assertFalse(detector.onSample(0f, 9.81f + threshold - 0.1f, 0f, 300))
            assertTrue(detector.onSample(0f, 0f, 9.81f + threshold + 0.1f, 600))
            assertEquals(1, detector.count)
        }
    }

    @Test
    fun shakeRequiresReleaseAndRejectsPeaksWithinDebounce() {
        val detector = ShakeDetector(Difficulty.MEDIUM)
        assertTrue(detector.onSample(0f, 0f, 26f, 0))
        assertFalse(detector.onSample(0f, 0f, 26f, 100))
        assertFalse(detector.onSample(0f, 0f, 9.81f, 150))
        assertFalse(detector.onSample(0f, 0f, 26f, 219))
        assertFalse(detector.onSample(0f, 0f, 26f, 500))
        assertFalse(detector.onSample(0f, 0f, 9.81f, 510))
        assertTrue(detector.onSample(0f, 0f, 26f, 530))
        assertEquals(2, detector.count)
    }

    @Test
    fun squatCountsCompleteCyclesWithThePhoneInTwoOrientations() {
        Difficulty.entries.forEach { difficulty ->
            for (horizontal in listOf(false, true)) {
                val detector = SquatStepDetector(difficulty)
                var time = 0L
                fun sample(value: Float, frames: Int) {
                    repeat(frames) {
                        if (horizontal) detector.onSample(0f, value, 0f, time)
                        else detector.onSample(0f, 0f, value, time)
                        time += 20
                    }
                }
                sample(9.81f, 20)
                repeat(2) { rep ->
                    sample(7f, 8)
                    assertTrue(detector.expectsUp)
                    assertEquals(rep, detector.count)
                    sample(9.81f, 23)
                    sample(13f, 9)
                    assertFalse(detector.expectsUp)
                    assertEquals(rep + 1, detector.count)
                    sample(9.81f, 30)
                }
            }
        }
    }

    @Test
    fun squatRejectsStationaryJitterAndStaleOrPrematureCycles() {
        val detector = SquatStepDetector(Difficulty.EASY)
        repeat(70) { index ->
            assertFalse(detector.onSample(0f, 0f, if (index % 2 == 0) 10.1f else 9.5f, index * 20L))
        }
        repeat(7) { index -> assertFalse(detector.onSample(0f, 0f, 6.8f, 1_400 + index * 20L)) }
        repeat(6) { index -> assertFalse(detector.onSample(0f, 0f, 12.7f, 1_540 + index * 20L)) }
        repeat(30) { index -> assertFalse(detector.onSample(0f, 0f, 9.81f, 1_660 + index * 20L)) }
        repeat(12) { index -> assertFalse(detector.onSample(0f, 0f, 12.7f, 3_000 + index * 20L)) }
        assertEquals(0, detector.count)
    }

    @Test
    fun typingCustomPhraseWinsAndCodesStayCaseSensitive() {
        val custom = generateTypingPrompt(Difficulty.BRUTAL, "  Доброе\n утро! ", Random(15))
        assertEquals("Доброе утро!", custom)
        assertTrue(normalizeTypingCompare(" ДОБРОЕ УТРО! ", custom))
        assertFalse(normalizeTypingCompare("Доброе утро", custom))
        assertFalse(typingCaseSensitive("Room2", "Room2"))
        listOf(Difficulty.HARD to 8, Difficulty.BRUTAL to 12).forEach { (difficulty, length) ->
            val code = generateTypingPrompt(difficulty, " ", Random(6))
            assertEquals(length, code.length)
            assertTrue(code.any(Char::isDigit))
            assertTrue(code.any(Char::isLetter))
            assertTrue(normalizeTypingCompare(code, code))
            assertFalse(normalizeTypingCompare(code.lowercase(), code))
            assertFalse(normalizeTypingCompare(" $code", code))
        }
    }

    @Test
    fun typingRejectsBulkInsertionsEvenWhenReplacingSelectedText() {
        assertTrue(isTypingEditAllowed("", "Пр"))
        assertTrue(isTypingEditAllowed("Пивет", "Привет"))
        assertTrue(isTypingEditAllowed("Привет", "П"))
        assertTrue(isTypingEditAllowed("АБХГ", "АБЮЯГ"))
        assertFalse(isTypingEditAllowed("", "Привет"))
        assertFalse(isTypingEditAllowed("АБХХХГ", "АБЮЯЭГ"))
        assertFalse(isTypingEditAllowed("АБВГДЕ", "ПРИВ"))
    }
}

