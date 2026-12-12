package io.integapp.android

/** Keep the UTF-16 length budget without splitting a supplementary character. */
internal fun String.takeUtf16(limit: Int): String {
    require(limit >= 0)
    if (length <= limit) return this
    val splitPair = limit > 0 && this[limit - 1].isHighSurrogate() && this[limit].isLowSurrogate()
    return substring(0, if (splitPair) limit - 1 else limit)
}
