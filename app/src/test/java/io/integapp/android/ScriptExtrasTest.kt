package io.integapp.android

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito.*
import java.io.ByteArrayOutputStream
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

internal class ScriptExtrasTest : BackupStoreFixture() {
    private val fields = mapOf("a" to "", "b" to "", "out" to "")
    private val permissions = setOf(Capability.Https)
    private val get = """{"op":"https.get","url":"https://example.org/api","target":"out"}"""
    private val save = """{"op":"data.put","key":"note","value":"new"}"""

    private fun load(body: String, grants: Set<Capability> = emptySet(), locale: Locale = Locale.US): List<ScriptStep> {
        temp.root.resolve("logic.json").writeText("""{"scripts":{"run":[$body]}}""")
        return loadScripts(temp.root, "logic.json", fields.keys, grants, locale).getValue("run")
    }

    private fun finish(body: String, a: String = "", locale: Locale = Locale.US): ScriptResult {
        val run = ScriptRun(load(body, locale = locale), fields + ("a" to a), { "" }, { null })
        val data = JSONObject()
        while (run.hasNext) run.step(data)
        return run.result()
    }

    @Test fun jsonAndArraysComposeWithLocalizedStringsAndFieldReferences() {
        val result = finish("""
            {"op":"json.set","value":{"field":"a"},"key":"z","other":"quote\"","target":"a"},
            {"op":"json.keys","value":{"field":"a"},"target":"b"},
            {"op":"json.get","value":{"field":"a"},"key":"list","target":"out"},
            {"op":"array.append","value":{"field":"out"},"other":{"default":"OK","zh":"好","zh-CN":"好的"},"target":"out"},
            {"op":"array.set","value":{"field":"out"},"index":0,"other":"X","target":"out"},
            {"op":"array.length","value":{"field":"out"},"target":"a"},
            {"op":"array.get","value":{"field":"out"},"index":"1","target":"out"},
            {"op":"status","value":{"field":"out"}}
        """, """{"list":[123]}""", Locale.CHINA)
        assertEquals("2", result.fields["a"])
        assertEquals("""["list","z"]""", result.fields["b"])
        assertEquals("好的", result.status)
    }

    @Test fun malformedOversizedOrDeepDataAbortsInsteadOfTruncating() {
        val length = """{"op":"array.length","value":{"field":"a"},"target":"out"}"""
        for (text in listOf("{}", "[1,]", "[] garbage", "[1e99999]", "[{'x':1}]", "[".repeat(3000),
            "[" + "0,".repeat(512) + "0]", """[{"a":1,"a":2}]""")) {
            assertThrows(PackageError::class.java) { finish(length, text) }
        }
        assertThrows(PackageError::class.java) {
            finish("""{"op":"array.append","value":"[]","other":{"field":"a"},"target":"a"}""", "x".repeat(INPUT_LIMIT))
        }
        assertThrows(PackageError::class.java) {
            finish("""{"op":"array.get","value":"[]","index":0,"target":"a"}""")
        }
        assertThrows(PackageError::class.java) {
            load("""{"op":"math.add","value":{"default":"1","zh":"bad"},"other":"2","target":"a"}""")
        }
    }

    @Test fun loopsSnapshotCountRespectBranchesAndBoundExecution() {
        val program = """
            {"op":"loop.repeat","count":{"field":"a"},"steps":3},
            {"op":"math.subtract","value":{"field":"a"},"other":"1","target":"a"},
            {"op":"if.greater","value":{"field":"a"},"other":"0","skip":1},
            {"op":"text.concat","value":{"field":"out"},"other":"X","target":"out"},
            {"op":"status","value":{"field":"out"}}
        """
        assertEquals("XX", finish(program, "3").status)
        assertEquals("", finish(program, "0").status)
        assertThrows(PackageError::class.java) { finish(program, "65") }
        val one = """{"op":"loop.repeat","count":1,"steps":1}"""
        assertThrows(PackageError::class.java) { load("$one,$one,$save") }
        assertThrows(PackageError::class.java) { load("""{"op":"if.blank","value":"x","skip":1},$one,$save""") }
        val budget = """{"op":"loop.repeat","count":64,"steps":16},""" + List(16) { save }.joinToString(",")
        assertThrows(PackageError::class.java) { finish(budget) }
    }

    @Test fun debuggerCanBreakOnNextIterationOfSameLine() = runBlocking {
        val steps = load("""{"op":"loop.repeat","count":2,"steps":1},$save""")
        val run = ScriptRun(steps, fields, { "" }, { null })
        val data = JSONObject()
        val debugger = ScriptDebugger()
        debugger.begin("run")
        run.step(data)
        repeat(2) { i ->
            val waiting = async(start = CoroutineStart.UNDISPATCHED) { debugger.beforeInstruction(run.paused("run")) }
            assertTrue(debugger.command("status").contains("loop ${i + 1}/2"))
            debugger.command(if (i == 0) "break 2" else "continue")
            waiting.await()
            run.step(data)
        }
        assertFalse(run.hasNext)
        debugger.end()
    }

