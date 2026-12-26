package com.lormusic.app.service

import android.graphics.Bitmap
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.lormusic.app.data.Explicit
import com.lormusic.app.model.Song
import com.lormusic.app.ui.components.TONE_COUNT
import com.lormusic.app.ui.components.defaultCoverPicture
import java.io.ByteArrayOutputStream

/** The sign of the shops as a letter; the system draws the name in its own way, so a picture cannot be put there. */
internal const val SIGN = "\uD83C\uDD74"
internal fun named(title: CharSequence?) = title?.takeIf { it.isNotBlank() && SIGN !in it }?.let { "$it $SIGN" } ?: title

/**
 * The player as Android shows it: in the notification, on the lock screen, on a watch, in a car. It is the same player, but the name of a song which is explicit carries the sign for it, and a song
 * without a cover has the one which the app draws. The app itself reads the plain names from the player behind. Main thread.
 */
@OptIn(UnstableApi::class)
internal class ShownPlayer(player: Player) : ForwardingPlayer(player) {
    private val twins = LinkedHashMap<Player.Listener, Player.Listener>()
    private var made: Pair<MediaMetadata, Boolean>? = null
    private var shown = MediaMetadata.EMPTY

    override fun getMediaMetadata(): MediaMetadata {
        val plain = super.getMediaMetadata(); val item = currentMediaItem ?: return plain
        val explicit = Explicit.known(item.mediaId) == true; val key = plain to explicit
        // Everybody who listens asks for it; the picture need not be drawn each time.
        if (made != key) { made = key; shown = dressed(plain, explicit) { cover(PlayerMemory.known(item.mediaId)) } }
        return shown
    }

    // Whoever listens hears of the plain names from the player, and at once after that of those which are shown.
    override fun addListener(listener: Player.Listener) {
        super.addListener(listener)
        twins[listener] = object : Player.Listener { override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = listener.onMediaMetadataChanged(getMediaMetadata()) }.also { super.addListener(it) }
    }
    override fun removeListener(listener: Player.Listener) { super.removeListener(listener); twins.remove(listener)?.let { super.removeListener(it) } }

    /** It has become known whether the song which plays is explicit. */
    fun refresh() { val now = getMediaMetadata(); twins.keys.toList().forEach { it.onMediaMetadataChanged(now) } }

    companion object {
        private const val EXTRA = "android.media.IS_EXPLICIT"
        private val covers = arrayOfNulls<ByteArray>(TONE_COUNT)

        /** @param cover the picture for a song without one, or null when there is none for it. */
        fun dressed(plain: MediaMetadata, explicit: Boolean, cover: () -> ByteArray?): MediaMetadata {
            val bare = plain.artworkUri == null && plain.artworkData == null
            if (!explicit && !bare) return plain
            val b = plain.buildUpon()
            if (explicit) {
                named(plain.title)?.let(b::setTitle); plain.displayTitle?.let { b.setDisplayTitle(named(it)) }
                // Cars and some launchers draw their own sign when they find this.
                b.setExtras(Bundle(plain.extras ?: Bundle.EMPTY).apply { putLong(EXTRA, 1L) })
            }
            if (bare) cover()?.let { b.setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) }
            return b.build()
        }

        private fun cover(song: Song?): ByteArray? {
            val at = Math.floorMod(song?.coverColorSeed ?: return null, TONE_COUNT)
            return covers[at] ?: runCatching { ByteArrayOutputStream().also { defaultCoverPicture(at, 512).asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() }.getOrNull()?.also { covers[at] = it }
        }
    }
}
