package io.integapp.android

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64

internal class PackageSignatureTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun bindsManifestAndEveryAssetAndPinsExistingAuthor() {
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val manifest = JSONObject().put("author", "Example").put("signingKey", Base64.getEncoder().encodeToString(keys.public.encoded))
        val app = MiniApp(2, "test.note", "Note", "1", "", "layout.json", emptySet(), temp.root, "test", null,
            author = "Example", signer = signingFingerprint(manifest))
        File(app.assets, "META-INF").mkdirs()
        val file = File(app.assets, "META-INF/signature.txt")
        File(app.assets, "manifest.json").writeText(manifest.toString())
        val layout = File(app.assets, "layout.json").apply { writeText("""{"widgets":[]}""") }
        val payload = "IntegApp-v1\n" + listOf("layout.json", "manifest.json").joinToString("") { name ->
            val digest = MessageDigest.getInstance("SHA-256").apply { update(File(app.assets, name).readBytes()) }
            "${digest.hexDigest()}  $name\n"
        }
        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(keys.private)
        signer.update(payload.toByteArray())
        file.writeText(Base64.getEncoder().encodeToString(signer.sign()))
        val plan = readInstallPlan(app)
        val next = plan.updating(app, emptySet(), null)
        assertTrue(next.accepts(InstallConsent()))
        for (wrong in listOf(null, "different-key")) {
            val failure = assertThrows(PackageError::class.java) {
                plan.copy(app = app.copy(signer = wrong)).updating(app, emptySet(), null)
            }
            assertEquals(R.string.error_author_changed, failure.text.id)
        }
        val extra = File(app.assets, "extra.txt").apply { writeText("undeclared") }
        assertThrows(PackageError::class.java) { readInstallPlan(app) }
        extra.delete()
        layout.appendText(" ")
        assertThrows(PackageError::class.java) { readInstallPlan(app) }
        file.delete()
        assertThrows(PackageError::class.java) { readInstallPlan(app) }
    }
}
