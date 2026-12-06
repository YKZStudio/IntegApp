package io.integapp.android

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

internal enum class ThemeColor(@get:androidx.annotation.StringRes val label: Int, val swatch: Color? = null) {
    Iris(R.string.theme_iris, Color(0xFF4E3FD1)),
    Jade(R.string.theme_jade, Color(0xFF0E6B57)),
    Amber(R.string.theme_amber, Color(0xFF9A5A12)),
    Ocean(R.string.theme_ocean, Color(0xFF1F5FA6)),
    Rose(R.string.theme_rose, Color(0xFFA83A5D)),
    Forest(R.string.theme_forest, Color(0xFF33693F)),
    Wallpaper(R.string.theme_dynamic),
    Custom(R.string.theme_custom)
}

/**
 * Iris on paper and iris on ink. Surfaces stay neutral so integrated app content
 * and the debug console read as separate layers instead of one pastel wash.
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF4E3FD1),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4E0FF),
    onPrimaryContainer = Color(0xFF1A1050),
    secondary = Color(0xFF5A5578),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8E7F4),
    onSecondaryContainer = Color(0xFF1D1833),
    tertiary = Color(0xFF0E6B5C),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC6F0E5),
    onTertiaryContainer = Color(0xFF00332B),
    background = Color(0xFFF7F7FA),
    onBackground = Color(0xFF17171C),
    surface = Color(0xFFF7F7FA),
    onSurface = Color(0xFF17171C),
    surfaceVariant = Color(0xFFE6E6EE),
    onSurfaceVariant = Color(0xFF4A4A57),
    surfaceDim = Color(0xFFDCDCE4),
    surfaceBright = Color(0xFFFDFDFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFBFBFE),
    surfaceContainer = Color(0xFFF1F1F6),
    surfaceContainerHigh = Color(0xFFEAEAF1),
    surfaceContainerHighest = Color(0xFFE2E2EA),
    outline = Color(0xFF797883),
    outlineVariant = Color(0xFFDCDCE6),
    inverseSurface = Color(0xFF17161D),
    inverseOnSurface = Color(0xFFF3F1EC)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFC7BEFF),
    onPrimary = Color(0xFF241A66),
    primaryContainer = Color(0xFF3B2F9E),
    onPrimaryContainer = Color(0xFFE9E4FF),
    secondary = Color(0xFFCCC6E6),
    onSecondary = Color(0xFF2A2740),
    secondaryContainer = Color(0xFF3A3756),
    onSecondaryContainer = Color(0xFFE9E6F6),
    tertiary = Color(0xFF7FD7C4),
    onTertiary = Color(0xFF00352C),
    tertiaryContainer = Color(0xFF14524A),
    onTertiaryContainer = Color(0xFFC6F0E5),
    background = Color(0xFF121118),
    onBackground = Color(0xFFEDEAF2),
    surface = Color(0xFF121118),
    onSurface = Color(0xFFEDEAF2),
    surfaceVariant = Color(0xFF2A2836),
    onSurfaceVariant = Color(0xFFCBC7DA),
    surfaceDim = Color(0xFF121118),
    surfaceBright = Color(0xFF35323F),
    surfaceContainerLowest = Color(0xFF0D0C12),
    surfaceContainerLow = Color(0xFF17161E),
    surfaceContainer = Color(0xFF1C1B24),
    surfaceContainerHigh = Color(0xFF24222E),
    surfaceContainerHighest = Color(0xFF2C2A37),
    outline = Color(0xFF908CA0),
    outlineVariant = Color(0xFF2E2C3A),
    inverseSurface = Color(0xFFEDEAF2),
    inverseOnSurface = Color(0xFF17161D)
)

private val IntegShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

private val IntegTypography = Typography(
    displaySmall = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, letterSpacing = (-0.8).sp, fontWeight = FontWeight.Bold),
    headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 38.sp, letterSpacing = (-0.4).sp, fontWeight = FontWeight.SemiBold),
    headlineMedium = TextStyle(fontSize = 25.sp, lineHeight = 33.sp, letterSpacing = (-0.3).sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 29.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 23.sp, letterSpacing = 0.1.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.9.sp, fontWeight = FontWeight.Medium)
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
    val generated = remember(accent, custom, dark) { colorSchemeFor(accent.swatch ?: custom, dark) }
    val scheme = when {
        accent == ThemeColor.Wallpaper && Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(LocalContext.current) else dynamicLightColorScheme(LocalContext.current)
        accent == ThemeColor.Iris || accent == ThemeColor.Wallpaper -> if (dark) DarkColors else LightColors
        else -> generated
    }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        typography = IntegTypography,
        shapes = IntegShapes,
        motionScheme = MotionScheme.expressive()
    ) {
        CompositionLocalProvider(LocalDeveloperTools provides tools) {
            // Surface paints the page and, more importantly, provides LocalContentColor.
            // Without it every Text that does not set a colour (page titles, card
            // headlines) fell back to black and disappeared on the dark palette.
            Surface(
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = windowAlpha },
                color = scheme.background,
                contentColor = scheme.onSurface
            ) {
                DiagnosticSurface(tools, content)
            }
        }
    }
}
