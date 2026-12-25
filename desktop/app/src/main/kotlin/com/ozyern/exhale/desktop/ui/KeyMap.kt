/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui

import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import com.ozyern.exhale.desktop.data.AppSettings
import java.awt.event.KeyEvent as Awt

/** Where a key counts. The open player's keys come before the app's, and the picture's before the player's. */
internal enum class KeyScope(val title: String) { Anywhere("Anywhere"), Player("In the player"), Video("Watching video") }

/** One key with what is held down beside it. */
internal data class Chord(val code: Int, val ctrl: Boolean = false, val shift: Boolean = false, val alt: Boolean = false) {
    val caps: List<String>
        get() = buildList {
            if (ctrl) add("Ctrl")
            if (alt) add("Alt")
            if (shift && code != Awt.VK_EQUALS) add("Shift")
            add(keyName(code))
        }

    /** Answers even while something is being typed: not a character, nor one of a text field's own moves. */
    val whileTyping: Boolean
        get() = code in Awt.VK_F1..Awt.VK_F12 || (ctrl || alt) && code !in EditingKeys

    val saved: String get() = (if (ctrl) "c" else "") + (if (shift) "s" else "") + (if (alt) "a" else "") + code

    companion object {
        fun of(event: KeyEvent) = Chord(event.key.nativeKeyCode, event.isCtrlPressed, event.isShiftPressed, event.isAltPressed)

        fun parse(saved: String): Chord? {
            val held = saved.takeWhile { it.isLetter() }
            val code = saved.drop(held.length).toIntOrNull() ?: return null
            return Chord(code, 'c' in held, 's' in held, 'a' in held)
        }
    }
}

private val EditingKeys = setOf(
    Awt.VK_LEFT, Awt.VK_RIGHT, Awt.VK_UP, Awt.VK_DOWN, Awt.VK_HOME, Awt.VK_END, Awt.VK_DELETE, Awt.VK_BACK_SPACE,
    Awt.VK_A, Awt.VK_C, Awt.VK_V, Awt.VK_X, Awt.VK_Y, Awt.VK_Z,
)

private fun keyName(code: Int): String = when (code) {
    Awt.VK_LEFT -> "←"
    Awt.VK_RIGHT -> "→"
    Awt.VK_UP -> "↑"
    Awt.VK_DOWN -> "↓"
    Awt.VK_EQUALS, Awt.VK_PLUS, Awt.VK_ADD -> "+"
    Awt.VK_MINUS, Awt.VK_SUBTRACT -> "−"
    Awt.VK_COMMA -> ","
    Awt.VK_PERIOD -> "."
    Awt.VK_SLASH -> "/"
    Awt.VK_BACK_SLASH -> "\\"
    Awt.VK_OPEN_BRACKET -> "["
    Awt.VK_CLOSE_BRACKET -> "]"
    Awt.VK_SEMICOLON -> ";"
    Awt.VK_QUOTE -> "'"
    Awt.VK_BACK_QUOTE -> "`"
    Awt.VK_SPACE -> "Space"
    Awt.VK_ENTER -> "Enter"
    Awt.VK_PAGE_UP -> "Page Up"
    Awt.VK_PAGE_DOWN -> "Page Down"
    Awt.VK_BACK_SPACE -> "Backspace"
    Awt.VK_DELETE -> "Delete"
    else -> Awt.getKeyText(code)
}

private fun plain(vararg codes: Int) = codes.map { Chord(it) }
private fun ctrl(code: Int) = listOf(Chord(code, ctrl = true))
private fun shift(code: Int) = listOf(Chord(code, shift = true))

