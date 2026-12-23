package io.integapp.android

import java.io.FileInputStream
import java.nio.ByteBuffer

private val audioTypes = setOf("m4a", "mp3", "aac", "wav", "ogg", "flac")

internal fun validMediaPath(kind: String, path: String): Boolean {
    if (path.length > 190 || !validPackagePath(path)) return false
    val extension = path.substringAfterLast('.', "").lowercase()
    return when (kind) {
        "video" -> extension == "mp4"
        "audio" -> extension in audioTypes
        else -> false
    }
}

/** Probe the descriptor we will actually play. Never treat an extension or an ID3 tag as proof. */
internal fun FileInputStream.matchesMedia(kind: String, path: String): Boolean {
    if (!validMediaPath(kind, path)) return false
    val length = channel.size()
    val header = ByteBuffer.allocate(64)
    fun readAt(offset: Long): Boolean {
        if (offset < 0 || length - offset < 16) return false
        header.clear()
        while (header.hasRemaining() && channel.read(header, offset + header.position()) > 0) Unit
        header.flip()
        return header.remaining() >= 16
    }
    fun byte(index: Int) = header.get(index).toInt() and 255
    fun has(offset: Int, magic: String) = offset + magic.length <= header.limit() &&
        magic.indices.all { byte(offset + it) == magic[it].code }

    if (!readAt(0)) return false
    val extension = path.substringAfterLast('.').lowercase()
    if ((extension == "mp3" || extension == "aac") && has(0, "ID3")) {
        if (byte(3) !in 2..4) return false
        var size = 0L
        for (i in 6..9) {
            if (byte(i) >= 128) return false
            size = size * 128 + byte(i)
        }
        val footer = byte(3) == 4 && (byte(5) and 16) != 0
        if (!readAt(size + if (footer) 20 else 10)) return false
    }
    return when (extension) {
        "mp4", "m4a" -> has(4, "ftyp") && header.getInt(0).toLong() in 16L..length &&
            (has(8, "iso") || has(8, "mp4") || has(8, "M4A ") || has(8, "M4V ") || has(8, "avc1"))
        // Frame sync, layer, bitrate and sample rate distinguish MP3 from ADTS and invalid data.
        "mp3" -> byte(0) == 255 && (byte(1) and 0xe6) == 0xe2 && (byte(1) and 0x18) != 8 &&
            (byte(2) shr 4) in 1..14 && (byte(2) and 12) != 12
        "aac" -> byte(0) == 255 && (byte(1) and 0xf6) == 0xf0 && ((byte(2) shr 2) and 15) <= 12
        "wav" -> has(0, "RIFF") && has(8, "WAVE")
        "ogg" -> has(0, "OggS") && byte(4) == 0 && header.limit() > 27 && byte(26) > 0 &&
            (has(27 + byte(26), "\u0001vorbis") || has(27 + byte(26), "OpusHead"))
        // The first metadata block must be a 34-byte STREAMINFO block.
        "flac" -> has(0, "fLaC") && (header.getInt(4) and Int.MAX_VALUE) == 34
        else -> false
    }
}
