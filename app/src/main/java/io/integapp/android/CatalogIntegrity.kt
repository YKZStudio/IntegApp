package io.integapp.android

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

// SubjectPublicKeyInfo of the distribution certificate pinned in app/build.gradle.kts.
// Certificate SHA-256: 5f63f3d2a5903f6ff10133b62fd06a764d584208459b2fc4453b88c4433bb670.
private val releaseKey by lazy {
    val spki = "MIICIjANBgkqhkiG9w0BAQEFAAOCAg8AMIICCgKCAgEAmIJF8JTO+2ad9zXE1c3D7z+myYVSGH7Ul3mVneIrADsa+Yo833395hY1eQOrkbRgHyM3tW/0uKGheSgCDrYSqjXeFh7PcSw+e4zJveRI3ye5CMSBHsu7KIcIJSt8/YEeHBbTd1qexX+O/qubi6JE8L3K1PNDmJ90E7GNG0apx9vkbUYILkMp2y6NiNo0Tn3Fj+Hxx8GpEd2i1Kg4ond+duFaBjlp1ThnsBGMbGdd9xGSa7HrxYqftPufaSrj0b2jO4mlClewHGdoxow1y+Dd/WKtZ2U0exXhlwP05n5tiS6FSz6H9j6+fCG5xF93/m5O8CMm5Ox1NA5Yj+kzxX0ArfhqzNOikp7PIWH/9TyP1CdLoUmKBwiX5sfqfYvL/G6fKHi8erzd2qQx4n7R9HYueaY/i3gHRCthRO1Y/AHnieVKA+hCTvx0g4BgQDxDa3zv2UUzzUG5B48sC1rd5mib/RvuLFi44BDQXDakmlCXqrIA94eiYlQnW9W9KcMsQJ1oppAq/UYkFyjbqWpbjDId834vjt2PLHIlkBbhnQmHfuV/Mweu94LC7EE/SJ2avE4JFhV0NB5l6vWtbcmuL1dtfJGkS2OAK902pdRAXxZzPQsDeMqcfvXORt/6rCIS56P3A/x9b7LEH1pQYuOAUye9sud3yEHKBDgSQjRoG44lFw8CAwEAAQ=="
    KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(spki)))
}

// NUL is excluded by the text and URL validators; field order is independent of JSON encoding.
internal fun CatalogApp.signingBytes(): ByteArray = buildList {
    addAll(listOf("IntegApp-Catalog/1", type, id, name, version, description, url, requireNotNull(sha256), author, category))
    add(screenshots.size.toString())
    addAll(screenshots)
    add(history.size.toString())
    history.forEach { addAll(listOf(it.version, it.date, it.notes)) }
}.joinToString("\u0000").encodeToByteArray(throwOnInvalidSequence = true)

internal fun verifyCatalogSignature(app: CatalogApp, key: PublicKey = releaseKey): Boolean = try {
    val signature = Base64.getDecoder().decode(requireNotNull(app.signature))
    Signature.getInstance("SHA256withRSA").run {
        initVerify(key)
        update(app.signingBytes())
        verify(signature)
    }
} catch (_: Exception) {
    false
}

// Verify the exact transferred bytes first. Only return a replayable, bounded stream for
// Modules.import; that path also enforces the module count, uniqueness and disabled default.
internal fun verifyCatalogModule(entry: CatalogApp, input: InputStream): InputStream {
    if (!entry.isModule || entry.sha256 == null) throw PackageError(message(R.string.error_catalog_checksum))
    val output = ByteArrayOutputStream()
    val digest = MessageDigest.getInstance("SHA-256")
    input.copyLimited(output, MODULE_LIMIT.toLong(), message(R.string.module_invalid), digest)
    if (digest.hexDigest() != entry.sha256) throw PackageError(message(R.string.error_package_checksum))
    val bytes = output.toByteArray()
    val source = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    val definition = parseModule(source)
    if (definition.id != entry.id || definition.name != entry.name) throw PackageError(message(R.string.catalog_module_identity))
    return bytes.inputStream()
}