/** Everything a key can do, and the keys it comes with. */
internal enum class Command(val scope: KeyScope, val label: String, val keys: List<Chord>) {
    PlayPause(KeyScope.Anywhere, "Play or pause", plain(Awt.VK_SPACE, Awt.VK_K) + ctrl(Awt.VK_P)),
    Next(KeyScope.Anywhere, "Next song", plain(Awt.VK_N) + ctrl(Awt.VK_RIGHT)),
    Previous(KeyScope.Anywhere, "Previous song", plain(Awt.VK_P) + ctrl(Awt.VK_LEFT)),
    SeekForward(KeyScope.Anywhere, "Seek forward", plain(Awt.VK_RIGHT)),
    SeekBack(KeyScope.Anywhere, "Seek back", plain(Awt.VK_LEFT)),
    Restart(KeyScope.Anywhere, "Start the song over", plain(Awt.VK_HOME)),
    VolumeUp(KeyScope.Anywhere, "Volume up", plain(Awt.VK_EQUALS) + shift(Awt.VK_EQUALS) + plain(Awt.VK_ADD) + ctrl(Awt.VK_UP)),
    VolumeDown(KeyScope.Anywhere, "Volume down", plain(Awt.VK_MINUS, Awt.VK_SUBTRACT) + ctrl(Awt.VK_DOWN)),
    Mute(KeyScope.Anywhere, "Mute", plain(Awt.VK_M)),
    Shuffle(KeyScope.Anywhere, "Shuffle", plain(Awt.VK_S)),
    Repeat(KeyScope.Anywhere, "Repeat", plain(Awt.VK_R)),
    Like(KeyScope.Anywhere, "Like this song", plain(Awt.VK_H)),
    Faster(KeyScope.Anywhere, "Play faster", shift(Awt.VK_PERIOD)),
    Slower(KeyScope.Anywhere, "Play slower", shift(Awt.VK_COMMA)),
    OpenPlayer(KeyScope.Anywhere, "Open or close the player", plain(Awt.VK_O)),
    OpenLyrics(KeyScope.Anywhere, "Lyrics", plain(Awt.VK_L) + ctrl(Awt.VK_L)),
    OpenStage(KeyScope.Anywhere, "Immersive Lyrics", shift(Awt.VK_L) + plain(Awt.VK_I)),
    OpenQueue(KeyScope.Anywhere, "Up next", plain(Awt.VK_Q)),
    WatchVideo(KeyScope.Anywhere, "Switch between audio and video", plain(Awt.VK_V)),
    QuickSearch(KeyScope.Anywhere, "Quick search", ctrl(Awt.VK_K)),
    Search(KeyScope.Anywhere, "Search page", ctrl(Awt.VK_F) + plain(Awt.VK_SLASH)),
    GoHome(KeyScope.Anywhere, "Home", ctrl(Awt.VK_1)),
    GoLibrary(KeyScope.Anywhere, "Library", ctrl(Awt.VK_2)),
    OpenSettings(KeyScope.Anywhere, "Settings", ctrl(Awt.VK_COMMA)),
    MiniPlayer(KeyScope.Anywhere, "Mini player", ctrl(Awt.VK_M)),
    Sidebar(KeyScope.Anywhere, "Minimize or expand the sidebar", listOf(Chord(Awt.VK_S, ctrl = true, alt = true))),
    Fullscreen(KeyScope.Anywhere, "Full screen window", plain(Awt.VK_F11)),
    ShowKeys(KeyScope.Anywhere, "List of shortcuts", ctrl(Awt.VK_SLASH)),

    Artist(KeyScope.Player, "About the artist", plain(Awt.VK_A)),
    FullLyrics(KeyScope.Player, "Full-screen lyrics", plain(Awt.VK_F)),
    LyricsEarlier(KeyScope.Player, "Lyrics earlier", plain(Awt.VK_OPEN_BRACKET)),
    LyricsLater(KeyScope.Player, "Lyrics later", plain(Awt.VK_CLOSE_BRACKET)),
    LyricsReset(KeyScope.Player, "Reset this song's lyric timing", plain(Awt.VK_BACK_SLASH)),

