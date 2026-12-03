package io.integapp.android

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/**
 * Version policy:
 *
 * `app/build.gradle.kts` keeps the release line (for example `3.3.0`) and derives the
 * shipped name by prefixing `0.` and dropping a trailing `.0` component, so the test
 * line of `3.3.0` is `0.3.3` and the test line of `3.2.1` is `0.3.2.1`.
 *
 * Anything published with a `0.` prefix is an unfinished test build: it is marked as
 * such inside the app, in Android app info, and on GitHub Releases.
 */
internal object BuildVersion {
    val name: String get() = BuildConfig.VERSION_NAME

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
