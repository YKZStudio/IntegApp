package io.integapp.android

import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito.*
import java.io.ByteArrayInputStream
import java.io.File

internal class ImportRegressionTest : BackupMergeFixture() {
    @Test fun moduleImportDoesNotHoldTheUiMonitorWhileReadingExternalBytes() {
        val store = modules()
        var readUnderLock = false
        val input = object : ByteArrayInputStream(module(1).encoded.toByteArray()) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                readUnderLock = readUnderLock || Thread.holdsLock(store)
                return super.read(b, off, len)
            }
        }
        store.import(input)
        assertEquals(listOf(module(1)), store.entries.value)
        assertFalse("setEnabled/remove use this same monitor on the UI thread", readUnderLock)
    }

    @Test fun moduleImportRejectsMalformedUtf8ButAcceptsBomAndEmoji() {
        val store = modules()
        val encoded = module(1).encoded.replace("Theme", "主题😀")
        val malformed = encoded.toByteArray().also { it[encoded.indexOf("主题")] = 0xff.toByte() }
        assertThrows(java.nio.charset.CharacterCodingException::class.java) { store.import(malformed.inputStream()) }
        verifyNoInteractions(editor)
        assertTrue(store.entries.value.isEmpty())
        store.import("\uFEFF$encoded".byteInputStream())
        assertEquals("主题😀 1", store.entries.value.single().definition.name)
    }

    @Test fun invalidUtf8CannotOverwriteTheCatalog() {
        val original = encodeCatalog(listOf(catalogEntry))
        doReturn(original).`when`(prefs).getString("index", null)
        val bytes = original.toByteArray()
        val start = original.indexOf("Note")
        check(start >= 0)
        bytes[start] = 0xff.toByte()
        val failure = runCatching { Catalog(context).importFrom(bytes.inputStream()) }.exceptionOrNull()
        verifyNoInteractions(editor)
        assertTrue(failure is PackageError || failure is java.nio.charset.CharacterCodingException)
    }
}

internal class ScriptRegressionTest : BackupStoreFixture() {
    @Test fun invalidUtf8InTextResourceCannotBecomeSavedData() = withFiles {
        val target = installed()
        val file = File(target.assets, "data/sample.txt")
        check(file.parentFile!!.mkdirs())
        file.writeBytes(byteArrayOf(0xc3.toByte(), 0x28))
        val steps = listOf(
            ScriptStep(ScriptOp.ReadAsset, file.name, "out"),
            ScriptStep(ScriptOp.WriteData, "note", value = ScriptValue.Field("out"))
        )
        val failure = runCatching { executeScript(store, target, steps, mapOf("out" to "")) }.exceptionOrNull()
        assertEquals("before", store.storage(target, "get", "note", null))
        assertTrue(failure is PackageError || failure is java.nio.charset.CharacterCodingException)
    }
}