    VideoForward(KeyScope.Video, "Forward 10 seconds", plain(Awt.VK_L)),
    VideoBack(KeyScope.Video, "Back 10 seconds", plain(Awt.VK_J)),
    VideoLouder(KeyScope.Video, "Volume up", plain(Awt.VK_UP)),
    VideoQuieter(KeyScope.Video, "Volume down", plain(Awt.VK_DOWN)),
    VideoFullscreen(KeyScope.Video, "Full screen", plain(Awt.VK_F)),
    VideoCaptions(KeyScope.Video, "Lyrics over the picture", plain(Awt.VK_C)),
    VideoFill(KeyScope.Video, "Fit or fill", plain(Awt.VK_Z)),
    VideoPip(KeyScope.Video, "Picture in picture", plain(Awt.VK_P)),
}

/** The keys as they stand: each command's own unless it has been given others, which the settings keep. */
internal object KeyMap {
    private var parsedFrom: String? = null
    private var parsed: Map<Command, List<Chord>> = emptyMap()

    private fun changes(): Map<Command, List<Chord>> {
        val saved = AppSettings.current.keyMap
        if (saved != parsedFrom) {
            parsed = read(saved)
            parsedFrom = saved
        }
        return parsed
    }

    internal fun read(saved: String): Map<Command, List<Chord>> = saved.split(';').mapNotNull { entry ->
        val command = Command.entries.firstOrNull { it.name == entry.substringBefore(':') } ?: return@mapNotNull null
        command to entry.substringAfter(':', "").split('|').mapNotNull(Chord::parse)
    }.toMap()

    internal fun write(map: Map<Command, List<Chord>>): String =
        map.entries.filter { (command, keys) -> keys != command.keys }.sortedBy { it.key.ordinal }
            .joinToString(";") { (command, keys) -> command.name + ":" + keys.joinToString("|") { it.saved } }

    fun keys(command: Command): List<Chord> = changes()[command] ?: command.keys
    fun changed(command: Command): Boolean = command in changes()

    /** What [chord] does where [scopes] are listening, the nearest first. */
    fun find(chord: Chord, scopes: List<KeyScope>): Command? =
        scopes.firstNotNullOfOrNull { scope -> Command.entries.firstOrNull { it.scope == scope && chord in keys(it) } }

    /** Gives [chord] to [command] and takes it from whichever command had it in the same place, which is returned. */
    fun assign(command: Command, chord: Chord, add: Boolean): Command? {
        val before = Command.entries.firstOrNull { it != command && it.scope == command.scope && chord in keys(it) }
        val next = changes().toMutableMap()
        before?.let { next[it] = keys(it) - chord }
        next[command] = if (add) (keys(command) + chord).distinct() else listOf(chord)
        save(next)
        return before
    }

    fun clear(command: Command) = save(changes() + (command to emptyList()))

    /** Back to its own keys, taken from anything that had since been given them. */
    fun reset(command: Command) {
        val next = changes().toMutableMap()
        Command.entries.forEach { other ->
            if (other != command && other.scope == command.scope && other in next) next[other] = next.getValue(other) - command.keys.toSet()
        }
        next.remove(command)
        save(next)
    }

    fun resetAll() = AppSettings.update { it.copy(keyMap = "") }

    private fun save(map: Map<Command, List<Chord>>) = AppSettings.update { it.copy(keyMap = write(map)) }

    /** The first of a command's keys as one line, for a tooltip; null when it has none. */
    fun hint(command: Command): String? = keys(command).firstOrNull()?.caps?.joinToString("+")

    /** Keys that only hold others down, or that Windows keeps for itself. */
    fun usable(event: KeyEvent): Boolean = !event.isMetaPressed && event.key.nativeKeyCode !in setOf(
        Awt.VK_SHIFT, Awt.VK_CONTROL, Awt.VK_ALT, Awt.VK_ALT_GRAPH, Awt.VK_WINDOWS, Awt.VK_CAPS_LOCK, Awt.VK_TAB, Awt.VK_ESCAPE, Awt.VK_UNDEFINED,
    )
}
