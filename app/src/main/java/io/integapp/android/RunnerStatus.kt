package io.integapp.android

import androidx.compose.ui.text.input.TextFieldValue

internal data class SavedInput(val id: String, val text: String)

/** Only a successful storage.save describes a specific field, independent of the translated message. */
internal data class RunnerStatus(val text: String, private val savedField: String? = null) {
    fun afterEdit(id: String, previous: TextFieldValue, edit: InputEdit): RunnerStatus? =
        if (id == savedField && previous.text != edit.value.text) null else this

    companion object {
        fun success(message: String, save: SavedInput?, fields: Map<String, TextFieldValue>): RunnerStatus? {
            // A final IME edit can arrive while the IO dispatcher is writing the previous snapshot.
            if (save != null && fields[save.id]?.text != save.text) return null
            return RunnerStatus(message, save?.id)
        }
    }
}
