package io.integapp.android

import androidx.compose.ui.text.input.TextFieldValue

internal data class InputEdit(val value: TextFieldValue, val rejected: Boolean)

/** IMEs submit the full replacement. Reject it atomically, including any selection/composition change. */
internal fun inputEdit(previous: TextFieldValue, proposed: TextFieldValue): InputEdit =
    if (proposed.text.length > INPUT_LIMIT) InputEdit(previous, rejected = true)
    else InputEdit(proposed, rejected = false)

/** Keep the UTF-16 length budget without splitting a supplementary character. */
internal fun String.takeUtf16(limit: Int): String {
    require(limit >= 0)
    if (length <= limit) return this
    val splitPair = limit > 0 && this[limit - 1].isHighSurrogate() && this[limit].isLowSurrogate()
    return substring(0, if (splitPair) limit - 1 else limit)
}
