package com.lormusic.desktop

import androidx.compose.runtime.snapshotFlow
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal suspend fun publishDesktopMediaSession(player: Player) {
    if (!System.getProperty("os.name").equals("Linux", ignoreCase = true)) return
    val script = Files.createTempFile("lormusic-mpris-", ".py")
    try {
        DesktopMediaSessionResource::class.java.getResourceAsStream("/mpris.py")!!.use {
            Files.copy(it, script, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
        val bridge = runCatching {
            ProcessBuilder("/usr/bin/python3", script.toString())
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start()
        }.getOrNull() ?: return
        try {
            coroutineScope {
                val commands = launch(Dispatchers.IO) {
                    bridge.inputStream.bufferedReader().useLines { lines ->
                        for (line in lines) withContext(Dispatchers.Swing) {
                            when (line) {
                                "PlayPause" -> player.toggle()
                                "Play" -> if (!player.playing) player.toggle()
                                "Pause" -> if (player.playing) player.toggle()
                                "Next" -> player.next()
                                "Previous" -> player.previous()
                                else -> if (line.startsWith("seek:")) {
                                    line.substringAfter(':').toLongOrNull()?.let(player::seek)
                                }
                            }
                        }
                    }
                }
                launch(Dispatchers.IO) {
                    try {
                        bridge.outputStream.bufferedWriter().use { pipe ->
                            snapshotFlow {
                                val song = player.song
                                JSONObject()
                                    .put("id", song?.id.orEmpty())
                                    .put("title", song?.title.orEmpty())
                                    .put("artist", song?.artist.orEmpty())
                                    .put("album", song?.album.orEmpty())
                                    .put("art", song?.albumArtUri.orEmpty())
                                    .put("duration", player.duration)
                                    .put("position", player.position)
                                    .put("playing", player.playing)
                                    .put("queueSize", player.queue.size)
                                    .toString()
                            }.collect {
                                pipe.write(it)
                                pipe.newLine()
                                pipe.flush()
                            }
                        }
                    } catch (_: java.io.IOException) {
                        // A missing or disconnected session bus must not interrupt playback.
                    } finally {
                        bridge.destroy()
                        commands.cancel()
                    }
                }
            }
        } finally {
            bridge.destroy()
        }
    } finally {
        Files.deleteIfExists(script)
    }
}

private object DesktopMediaSessionResource
