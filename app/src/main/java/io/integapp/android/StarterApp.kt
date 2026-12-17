package io.integapp.android

import androidx.annotation.StringRes
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal enum class StarterApp(
    private val folder: String,
    @get:StringRes val title: Int,
    @get:StringRes val description: Int,
    private val scripted: Boolean = false
) {
    Note("note", R.string.starter_note_title, R.string.starter_note_description),
    TextTools("text", R.string.starter_text_title, R.string.starter_text_description, scripted = true),
    Counter("counter", R.string.starter_counter_title, R.string.starter_counter_description, scripted = true);

    // The language is not part of the ID: changing it must never create a second installation.
    val id = "io.integapp.starter.$folder"

    fun isInstalled(apps: List<MiniApp>) = apps.any { it.id == id }

    // Keep the tiny, editable format-2 projects as the single source for the APK and pack.py.
    // Called by LibraryModel.install on its IO dispatcher, only after the user selects a project.
    fun archive(language: String, openAsset: (String) -> InputStream): InputStream {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            fun include(name: String) {
                zip.putNextEntry(ZipEntry(name))
                openAsset("starters/$language/$folder/$name").use { it.copyTo(zip) }
                zip.closeEntry()
            }
            include("manifest.json")
            include("layout.json")
            if (scripted) include("logic.json")
        }
        return bytes.toByteArray().inputStream()
    }
}
