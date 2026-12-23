package io.integapp.android

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Locale

class MediaWidgetsTest {
    @get:Rule val data = TemporaryFolder()

    private fun layout(vararg rows: String): List<NativeWidget> {
        val builder = NativeLayout.Builder(emptySet(), Locale.CHINA)
        rows.forEach { builder.add(JSONObject(it)) }
        return builder.build(data.root).widgets
    }

    @Test fun translatedLabelsAndForwardReferencesAreLinkedWithoutPermissions() {
        val rows = layout(
            """{"type":"audio","label":"Song","path":"music/intro.mp3"}""",
            """{"type":"video","label":"Film","path":"intro.mp4"}""",
            """{"type":"drawingPad","label":{"default":"Sketch","zh":"画板"}}""",
            """{"type":"htmlText","label":"Note","text":{"default":"One","zh":"一\n二"}}""",
            """{"type":"htmlText","label":"Preview","source":"draft"}""",
            """{"type":"input","label":"Draft","id":"draft"}"""
        )
        assertEquals("music/intro.mp3", (rows[0] as MediaWidget).path)
        assertEquals("intro.mp4", (rows[1] as MediaWidget).path)
        assertEquals("画板", (rows[2] as MediaWidget).label)
        assertEquals("一\n二", (rows[3] as MediaWidget).text)
        assertEquals("draft", (rows[4] as MediaWidget).source)
        assertEquals("Patched", (rows[4].withModuleLabel("Patched") as MediaWidget).label)
    }

    @Test fun requiredInputsAndReferencesAreChecked() {
        for (row in listOf(
            """{"type":"audio","label":"Song"}""",
            """{"type":"video","label":"Film","path":"https://example.invalid/a.mp4"}""",
            """{"type":"audio","label":"Song","path":"../song.mp3"}""",
            """{"type":"drawingPad"}""",
            """{"type":"htmlText","label":"Note"}""",
            """{"type":"htmlText","label":"Note","source":"absent"}""",
            """{"type":"htmlText","label":"Note","text":{"default":"ok","fr":"${"z".repeat(8193)}"}}"""
        )) assertThrows(PackageError::class.java) { layout(row) }
        assertThrows(PackageError::class.java) {
            layout("""{"type":"input","id":"draft","label":"Draft"}""",
                """{"type":"htmlText","label":"Note","text":"a","source":"draft"}""")
        }
    }

    private fun matches(path: String, bytes: ByteArray, kind: String = "audio"): Boolean {
        val file = data.newFile()
        file.writeBytes(bytes)
        return file.inputStream().use { input ->
            val result = input.matchesMedia(kind, path)
            assertEquals(0L, input.channel.position())
            result
        }
    }

    @Test fun boundedFileProbesRequireAnAllowedContainerAndMatchingHeader() {
        val padding = ByteArray(80)
        val mp4 = byteArrayOf(0, 0, 0, 24) + "ftypisom".toByteArray() + padding
        val mp3 = byteArrayOf(-1, -5, -112) + padding
        val tag = "ID3".toByteArray() + byteArrayOf(4, 0, 0, 0, 0, 0, 0)
        val ogg = "OggS".toByteArray() + ByteArray(22) + byteArrayOf(1, 19) + "OpusHead".toByteArray() + padding
        assertTrue(matches("clips/intro.MP4", mp4, "video"))
        assertTrue(matches("song.m4a", mp4))
        assertTrue(matches("song.mp3", mp3))
        assertTrue(matches("song.mp3", tag + mp3))
        assertTrue(matches("song.aac", byteArrayOf(-1, -15, 80) + padding))
        assertTrue(matches("song.ogg", ogg))
        assertTrue(matches("song.wav", "RIFF1234WAVE".toByteArray() + padding))
        assertTrue(matches("song.flac", "fLaC".toByteArray() + byteArrayOf(0, 0, 0, 34) + padding))
        assertFalse(matches("song.wav", mp3))
        assertFalse(matches("song.mp3", mp3, "video"))
        assertFalse(matches("clip.mp4", mp4.copyOf(16), "video"))
        assertFalse(matches("song.mp3", tag))
    }

    @Test fun rejectPathsAndPlaylistsEvenWhenRenamedOrPrefixedWithId3() {
        val maxPath = "a".repeat(62) + "/" + "b".repeat(62) + "/" + "c".repeat(60) + ".mp4"
        assertTrue(validMediaPath("video", maxPath))
        assertFalse(validMediaPath("video", "a$maxPath"))
        for (path in listOf("https://example.invalid/song.mp3", "content://app/song.mp3", "/song.mp3",
            "../song.mp3", "music//song.mp3", "dir\\song.mp3", "song.mp3?x", "net.m3u8", "net.pls", "net.mpd")) {
            assertFalse(validMediaPath("audio", path))
        }
        val playlist = "#EXTM3U\n#EXTINF:2\nhttps://example.invalid/segment.ts".toByteArray()
        val tag = "ID3".toByteArray() + byteArrayOf(3, 0, 0, 0, 0, 0, 0)
        assertFalse(matches("movie.mp4", playlist, "video"))
        assertFalse(matches("song.mp3", tag + playlist))
        assertFalse(matches("song.aac", playlist))
        assertFalse(matches("song.ogg", ByteArray(27)))
    }

    @Test fun htmlUsesOnlyTextAndBoundedNativeStyles() {
        val view = mediaHtml("<h2>Intro</h2><b>One &amp; <i>two</i></b><br>" +
            "<a href='file:///file'>label</a><img src='https://example.invalid/a>b'>" +
            "<script>ignored()</script><style>hidden</style><!-- comment -->&lt;b&gt;&#x1f642;")
        assertEquals("Intro\nOne & two\nlabel<b>🙂", view.text)
        assertEquals(3, view.spanStyles.size)
        assertTrue(view.getStringAnnotations(0, view.length).isEmpty())
        assertEquals("2 < 3\n• Note\n", mediaHtml("2 < 3<ul><li>Note</li></ul>").text)
        assertEquals(16, mediaHtml("<b>".repeat(2000) + "x").spanStyles.size)
        assertEquals(256, mediaHtml("<b>x</b>".repeat(300)).spanStyles.size)
        assertEquals(8191, mediaHtml("x".repeat(8191) + "🙂").length)
    }

    @Test fun padKeepsTapsBoundsCoordinatesAndUndoesOneStrokeAtATime() {
        val pad = MediaDrawing()
        pad.add(-1f, 2f, start = true)
        pad.add(0f, 1f, start = false)
        assertEquals(1, pad.size)
        assertEquals(0f, pad.point(0).x, 0f)
        assertEquals(1f, pad.point(0).y, 0f)
        pad.add(.25f, .5f, start = true)
        pad.add(.5f, .75f, start = false)
        val restored = MediaDrawing(pad.save())
        assertEquals(3, restored.size)
        restored.undo()
        assertEquals(1, restored.size)
        restored.undo()
        restored.undo()
        assertEquals(0, restored.size)
        repeat(4096) { restored.add(.5f, .5f, start = true) }
        assertTrue(restored.full)
        assertEquals(2048, restored.size)
        restored.clear()
        assertTrue(restored.save().isEmpty())
    }
}
