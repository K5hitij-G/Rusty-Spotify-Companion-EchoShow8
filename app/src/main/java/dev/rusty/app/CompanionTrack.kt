package dev.rusty.app

import java.security.MessageDigest

data class CompanionTrack(val id: String, val title: String, val artist: String, val album: String?, val durationMs: Long) {
    companion object {
        fun key(identity: String): String = MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}

/** Parse standard LRC, including repeated timestamps and an optional global offset. */
object CompanionLrc {
    private val time = Regex("\\[(\\d{1,3}):([0-5]\\d)(?:[.:](\\d{1,3}))?]")
    private val offset = Regex("(?im)^\\s*\\[offset:([+-]?\\d+)]\\s*$")
    fun parse(source: String): List<LyricLine> {
        val shift = offset.find(source)?.groupValues?.get(1)?.toLongOrNull()?.coerceIn(-60_000L, 60_000L) ?: 0L
        return source.lineSequence().flatMap { line ->
            val stamps = time.findAll(line).toList()
            val words = if (stamps.isEmpty()) "" else line.substring(stamps.last().range.last + 1).trim()
            stamps.asSequence().map { stamp ->
                val fraction = stamp.groupValues[3].padEnd(3, '0').toLongOrNull() ?: 0L
                val ms = stamp.groupValues[1].toLong() * 60_000 + stamp.groupValues[2].toLong() * 1_000 + fraction
                LyricLine((ms + shift).coerceAtLeast(0L), words)
            }
        }.sortedBy { it.startMs }.toList()
    }
}
