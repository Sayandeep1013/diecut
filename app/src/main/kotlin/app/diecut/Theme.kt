package app.diecut

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.Font as ComposeFont

/**
 * The app's colours: black and quiet, so the only colour on screen is the
 * widgets. The names follow docs/DESIGN.md, "Look and feel".
 */
object Ui {
    val bg = Color(0xFF000000)
    val card = Color(0xFF0A0A0B)
    val muted = Color(0xFF141416)
    val line = Color(0xFF232326)
    val line2 = Color(0xFF2E2E33)
    val fg = Color(0xFFFAFAFA)
    val dim = Color(0xFFA1A1AA)
    val faint = Color(0xFF71717A)

    /** The raised segment of a segmented control. */
    val raised = Color(0xFF26262A)

    /** A switch that is off. */
    val off = Color(0xFF27272A)

    /** Text on the white primary button. */
    val onFg = Color(0xFF09090B)
    val danger = Color(0xFFF87171)
}

/** Geist, one variable font file, at the four weights the app uses. */
@OptIn(ExperimentalTextApi::class)
val Geist: FontFamily = FontFamily(
    ComposeFont(R.font.geist, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    ComposeFont(R.font.geist, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    ComposeFont(R.font.geist, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    ComposeFont(R.font.geist, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

private val colours = darkColorScheme(
    primary = Ui.fg,
    onPrimary = Ui.onFg,
    primaryContainer = Ui.muted,
    onPrimaryContainer = Ui.fg,
    inversePrimary = Ui.onFg,
    secondary = Ui.dim,
    onSecondary = Ui.onFg,
    secondaryContainer = Ui.raised,
    onSecondaryContainer = Ui.fg,
    tertiary = Ui.fg,
    onTertiary = Ui.onFg,
    tertiaryContainer = Ui.muted,
    onTertiaryContainer = Ui.fg,
    background = Ui.bg,
    onBackground = Ui.fg,
    surface = Ui.bg,
    onSurface = Ui.fg,
    surfaceVariant = Ui.muted,
    onSurfaceVariant = Ui.dim,
    surfaceTint = Color.Transparent,
    inverseSurface = Ui.fg,
    inverseOnSurface = Ui.onFg,
    error = Ui.danger,
    onError = Ui.onFg,
    errorContainer = Color(0xFF3B1515),
    onErrorContainer = Ui.danger,
    outline = Ui.line,
    outlineVariant = Ui.line2,
    scrim = Color.Black,
    surfaceBright = Color(0xFF1A1A1D),
    surfaceDim = Ui.bg,
    surfaceContainer = Ui.card,
    surfaceContainerHigh = Ui.muted,
    surfaceContainerHighest = Color(0xFF1C1C1F),
    surfaceContainerLow = Ui.card,
    surfaceContainerLowest = Ui.bg,
)

private fun TextStyle.geist() = copy(fontFamily = Geist)

private val type: Typography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.geist(),
        displayMedium = t.displayMedium.geist(),
        displaySmall = t.displaySmall.geist(),
        headlineLarge = t.headlineLarge.geist().copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = t.headlineMedium.geist().copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = t.headlineSmall.geist().copy(fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.geist().copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.geist().copy(fontWeight = FontWeight.Medium),
        titleSmall = t.titleSmall.geist().copy(fontWeight = FontWeight.Medium),
        bodyLarge = t.bodyLarge.geist(),
        bodyMedium = t.bodyMedium.geist(),
        bodySmall = t.bodySmall.geist(),
        labelLarge = t.labelLarge.geist(),
        labelMedium = t.labelMedium.geist(),
        labelSmall = t.labelSmall.geist(),
    )
}

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(18.dp),
)

/** The app's look, the same in light and dark system modes: the app is always black. */
@Composable
fun DiecutTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colours, typography = type, shapes = shapes, content = content)
}

/** Edge to edge with light system bar icons over the black screens, whatever the system mode. */
fun ComponentActivity.edgeToEdgeDark() {
    val clear = android.graphics.Color.TRANSPARENT
    enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(clear), navigationBarStyle = SystemBarStyle.dark(clear))
}
