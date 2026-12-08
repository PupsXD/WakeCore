package com.wakecore.app.data.sound

import com.wakecore.app.domain.model.SoundSourceType
import org.junit.Assert.*
import org.junit.Test

class MyInstantsParserTest {
    private fun instant(file: String, title: String) = """
        <div class="instant">
          <div class="circle"><button class="small-button" onclick="play('/media/sounds/$file.mp3', this, false)"></button></div>
          <a href="/ru/instant/example/" class="instant-link link-secondary">$title</a>
        </div>
    """.trimIndent()

    @Test fun parsesMultipleButtonsAndKeepsCyrillic() {
        val sounds = MyInstantsParser.parseHtml(instant("boom", "  Удар баса  ") + instant("bruh", "Брух"), "Мемы")
        assertEquals(listOf("Удар баса", "Брух"), sounds.map { it.title })
        assertEquals("https://www.myinstants.com/media/sounds/boom.mp3", sounds.first().mp3Url)
        assertTrue(sounds.all { it.category == "Мемы" })
    }

    @Test fun parsesRussianTrendingMarkupWithSiblingLoader() {
        val html = """
            <div class="instant">
            <div class="circle small-button-background" style="background-color:#FFCE23;"></div>
            <button class="small-button" onclick="play('/media/sounds/kto-pchelok-uvazhaet.mp3', 'loader-601186', 'kto-pchelok-uvazhaet-98869')" title="Воспроизвести звук Кто пчелок уважает" type="button"></button>
            <div id="loader-601186" class="loader"></div>
            <div class="small-button-shadow"></div>
            <a href="/ru/instant/kto-pchelok-uvazhaet-98869/" class="instant-link link-secondary">Кто пчелок уважает</a>
            </div>
        """.trimIndent()
        val sound = MyInstantsParser.parseHtml(html).single()
        assertEquals("Кто пчелок уважает", sound.title)
        assertEquals("https://www.myinstants.com/media/sounds/kto-pchelok-uvazhaet.mp3", sound.mp3Url)
    }

    @Test fun decodesNamedDecimalAndHexEntitiesOnce() {
        val html = instant("x", "A &amp; B &#39;&#x27; &quot;Q&quot; &lt;3 &#128512; &amp;amp;")
        assertEquals("A & B '' \"Q\" <3 😀 &amp;", MyInstantsParser.parseHtml(html).single().title)
    }

    @Test fun deduplicatesByUrlAndKeepsStableIdAcrossSearches() {
        val first = instant("a", "Первый")
        val results = MyInstantsParser.parseHtml(first + instant("a", "Другой") + instant("b", "Первый"))
        assertEquals(2, results.size)
        assertEquals("Первый", results.first().title)
        assertNotEquals(results.first().id, results.last().id)
        assertEquals(results.first().id, MyInstantsParser.parseHtml(first, "Игры").single().id)
    }

    @Test fun handlesEmptyOrBrokenMarkup() {
        listOf("", "<div", "<button onclick=\"play('/media/sounds/alone.mp3', this)\">",
            instant("empty", "   ")).forEach { assertTrue(MyInstantsParser.parseHtml(it).isEmpty()) }
    }

    @Test fun missingTitleDoesNotBorrowFromNextCard() {
        val html = instant("untitled", "X").replace("instant-link", "other") +
            instant("silent", "Wrong").replace("onclick=\"play(", "onclick=\"other(") + instant("ok", "Right")
        assertEquals(listOf("Right"), MyInstantsParser.parseHtml(html).map { it.title })
    }

    @Test fun supportsNestedLabelsAndInvalidNumericEntities() {
        assertEquals("Metal Pipe &#999999999999;", MyInstantsParser.parseHtml(
            instant("pipe", "Metal&nbsp;<b>Pipe</b> &#999999999999;")).single().title)
    }

    @Test fun builtInPacksCoverAllTwelveResources() {
        val all = BuiltInSounds.all()
        assertEquals(12, all.size)
        assertEquals(12, all.map { it.id }.distinct().size)
        assertEquals(8, BuiltInSounds.memePack().size)
        assertEquals(4, BuiltInSounds.cleanPack().size)
        assertEquals(all, BuiltInSounds.memePack() + BuiltInSounds.cleanPack())
        assertTrue(all.all { it.id == it.rawResName && it.sourceType == SoundSourceType.BUILTIN_RAW })
    }
}
