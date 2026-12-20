package io.integapp.android

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/**
 * Gradle specifies the displayed version directly. The 0.x prerelease label is
 * independent of BuildConfig.DEBUG: distributed APKs use the release variant.
 */
internal object BuildVersion {
    val name: String get() = BuildConfig.VERSION_NAME
    val display: String get() = "$name (${BuildConfig.VERSION_CODE})"

    /** True when the running build uses the `0.` test version line. */
    val isTest: Boolean get() = isTestVersionName(name)
}

internal fun isTestVersionName(name: String): Boolean = name.startsWith("0.")

@Composable
internal fun versionKicker(): String = stringResource(
    if (BuildVersion.isTest) R.string.version_kicker_test else R.string.version_kicker,
    BuildVersion.name
)

@Composable
internal fun versionLabel(): String = stringResource(
    if (BuildVersion.isTest) R.string.settings_version_test else R.string.version_label,
    BuildVersion.name
)
