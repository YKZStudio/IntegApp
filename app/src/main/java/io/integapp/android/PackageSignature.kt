package io.integapp.android

import org.json.JSONObject
import java.io.File
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

private const val SIGNATURE_PATH = "META-INF/signature.txt"

/** The identity is the public key, not the (self-reported) author display name.
 * Only compute the fingerprint when enumerating already validated private records.
 * Full file verification runs on IO during package import, restore and full export.
 */
internal fun signingFingerprint(manifest: JSONObject): String? {
    if (!manifest.has("signingKey")) return null
    return try {
        val key = Base64.getDecoder().decode(manifest.textField("signingKey", 1024))
        MessageDigest.getInstance("SHA-256").apply { update(key) }.hexDigest()
    } catch (_: Exception) {
        throw PackageError(message(R.string.error_author_signature))
    }
}

internal fun verifyPackageSignature(app: MiniApp, manifest: JSONObject) {
    val file = File(app.assets, SIGNATURE_PATH)
    if (!file.exists() && !manifest.has("signingKey") && app.signer == null) return
    try {
        require(file.isFile && file.length() in 1..1024 && app.author.isNotBlank())
        require(app.signer != null && signingFingerprint(manifest) == app.signer)
        val encoded = Base64.getDecoder().decode(manifest.textField("signingKey", 1024))
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(encoded)) as RSAPublicKey
        require(key.modulus.bitLength() in 2048..4096)
        val verifier = Signature.getInstance("SHA256withRSA")
        verifier.initVerify(key)
        verifier.update("IntegApp-v1\n".toByteArray())
        // Package paths are restricted to ASCII without spaces or line breaks. Bind both
        // the complete file set and the exact bytes (including the manifest and downloads).
        val paths = app.assets.walkTopDown().onFail { _, error -> throw error }
            .filter { it.isFile && it != file }.map { it.relativeTo(app.assets).invariantSeparatorsPath }.sorted()
        val buffer = ByteArray(65536)
        for (path in paths) {
            require(validPackagePath(path))
            val digest = MessageDigest.getInstance("SHA-256")
            File(app.assets, path).inputStream().use { input ->
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            verifier.update("${digest.hexDigest()}  $path\n".toByteArray())
        }
        require(verifier.verify(Base64.getDecoder().decode(file.readText().trim())))
    } catch (_: Exception) {
        throw PackageError(message(R.string.error_author_signature))
    }
}
