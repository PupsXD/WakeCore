package com.wakecore.app.missions

import com.wakecore.app.domain.model.Difficulty
import com.wakecore.app.domain.model.MissionConfig
import com.wakecore.app.domain.model.MissionType

class MissionMetadata internal constructor(
    val titleRu: String,
    val shortDescRu: String,
    val countRange: IntRange,
    val unitLabelRu: String,
    private val counts: List<Int>,
) {
    fun defaultCount(difficulty: Difficulty): Int = counts[difficulty.ordinal]
}

object MissionCatalog {
    private val entries = mapOf(
        MissionType.MATH to MissionMetadata(
            "Математика", "Решите примеры в уме.", 1..20, "Примеры", listOf(2, 3, 5, 5),
        ),
        MissionType.MEMORY_TILES to MissionMetadata(
            "Плитки памяти", "Запомните и отметьте подсвеченные клетки.", 1..10, "Раунды", listOf(2, 3, 4, 5),
        ),
        MissionType.SHAKE to MissionMetadata(
            "Тряска", "Встряхните телефон нужное число раз.", 1..100, "Встряхивания", listOf(15, 25, 35, 50),
        ),
        MissionType.SQUATS to MissionMetadata(
            "Приседания", "Держите телефон перед собой и приседайте.", 1..50, "Повторения", listOf(5, 10, 15, 20),
        ),
        MissionType.TYPING to MissionMetadata(
            "Набор текста", "Наберите фразы или коды с экрана.", 1..10, "Фразы", listOf(1, 2, 3, 4),
        ),
        MissionType.BARCODE to MissionMetadata(
            "Штрихкод", "Наведите камеру на штрихкод или QR-код.", 1..1, "Сканирование", listOf(1, 1, 1, 1),
        ),
        MissionType.STROOP to MissionMetadata(
            "Струп-тест", "Выбирайте цвет текста или слово по подсказке.", 1..20, "Раунды", listOf(3, 5, 7, 10),
        ),
        MissionType.SCHULTE to MissionMetadata(
            "Таблица Шульте", "Нажимайте числа по порядку.", 1..5, "Таблицы", listOf(1, 1, 2, 2),
        ),
    )

    operator fun get(type: MissionType): MissionMetadata = entries.getValue(type)
}

val MissionType.titleRu: String get() = MissionCatalog[this].titleRu
val MissionType.shortDescRu: String get() = MissionCatalog[this].shortDescRu
val MissionType.countRange: IntRange get() = MissionCatalog[this].countRange
val MissionType.unitLabelRu: String get() = MissionCatalog[this].unitLabelRu
fun MissionType.defaultCount(difficulty: Difficulty): Int = MissionCatalog[this].defaultCount(difficulty)

val Difficulty.labelRu: String
    get() = when (this) {
        Difficulty.EASY -> "Лёгкий"
        Difficulty.MEDIUM -> "Средний"
        Difficulty.HARD -> "Сложный"
        Difficulty.BRUTAL -> "Брутальный"
    }

data class MissionCompletionStats(val squatsLogged: Int = 0, val stepsLogged: Int = 0)

class MissionChainController(missions: List<MissionConfig>, initialIndex: Int = 0) {
    val missions: List<MissionConfig> = missions.toList()
    val totalCount: Int get() = missions.size
    var currentIndex: Int = initialIndex.coerceIn(0, totalCount)
        private set
    val currentMission: MissionConfig? get() = missions.getOrNull(currentIndex)
    val isComplete: Boolean get() = currentIndex == totalCount
    var accumulatedStats = MissionCompletionStats()
        private set

    fun completeCurrent(stats: MissionCompletionStats = MissionCompletionStats()): Boolean {
        if (isComplete) return true
        accumulatedStats = MissionCompletionStats(
            squatsLogged = accumulatedStats.squatsLogged + stats.squatsLogged,
            stepsLogged = accumulatedStats.stepsLogged + stats.stepsLogged,
        )
        currentIndex++
        return isComplete
    }
}

