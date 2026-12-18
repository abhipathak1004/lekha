package app.lekha

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/**
 * The dark look: a near-black background, one soft lavender accent, and red only while
 * recording. Text is at least 5:1 against the surface it sits on.
 */
object LekhaColors {
    val Background = Color(0xFF0B0B0F)
    val Surface = Color(0xFF15151B)
    val SurfaceRaised = Color(0xFF1E1E26)
    val SurfaceSelected = Color(0xFF23233A)
    val Border = Color(0xFF262630)
    val BorderStrong = Color(0xFF2C2C3A)
    val Text = Color(0xFFF4F4F6)
    val TextMuted = Color(0xFFB4B4C0)
    val TextFaint = Color(0xFF8E8E9E)
    val Accent = Color(0xFFA5B4FC)
    val OnAccent = Color(0xFF0B0B1A)

    /** Red, used for the record button and the recording state and nothing else. */
    val Recording = Color(0xFFE11D48)
    val RecordingSoft = Color(0xFFFB7185)
    val RecordingDeep = Color(0xFF2A0E17)
    val Amber = Color(0xFFFBBF24)
    val AmberDeep = Color(0xFF2A2110)
    val HeroTop = Color(0xFF2B2152)
    val HeroMiddle = Color(0xFF17151F)
    val HeroBorder = Color(0xFF2E2A45)
}

/** One variable font file, used at each of [weights]. */
private fun variable(resource: Int, vararg weights: FontWeight) = FontFamily(
    weights.map { Font(resource, it, variationSettings = FontVariation.Settings(it, FontStyle.Normal)) }
)

/**
 * Space Grotesk for headings and DM Sans for body text, as in the design. Both are open fonts
 * (SIL OFL 1.1) kept in `res/font`; their licences are in `licenses/`.
 */
object LekhaFonts {
    val Heading: FontFamily = variable(R.font.space_grotesk, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)
    val Body: FontFamily = variable(
        R.font.dm_sans,
        FontWeight.Normal,
        FontWeight.Medium,
        FontWeight.SemiBold,
        FontWeight.Bold
    )
}

private val scheme = darkColorScheme(
    primary = LekhaColors.Accent,
    onPrimary = LekhaColors.OnAccent,
    primaryContainer = LekhaColors.SurfaceSelected,
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFFC7D2FE),
    onSecondary = LekhaColors.OnAccent,
    secondaryContainer = LekhaColors.SurfaceSelected,
    onSecondaryContainer = Color(0xFFE0E7FF),
    tertiary = Color(0xFFFCD34D),
    onTertiary = LekhaColors.AmberDeep,
    tertiaryContainer = LekhaColors.AmberDeep,
    onTertiaryContainer = Color(0xFFFCD34D),
    error = LekhaColors.RecordingSoft,
    onError = LekhaColors.Background,
    errorContainer = LekhaColors.RecordingDeep,
    onErrorContainer = Color(0xFFFDA4AF),
    background = LekhaColors.Background,
    onBackground = LekhaColors.Text,
    surface = LekhaColors.Background,
    onSurface = LekhaColors.Text,
    surfaceVariant = LekhaColors.SurfaceRaised,
    onSurfaceVariant = LekhaColors.TextMuted,
    surfaceTint = LekhaColors.Accent,
    outline = LekhaColors.TextFaint,
    outlineVariant = LekhaColors.BorderStrong,
    scrim = Color.Black,
    surfaceContainerLowest = LekhaColors.Background,
    surfaceContainerLow = LekhaColors.Surface,
    surfaceContainer = LekhaColors.Surface,
    surfaceContainerHigh = LekhaColors.SurfaceRaised,
    surfaceContainerHighest = LekhaColors.SurfaceSelected,
    surfaceBright = LekhaColors.SurfaceRaised,
    surfaceDim = LekhaColors.Background
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val base = Typography()

private fun TextStyle.heading() = copy(
    fontFamily = LekhaFonts.Heading,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = (-0.02).em
)

private fun TextStyle.body() = copy(fontFamily = LekhaFonts.Body)

private val typography = Typography(
    displayLarge = base.displayLarge.heading(),
    displayMedium = base.displayMedium.heading(),
    displaySmall = base.displaySmall.heading(),
    headlineLarge = base.headlineLarge.heading(),
    headlineMedium = base.headlineMedium.heading(),
    headlineSmall = base.headlineSmall.heading(),
    titleLarge = base.titleLarge.heading(),
    titleMedium = base.titleMedium.heading(),
    titleSmall = base.titleSmall.heading(),
    bodyLarge = base.bodyLarge.body(),
    bodyMedium = base.bodyMedium.body(),
    bodySmall = base.bodySmall.body(),
    labelLarge = base.labelLarge.body(),
    labelMedium = base.labelMedium.body(),
    labelSmall = base.labelSmall.body()
)

@Composable
fun LekhaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes, content = content)
}
