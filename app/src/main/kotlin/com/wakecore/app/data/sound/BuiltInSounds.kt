package com.wakecore.app.data.sound

import com.wakecore.app.domain.model.SoundItem
import com.wakecore.app.domain.model.SoundSourceType

object BuiltInSounds {
    private fun raw(id: String, title: String): SoundItem {
        val meme = id.startsWith("meme_")
        return SoundItem(id, title, if (meme) "Meme" else "Clean", SoundSourceType.BUILTIN_RAW,
            rawResName = id, isMeme = meme)
    }

    private val catalog = listOf(
        raw("meme_vine_boom", "Vine Boom (Удар баса)"),
        raw("meme_mlg_airhorn", "MLG Airhorn (Тройной гудок)"),
        raw("meme_nuclear_siren", "Ядерная сирена (Red Alert)"),
        raw("meme_error_chaos", "Windows Error Chaos"),
        raw("meme_boss_panic", "8-bit Boss Panic"),
        raw("meme_nokia_overdrive", "Nokia Overdrive"),
        raw("meme_dialup_screech", "Dial-Up 56k Скрип"),
        raw("meme_metal_clang", "Металлическая труба (Metal Pipe)"),
        raw("clean_pulse_radar", "Pulse Radar (Минимал)"),
        raw("clean_morning_chime", "Morning Chime (Мягкий старт)"),
        raw("clean_tactical_beep", "Tactical Beep (Цифровой)"),
        raw("clean_sub_wakeup", "Kinetic Pulse (Ритм)"),
    )

    fun all(): List<SoundItem> = catalog
    fun memePack(): List<SoundItem> = catalog.filter { it.isMeme }
    fun cleanPack(): List<SoundItem> = catalog.filterNot { it.isMeme }
}
