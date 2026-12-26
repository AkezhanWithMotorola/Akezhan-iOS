package com.lormusic.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LorraineTest {
    private fun check(vararg cases: Pair<String, Command>) = cases.forEach { (text, command) -> assertEquals(text, command, localCommand(text)) }

    @Test fun `orders to the player need no server`() = check(
        "Поставь на паузу" to Command("pause"), "стоп!" to Command("pause"), "Pause the music, please" to Command("pause"),
        "Продолжай" to Command("resume"), "включи музыку" to Command("resume"), "play" to Command("resume"),
        "следующий трек" to Command("next"), "Включи следующую песню" to Command("next"), "skip this song" to Command("next"), "келесі ән" to Command("next"),
        "предыдущая песня" to Command("previous"), "Что сейчас играет?" to Command("current"), "что играет" to Command("current"), "What's playing?" to Command("current"),
        "Добавь эту песню в избранное" to Command("favorite"), "перемешай треки" to Command("shuffle"),
    )

    @Test fun `songs and timers keep their argument`() = check(
        "Включи Rammstein" to Command("play", "rammstein"), "Поставь песню Кукла колдуна, пожалуйста" to Command("play", "кукла колдуна"),
        "play some Daft Punk" to Command("play", "daft punk"), "Moldanazar әнін қос" to Command("play", "moldanazar"),
        "Таймер сна на 20 минут" to Command("sleep", "20"), "выключи музыку через 1 час" to Command("sleep", "60"), "sleep timer 45 min" to Command("sleep", "45"),
        "30 минуттан кейін өшір" to Command("sleep", "30"), "выключи таймер сна" to Command("sleep", "0"),
        "Создай плейлист из песен Кино" to Command("playlist", "Кино"), "Открой Liquid Glass" to Command("glass"),
    )

    @Test fun `the radio is Lorraine's`() = check(
        "Включи радио" to Command("radio", "on"), "запусти Радио Акежана!" to Command("radio", "on"), "turn on the radio" to Command("radio", "on"), "Выключи радио" to Command("radio", "off"),
        "Закажи песню Группа крови" to Command("order", "группа крови"), "закажи на радио что-нибудь для танцев, пожалуйста" to Command("order", "что-нибудь для танцев"), "Закажи Life Goes On на радио" to Command("order", "life goes on"),
        "Поставь радио Тапок" to Command("play", "радио тапок"),
    )

    @Test fun `questions go to the model`() = check(
        *listOf("Почему музыка останавливается?", "Расскажи о группе Кино", "Что значит эта песня?", "Hello", "How do I pause a video?",
            "Включи тёмную тему", "Как играть на гитаре?", "Привет", "What is jazz?", "Напиши файл с таймером на Python").map { it to Command("chat") }.toTypedArray()
    )

    @Test fun `the best match comes first`() {
        val songs = listOf("Cry Baby" to "The Neighbourhood", "Baby" to "Someone", "Prey" to "The Neighbourhood", "Ещё" to "Кино")
        fun find(query: String) = bestMatches(query, songs, { it.first }, { it.second }).map { it.first }
        assertEquals(listOf("Baby", "Cry Baby"), find("baby"))
        assertEquals(listOf("Prey"), find("neighbourhood prey"))
        assertEquals(listOf("Ещё"), find("еще кино"))
        assertTrue(find("nothing").isEmpty())
        assertTrue(find("?!").isEmpty())
    }

    @Test fun `every reply exists in every language`() {
        for (language in listOf("ru", "kk", "uk", "de", "pl", "en"))
            for (line in listOf("play", "missing", "pause", "resume", "current", "silence", "favorite", "liked", "shuffled", "ordered", "sleep", "awake")) {
                val said = commandReply(language, line, "100% \$1")
                assertTrue(said.isNotBlank())
                assertEquals(line in listOf("play", "missing", "current", "favorite", "liked", "sleep"), "100% \$1" in said)
            }
    }

    @Test fun `an answer is read in every shape models give it`() {
        assertEquals(Command("chat", "", "Hi"), readCommand("```json\n{\"action\":\"chat\",\"reply\":\"Hi\"}\n```"))
        assertEquals(Command("play", "Kino", ""), readCommand("{\"action\":\"play\",\"argument\":\"Kino\"}"))
        assertEquals(Command("chat", "", "Just text"), readCommand("Just text"))
        fun envelope(content: String) = JSONObject("{\"choices\":[{\"message\":{\"content\":$content}}]}")
        assertEquals("Yes", answerText(envelope("\"<think>hm\\nhm</think> Yes\"")))
        for (empty in listOf("null", "\"\"", "\"<think>only</think>\"")) assertThrows(LorraineFailure::class.java) { answerText(envelope(empty)) }
        assertThrows(LorraineFailure::class.java) { answerText(JSONObject("{}")) }
    }

    @Test fun `models are found in the list of the service`() {
        assertEquals("openai/gpt-oss-120b" to "meta-llama/llama-4-scout", LorraineService.GROQ.pick(listOf("whisper-large-v3", "openai/gpt-oss-20b", "meta-llama/llama-4-scout", "openai/gpt-oss-120b")))
        assertEquals("gemini-3.8-flash" to "gemini-3.8-flash", LorraineService.GEMINI.pick(listOf("models/gemini-3.6-flash", "models/gemini-3.8-flash", "models/gemini-3.8-flash-lite", "models/gemini-9-pro")))
        assertEquals(null to null, LorraineService.GROQ.pick(emptyList()))
    }

    @Test fun `failures are told apart and the key stays secret`() {
        assertEquals(LorraineFailure.Reason.KEY, failureOf(401, false).reason)
        assertEquals(LorraineFailure.Reason.BUSY, failureOf(429, true).reason)
        assertEquals(LorraineFailure.Reason.PICTURE, failureOf(413, true).reason)
        assertEquals(LorraineFailure.Reason.MODEL, failureOf(404, false).reason)
        assertEquals(LorraineFailure.Reason.SERVER, failureOf(530, true).reason)
        assertFalse("secret" in LorraineLink("https://a", "secret", "m", null, null).toString())
    }
}
