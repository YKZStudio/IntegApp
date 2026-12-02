package io.integapp.android

import java.io.IOException
import java.util.concurrent.TimeUnit

internal object RootAccess {
    fun uid(): String {
        val process = try {
            ProcessBuilder("su", "-c", "/system/bin/id -u").redirectErrorStream(true).start()
        } catch (_: IOException) {
            throw PackageError(message(R.string.error_root_unavailable))
        }
        try {
            if (!process.waitFor(15, TimeUnit.SECONDS)) throw PackageError(message(R.string.error_root_timeout))
            val buffer = ByteArray(128)
            val count = process.inputStream.use { it.read(buffer) }
            val output = if (count > 0) String(buffer, 0, count, Charsets.UTF_8).trim() else ""
            if (process.exitValue() != 0 || output != "0") {
                throw PackageError(message(R.string.error_root_denied))
            }
            return output
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }
}
