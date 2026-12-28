package com.lormusic.app.swiftui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector

/** The names of SF Symbols, whose drawings belong to Apple, and what stands for them here. */
internal object Symbols {
    private val all: Map<String, ImageVector> by lazy {
        val i = Icons.Rounded; val m = Icons.AutoMirrored.Rounded
        mapOf(
            "play.fill" to i.PlayArrow, "pause.fill" to i.Pause, "forward.fill" to i.FastForward, "backward.fill" to i.FastRewind, "forward.end.fill" to i.SkipNext, "backward.end.fill" to i.SkipPrevious, "stop.fill" to i.Stop,
            "heart" to i.FavoriteBorder, "heart.fill" to i.Favorite, "star" to i.StarBorder, "star.fill" to i.Star, "music.note" to i.MusicNote, "music.note.list" to m.QueueMusic, "square.stack.fill" to i.LibraryMusic, "music.mic" to i.Mic, "mic.fill" to i.Mic, "opticaldisc" to i.Album,
            "magnifyingglass" to i.Search, "gearshape.fill" to i.Settings, "gearshape" to i.Settings, "house.fill" to i.Home, "house" to i.Home, "person.fill" to i.Person, "person.circle" to i.AccountCircle, "person.2.fill" to i.Group,
            "ellipsis" to i.MoreHoriz, "ellipsis.circle" to i.MoreHoriz, "plus" to i.Add, "minus" to i.Remove, "xmark" to i.Close, "xmark.circle.fill" to i.Cancel, "checkmark" to i.Check, "checkmark.circle.fill" to i.CheckCircle,
            "chevron.right" to m.KeyboardArrowRight, "chevron.left" to m.KeyboardArrowLeft, "chevron.down" to i.KeyboardArrowDown, "chevron.up" to i.KeyboardArrowUp, "chevron.up.chevron.down" to i.UnfoldMore, "arrow.right" to m.ArrowForward, "arrow.left" to m.ArrowBack, "arrow.down.circle" to i.ArrowCircleDown, "arrow.clockwise" to i.Refresh,
            "quote.bubble" to i.Lyrics, "quote.bubble.fill" to i.Lyrics, "list.bullet" to m.FormatListBulleted, "shuffle" to i.Shuffle, "repeat" to i.Repeat, "repeat.1" to i.RepeatOne, "infinity" to i.AllInclusive,
            "speaker.fill" to m.VolumeMute, "speaker.slash.fill" to m.VolumeOff, "speaker.wave.1.fill" to m.VolumeDown, "speaker.wave.3.fill" to m.VolumeUp, "headphones" to i.Headphones, "airplayaudio" to i.Cast,
            "trash" to i.DeleteOutline, "trash.fill" to i.Delete, "pencil" to i.Edit, "square.and.arrow.up" to i.IosShare, "square.and.arrow.down" to i.SaveAlt, "link" to i.Link, "folder.fill" to i.Folder, "doc.text" to i.Description, "photo" to i.Image, "camera.fill" to i.PhotoCamera,
            "bell.fill" to i.Notifications, "clock" to i.Schedule, "clock.fill" to i.AccessTimeFilled, "timer" to i.Timer, "calendar" to i.CalendarMonth, "moon.fill" to i.DarkMode, "moon.zzz.fill" to i.Bedtime, "sun.max.fill" to i.LightMode, "snowflake" to i.AcUnit, "flame.fill" to i.LocalFireDepartment, "bolt.fill" to i.Bolt, "sparkles" to i.AutoAwesome,
            "antenna.radiowaves.left.and.right" to i.Podcasts, "dot.radiowaves.left.and.right" to i.Podcasts, "globe" to i.Language, "map.fill" to i.Map, "location.fill" to i.NearMe, "wifi" to i.Wifi, "lock.fill" to i.Lock, "eye" to i.Visibility, "eye.slash" to i.VisibilityOff, "info.circle" to i.Info, "questionmark.circle" to i.HelpOutline, "exclamationmark.triangle.fill" to i.Warning,
            "envelope.fill" to i.Email, "phone.fill" to i.Phone, "message.fill" to i.ChatBubble, "paperplane.fill" to m.Send, "cart.fill" to i.ShoppingCart, "tag.fill" to i.LocalOffer, "gift.fill" to i.CardGiftcard, "swift" to i.Code, "chevron.left.forwardslash.chevron.right" to i.Code, "speedometer" to i.Speed, "slider.horizontal.3" to i.Tune, "paintbrush.fill" to i.Brush,
            "circle" to i.RadioButtonUnchecked, "circle.fill" to i.Circle, "square.grid.2x2.fill" to i.GridView, "line.3.horizontal" to i.Menu, "waveform" to i.GraphicEq, "hand.thumbsup.fill" to i.ThumbUp, "play.circle.fill" to i.PlayCircle, "pause.circle.fill" to i.PauseCircle,
        )
    }
    operator fun get(name: String): ImageVector = all[name] ?: Icons.Rounded.CropSquare
}
