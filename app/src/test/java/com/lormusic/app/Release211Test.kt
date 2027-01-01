package com.lormusic.app

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.lormusic.app.data.AudioFormats
import com.lormusic.app.data.SoundCloudRepository
import com.lormusic.app.data.SoundCloudTransport
import com.lormusic.app.model.LyricLine
import com.lormusic.app.model.LyricSpan
import com.lormusic.app.service.Step
import com.lormusic.app.service.stepFor
import com.akezhan.ui.Main.litLetters
import java.net.ServerSocket
import java.util.Collections
import kotlin.concurrent.thread
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Release211Test {
    private fun form(url: String, protocol: String, mime: String, snipped: Boolean = false) = """{"url":"https://a.example/$url","snipped":$snipped,"format":{"protocol":"$protocol","mime_type":"$mime"}}"""
    private fun track(vararg forms: String) = JSONObject("""{"id":1,"track_authorization":"a b","media":{"transcodings":[${forms.joinToString(",")}]}}""")
    private fun names(track: JSONObject, hls: Boolean) = SoundCloudTransport.playable(SoundCloudTransport.forms(track), hls).map { it.url.substringAfterLast('/') }

    @Test fun `a player that waits for a playlist never gets a file`() {
        val all = track(form("mp3", "progressive", "audio/mpeg"), form("opus", "hls", "audio/ogg; codecs=opus"), form("list", "hls", "audio/mpeg"), form("piece", "hls", "audio/mp4", true), form("aac", "hls", "audio/mp4"),
            form("secret", "ctr-encrypted-hls", "audio/mp4"), form("secret2", "cbc-encrypted-hls", "audio/mp4"))
        assertEquals(listOf("aac", "list", "piece"), names(all, true)); assertEquals(listOf("mp3"), names(all, false))
        assertTrue(names(track(form("secret", "ctr-encrypted-hls", "audio/mp4")), true).isEmpty())
    }

    @Test fun `the address says what kind of thing it is`() {
        val address = SoundCloudRepository::playerAddress
        assertEquals("sc://11.m3u8", address("11"))
        SoundCloudRepository.know("12", SoundCloudTransport.forms(track(form("mp3", "progressive", "audio/mpeg"))))
        assertEquals("sc://12", address("12"))
        SoundCloudRepository.know("13", SoundCloudTransport.forms(track(form("mp3", "progressive", "audio/mpeg"), form("piece", "hls", "audio/mp4", true))))
        assertEquals("a whole file is better than a piece", "sc://13", address("13"))
        SoundCloudRepository.know("14", SoundCloudTransport.forms(track(form("secret", "ctr-encrypted-hls", "audio/mp4"))))
        assertEquals("sc://14.m3u8", address("14"))
    }

    /** Answers each request with what [answer] says: a code and a text. */
    private fun server(answer: (String) -> Pair<Int, String>, use: (String, List<String>) -> Unit) {
        val asked = Collections.synchronizedList(ArrayList<String>())
        ServerSocket(0, 20, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            thread(isDaemon = true) { runCatching { while (true) server.accept().use { s ->
                val lines = s.getInputStream().bufferedReader(); val path = lines.readLine().split(' ')[1]; while (!lines.readLine().isNullOrEmpty()) Unit
                asked += path; val (code, text) = answer(path); val bytes = text.toByteArray()
                s.getOutputStream().apply { write("HTTP/1.1 $code X\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(bytes); flush() }
            } } }
            use("http://127.0.0.1:${server.localPort}", asked)
        }
    }

    @Test fun `an old client id is replaced once and the stream comes`() {
        var id = "old"; var refreshed = 0
        server({ p -> if ("client_id=old" in p) 401 to "" else if (p.startsWith("/tracks/")) 200 to """{"track_authorization":"a b"}""" else 200 to """{"url":"http://cdn.example/x.m3u8"}""" }) { host, asked ->
            val url = SoundCloudTransport.resolve("5", { id }, { id = "new"; refreshed++ }, { null }, host) { listOf("$host/media/1") }
            assertEquals("http://cdn.example/x.m3u8", url); assertEquals(1, refreshed)
            assertTrue(asked.last(), asked.last().startsWith("/media/1?track_authorization=a+b&client_id=new"))
        }
    }

    @Test fun `it is said when a track is not to be had`() {
        fun why(answer: (String) -> Pair<Int, String>, forms: (String) -> List<String>): SoundCloudTransport.NoStream {
            var e: SoundCloudTransport.NoStream? = null
            server(answer) { host, _ -> e = assertThrows(SoundCloudTransport.NoStream::class.java) { SoundCloudTransport.resolve("5", { "c" }, {}, { null }, host) { forms(host) } } }
            return e!!
        }
        assertTrue("deleted", why({ 404 to "" }) { listOf("$it/m") }.gone)
        assertTrue("only encrypted", why({ 200 to "{}" }) { emptyList() }.gone)
        assertTrue("refused", why({ p -> if (p.startsWith("/tracks/")) 200 to "{}" else 403 to "" }) { listOf("$it/m") }.gone)
        assertFalse("out of order for now", why({ 503 to "" }) { listOf("$it/m") }.gone)
        val shut = ServerSocket(0).let { it.close(); it.localPort }
        assertFalse(assertThrows(SoundCloudTransport.NoStream::class.java) { SoundCloudTransport.resolve("5", { "c" }, { fail("no network: nothing to refresh") }, { null }, "http://127.0.0.1:$shut") { emptyList() } }.gone)
    }

    @Test fun `what is done when a song breaks off`() {
        fun step(stream: Boolean = true, other: Boolean = false, gone: Boolean = false, offline: Boolean = false, tries: Int = 0, skipped: Int = 0) = stepFor(stream, other, gone, offline, tries, skipped)
        assertEquals(Step.GIVE_UP, step(stream = false)); assertEquals(Step.OTHER_KIND, step(other = true, gone = true)); assertEquals(Step.AGAIN, step()); assertEquals(Step.AGAIN, step(tries = 1)); assertEquals(Step.GIVE_UP, step(tries = 2))
        assertEquals(Step.WAIT, step(offline = true)); assertEquals(Step.SKIP, step(gone = true, tries = 1)); assertEquals(Step.GIVE_UP, step(gone = true, skipped = 3)); assertEquals(Step.GIVE_UP, step(other = true, tries = 3))
    }

    @Test fun `the line under the player follows the song`() {
        fun at(lines: List<LyricLine>, time: Long) = com.akezhan.ui.LineNow.make(com.akezhan.swift.SwiftArray.from(lines), time)
        val song = listOf(LyricLine(1000, "Do my"), LyricLine(1000, "Перевод", isTranslation = true), LyricLine(3000, "Extra"))
        assertTrue(at(song, 0).line!!.isInstrumental); assertEquals("Do my", at(song, 900).line!!.content); assertEquals("Extra", at(song, 3500).line!!.content)
        assertTrue(at(song, 0).words(song[0]).toList().isNotEmpty())
        val plain = at(listOf(LyricLine(0, "Без времени")), 99_000); assertEquals("Без времени", plain.line!!.content); assertTrue(plain.words(plain.line!!).toList().isEmpty()); assertNull(at(emptyList(), 0).line)
        val words = com.akezhan.swift.SwiftArray.of(LyricSpan(0, 2, 1000, 2000), LyricSpan(3, 5, 2000, 3000))
        assertEquals(0.0, litLetters(words, 500), 0.0); assertEquals(1.0, litLetters(words, 1500), .01); assertEquals(4.0, litLetters(words, 2500), .01); assertEquals(5.0, litLetters(words, 9000), .01)
    }

    @Test fun `formats of Apple Music, also those which are new`() {
        fun page(b: String) = "<script>{\"title\":\"x\",\"audioBadges\":{$b},\"y\":1}</script><script>{\"audioBadges\":{\"lossless\":false}}</script>"
        assertEquals(listOf("Lossless", "Dolby Atmos"), AudioFormats.inPage(page("\"dolbyAtmos\":true,\"dolbyAudio\":false,\"lossless\":true,\"hiResLossless\":false,\"digitalMaster\":false")))
        assertEquals(listOf("Hi-Res Lossless", "Spatial Video Plus"), AudioFormats.inPage(page("\"spatialVideoPlus\":true,\"lossless\":true,\"hiResLossless\":true")))
        assertEquals(emptyList<String>(), AudioFormats.inPage(page("\"lossless\":false"))); assertNull(AudioFormats.inPage("<html></html>"))
        assertEquals("ALAC (Lossless) · 24 bit · 96 kHz", AudioFormats.played(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_ALAC).setPcmEncoding(androidx.media3.common.C.ENCODING_PCM_24BIT).setSampleRate(96000).setChannelCount(2).build()))
        assertEquals("AAC · 128 kbit/s · 44.1 kHz", AudioFormats.played(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).setAverageBitrate(128000).setSampleRate(44100).build())); assertNull(AudioFormats.played(null))
    }

    @Test fun `a weak phone`() {
        assertTrue(Strength.isWeak(true, 8_000_000_000, 8)); assertTrue(Strength.isWeak(false, 3_600_000_000, 8)); assertTrue(Strength.isWeak(false, 6_000_000_000, 4)); assertFalse(Strength.isWeak(false, 7_500_000_000, 8)); assertFalse(Strength.isWeak(false, 0, 8))
    }

    @Test fun `every file of the decoder is there`() {
        // The player finds it by its name; without it nothing would be said and ALAC would stay silent.
        val made = Class.forName("androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer").constructors.map { it.parameterTypes.map(Class<*>::getSimpleName) }
        assertTrue(made.toString(), listOf("Handler", "AudioRendererEventListener", "AudioSink") in made)
    }
}
