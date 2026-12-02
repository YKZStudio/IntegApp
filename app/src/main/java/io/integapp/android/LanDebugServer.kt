package io.integapp.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import org.json.JSONObject
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.UUID
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager

internal sealed interface LanDebugState {
    data object Off : LanDebugState
    data object Starting : LanDebugState
    data class Ready(val address: String, val port: Int, val token: String, val fingerprint: String) : LanDebugState
    data class Failed(val reason: UiText) : LanDebugState
}

internal suspend fun serveLanDebugger(
    context: Context,
    execute: suspend (String) -> String?,
    ready: suspend (LanDebugState.Ready) -> Unit
) {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val network = connectivity.activeNetwork ?: throw PackageError(message(R.string.debugger_lan_wifi))
    val capability = connectivity.getNetworkCapabilities(network)
    if (capability?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true &&
        capability?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) != true) {
        throw PackageError(message(R.string.debugger_lan_wifi))
    }
    val link = connectivity.getLinkProperties(network)?.linkAddresses?.firstOrNull {
        val addr = it.address
        addr is Inet4Address && addr.isSiteLocalAddress && it.prefixLength in 8..30
    } ?: throw PackageError(message(R.string.debugger_lan_wifi))

    val address = link.address as Inet4Address
    val token = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(24).also(SecureRandom()::nextBytes))
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val alias = "integapp-debug-${UUID.randomUUID()}"
    try {
        val settings = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            .setDigests(
                KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256,
                KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512
            )
            .build()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
            initialize(settings)
            generateKeyPair()
        }
        val certificate = store.getCertificate(alias) as X509Certificate
        val identity = DebugTlsIdentity(store.getKey(alias, null) as PrivateKey, certificate, alias)
        val tls = SSLContext.getInstance("TLS").apply { init(arrayOf(identity), null, null) }
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString("") { "%02x".format(it) }
        (tls.serverSocketFactory.createServerSocket() as SSLServerSocket).use { server ->
            server.enabledProtocols = server.supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
            server.soTimeout = 500
            server.bind(InetSocketAddress(address, 0), 4)
            ready(LanDebugState.Ready(checkNotNull(address.hostAddress), server.localPort, token, fingerprint))
            while (currentCoroutineContext().isActive && connectivity.activeNetwork == network) {
                val peer = try {
                    server.accept() as SSLSocket
                } catch (_: SocketTimeoutException) {
                    continue
                }
                peer.use {
                    if (!sameDebugSubnet(address, peer.inetAddress, link.prefixLength)) return@use
                    try {
                        val coroutine = currentCoroutineContext()
                        handleDebugConnection(peer, token) { command ->
                            if (coroutine.isActive && connectivity.activeNetwork == network) execute(command)
                            else null
                        }
                    } catch (_: java.io.IOException) {
                        // A client can close before sending its token or reading the response.
                    }
                }
            }
        }
    } finally {
        runCatching { store.deleteEntry(alias) }
    }
}

internal suspend fun handleDebugConnection(peer: SSLSocket, token: String, execute: suspend (String) -> String?) {
    peer.soTimeout = 2_500
    val input = peer.inputStream.buffered()
    val provided = readDebugLine(input, 64) ?: return
    if (!MessageDigest.isEqual(provided.toByteArray(), token.toByteArray())) return
    val command = readDebugLine(input, 512) ?: return
    val output = execute(command) ?: return
    val response = JSONObject().put("output", output)
    peer.outputStream.write("$response\n".toByteArray())
}

internal fun sameDebugSubnet(local: Inet4Address, peer: InetAddress, prefix: Int): Boolean {
    if (peer !is Inet4Address || !peer.isSiteLocalAddress || prefix !in 8..30) return false
    val a = local.address
    val b = peer.address
    val mask = 0xff shl (8 - prefix % 8)
    val bytes = prefix / 8
    return (0 until bytes).all { a[it] == b[it] } &&
        (prefix % 8 == 0 || (a[bytes].toInt() xor b[bytes].toInt()) and mask == 0)
}

private fun readDebugLine(input: InputStream, limit: Int): String? {
    val line = StringBuilder()
    val started = System.nanoTime()
    while (System.nanoTime() - started < 3_000_000_000L) {
        val next = input.read()
        if (next == '\n'.code) return line.toString()
        if (next !in 32..126 || line.length >= limit) return null
        line.append(next.toChar())
    }
    return null
}

internal class DebugTlsIdentity(private val key: PrivateKey, private val cert: X509Certificate, private val alias: String) :
    X509ExtendedKeyManager() {
    override fun getCertificateChain(alias: String?) = if (alias == this.alias) arrayOf(cert) else null
    override fun getPrivateKey(alias: String?) = if (alias == this.alias) key else null
    override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = null
    override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = null
    override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) =
        if (keyType == "EC" || keyType == "EC_EC") arrayOf(alias) else null
    override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?) =
        getServerAliases(keyType, issuers)?.firstOrNull()
    override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out Principal>?, engine: SSLEngine?) =
        getServerAliases(keyType, issuers)?.firstOrNull()
}
