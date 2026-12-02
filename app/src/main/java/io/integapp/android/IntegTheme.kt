package io.integapp.android

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

internal enum class ThemeColor(@get:androidx.annotation.StringRes val label: Int, val swatch: Color? = null) {
    Iris(R.string.theme_iris, Color(0xFF5142B7)),
    Jade(R.string.theme_jade, Color(0xFF006B57)),
    Amber(R.string.theme_amber, Color(0xFF935318)),
    Ocean(R.string.theme_ocean, Color(0xFF245FA9)),
    Rose(R.string.theme_rose, Color(0xFFAB3F66)),
    Forest(R.string.theme_forest, Color(0xFF386742)),
    Wallpaper(R.string.theme_dynamic),
    Custom(R.string.theme_custom)
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF5142B7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE7DEFF),
    onPrimaryContainer = Color(0xFF20135D),
    secondary = Color(0xFF584A77),
    secondaryContainer = Color(0xFFEBDDFF),
    onSecondaryContainer = Color(0xFF25163E),
    tertiary = Color(0xFF30653B),
    tertiaryContainer = Color(0xFFC1F7BF),
    onTertiaryContainer = Color(0xFF082D16),
    background = Color(0xFFF8F6FE),
    onBackground = Color(0xFF1D1830),
    surface = Color(0xFFF8F6FE),
    onSurface = Color(0xFF1D1830),
    surfaceVariant = Color(0xFFE8E1F1),
    onSurfaceVariant = Color(0xFF514A62),
    surfaceContainer = Color(0xFFF1EDF9),
    surfaceContainerLow = Color(0xFFFDFBFF),
    surfaceContainerHigh = Color(0xFFEAE5F7),
    outline = Color(0xFF7C738B),
    outlineVariant = Color(0xFFCDC4D9)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFC8BBFF),
    onPrimary = Color(0xFF291575),
    primaryContainer = Color(0xFF392C81),
    onPrimaryContainer = Color(0xFFEEE7FF),
    secondary = Color(0xFFD5C3F3),
    secondaryContainer = Color(0xFF44355F),
    onSecondaryContainer = Color(0xFFF1E6FF),
    tertiary = Color(0xFFA3DBA8),
    tertiaryContainer = Color(0xFF244C2C),
    onTertiaryContainer = Color(0xFFC1F7BF),
    background = Color(0xFF15111F),
    onBackground = Color(0xFFF1E9FA),
    surface = Color(0xFF15111F),
    onSurface = Color(0xFFF1E9FA),
    onSurfaceVariant = Color(0xFFD1C7DF),
    surfaceContainer = Color(0xFF211B2F),
    surfaceContainerLow = Color(0xFF1C1728),
    surfaceContainerHigh = Color(0xFF2B243B),
    outline = Color(0xFF9489A5),
    outlineVariant = Color(0xFF463E55)
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun IntegTheme(host: HostState, allowDiagnostics: Boolean = true, content: @Composable () -> Unit) {
    val currentTools by host.developerTools.collectAsState()
    val tools = if (allowDiagnostics) currentTools else DeveloperTools()
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val windowAlpha by animateFloatAsState(
        if (entered) 1f else 0f, tween(130.scaled(tools.windowScale)), label = "Window opening"
    )
    val appearance by host.appearance.collectAsState()
    val accent by host.accent.collectAsState()
    val custom by host.customColor.collectAsState()
    val dark = when (appearance) {
        Appearance.System -> isSystemInDarkTheme()
        Appearance.Light -> false
        Appearance.Dark -> true
    }
    val view = LocalView.current
    val window = (view.context as? Activity)?.window
    if (window != null) SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    val generated = remember(accent, custom, dark) {
        colorSchemeFor(accent.swatch ?: custom, dark)
    }
    MaterialExpressiveTheme(
        colorScheme = when {
            accent == ThemeColor.Wallpaper && Build.VERSION.SDK_INT >= 31 ->
                if (dark) dynamicDarkColorScheme(LocalContext.current) else dynamicLightColorScheme(LocalContext.current)
            accent == ThemeColor.Jade -> if (dark) JadeDark else JadeLight
            accent == ThemeColor.Amber -> if (dark) AmberDark else AmberLight
            accent == ThemeColor.Iris || accent == ThemeColor.Wallpaper -> if (dark) DarkColors else LightColors
            else -> generated
        },
        motionScheme = MotionScheme.expressive()
    ) {
        CompositionLocalProvider(LocalDeveloperTools provides tools) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = windowAlpha }) {
                DiagnosticSurface(tools, content)
            }
        }
    }
}