    private fun response(bytes: ByteArray = "ok".toByteArray(), status: Int = 200): HttpsURLConnection =
        mock(HttpsURLConnection::class.java).also {
            doReturn(status).`when`(it).responseCode
            doReturn(bytes.inputStream()).`when`(it).inputStream
            doReturn(-1L).`when`(it).contentLengthLong
        }

    @Test fun httpsRequiresDeclarationAndLiveGrantInBothRunners() = withFiles {
        val app = installed().copy(permissions = permissions)
        assertThrows(PackageError::class.java) { load(get) }
        assertThrows(PackageError::class.java) { load(get.replace("https:", "http:"), permissions) }
        val steps = load("$save,$get", permissions)
        val forbidden: ScriptConnection = { error("must fail before opening a connection") }
        assertThrows(PackageError::class.java) { executeScript(store, app, steps, fields, forbidden) }
        val debugger = ScriptDebugger().apply { command("continue") }
        assertThrows(PackageError::class.java) {
            runBlocking { debugScript(store, app, "run", steps, fields, debugger, forbidden) }
        }
        assertEquals("before", store.storage(app, "get", "note", null))
        store.setGrant(app, Capability.Https, true)
        val success = runBlocking {
            debugScript(store, app, "run", steps, fields, debugger) {
                assertFalse(Thread.holdsLock(store))
                response()
            }
        }
        assertEquals("ok", success.fields["out"])
        assertEquals("new", store.storage(app, "get", "note", null))
    }

    @Test fun revocationDuringTransferDiscardsResponseAndPendingWrites() = withFiles {
        val app = installed().copy(permissions = permissions)
        store.setGrant(app, Capability.Https, true)
        val steps = load("$save,$get", permissions)
        val connection = response()
        doAnswer {
            assertFalse(Thread.holdsLock(store))
            store.setGrant(app, Capability.Https, false)
            "discard".byteInputStream()
        }.`when`(connection).inputStream
        assertThrows(PackageError::class.java) {
            executeScript(store, app, steps, fields, connect = { connection })
        }
        assertEquals("before", store.storage(app, "get", "note", null))
        verify(connection).disconnect()
    }

    @Test fun networkRunsOutsideStoreLockAndConflictingWritesAreNotLost() = withFiles {
        val app = installed().copy(permissions = permissions)
        store.setGrant(app, Capability.Https, true)
        val steps = load("$save,$get", permissions)
        val connection = response()
        val failure = assertThrows(PackageError::class.java) {
            executeScript(store, app, steps, fields, connect = {
                assertFalse(Thread.holdsLock(store))
                store.storage(app, "set", "note", "concurrent")
                connection
            })
        }
        assertEquals(message(R.string.debugger_data_changed), failure.text)
        assertEquals("concurrent", store.storage(app, "get", "note", null))
        verify(connection).instanceFollowRedirects = false
        verify(connection).disconnect()
    }

    @Test fun httpsLimitsApplyToUnknownLengthsRedirectsAndLoopRequests() {
        val url = "https://example.org"
        for (connection in listOf(response(status = 302), response(ByteArray(32769)), response(ByteArray(8193)),
            response(byteArrayOf(0xc3.toByte())))) {
            assertThrows(PackageError::class.java) { ScriptHttps({ true }, { connection }).request(url, null) }
            verify(connection).disconnect()
        }
        var attempts = 0
        val https = ScriptHttps({ true }, { attempts++; response() })
        val run = ScriptRun(load("""{"op":"loop.repeat","count":5,"steps":1},$get""", permissions), fields, { "" }, { null }, https)
        assertThrows(PackageError::class.java) { while (run.hasNext) run.step(JSONObject()) }
        assertEquals(4, attempts)
    }

    @Test fun postEncodesUtf8AndRejectsInvalidDynamicArgumentsBeforeIo() {
        val connection = response()
        val output = ByteArrayOutputStream()
        doReturn(output).`when`(connection).outputStream
        val https = ScriptHttps({ true }, { connection })
        assertThrows(PackageError::class.java) { https.request("https://user@example.org", null) }
        assertThrows(PackageError::class.java) { https.request("https://example.org", "文".repeat(3000)) }
        verifyNoInteractions(connection)
        val run = ScriptRun(load("""{"op":"https.post","url":"https://example.org","body":{"field":"a"},"target":"out"}""", permissions),
            fields + ("a" to "\"中文\""), { "" }, { null }, https)
        run.step(JSONObject())
        assertEquals("\"中文\"", output.toByteArray().decodeToString())
        verify(connection).requestMethod = "POST"
    }
}
