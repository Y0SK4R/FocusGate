package app.focusgate.ui

import android.app.ActivityManager
import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * FocusGate's glass palette. Near-black teal ground, one soft mint accent, dark-teal glass, off-white text.
 * The app is dark-only: the glass look is designed against a dark ground.
 */
object Glass {
    val Background = Color(0xFF0E1514)
    val BackgroundDeep = Color(0xFF081312)
    val Mint = Color(0xFF94D3C9)
    val MintDeep = Color(0xFF72C1B4)
    val Tint = Color(0xFF1F4F4B)
    val Text = Color(0xFFE4EFEC)
    val TextDim = Color(0xFFE4EFEC).copy(alpha = 0.70f)
    val TextFaint = Color(0xFFE4EFEC).copy(alpha = 0.52f)
    val OnMint = Color(0xFF06231F)
    val Warn = Color(0xFFEBC27C)
    val Danger = Color(0xFFF2A99C)
    val Hairline = Color(0xFFE4EFEC).copy(alpha = 0.12f)
}

/**
 * Typography. The system sans (Roboto, or One UI Sans on Samsung) stands in for the reference's SF Pro: same hierarchy
 * (large bold titles, semibold headlines, regular body), tighter tracking on large sizes. No proprietary font is bundled.
 */
object GlassType {
    private val family = FontFamily.Default
    val LargeTitle = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-0.6).sp)
    val Title1 = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.4).sp)
    val Title2 = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.3).sp)
    val Title3 = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp)
    val Headline = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp)
    val Body = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 23.sp)
    val Callout = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp)
    val Subhead = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 20.sp)
    val Footnote = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp)
    val Caption = TextStyle(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, lineHeight = 14.sp, letterSpacing = 0.1.sp)
    val Wheel = TextStyle(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 21.sp, lineHeight = 26.sp)
}

private val GlassColorScheme = darkColorScheme(
    primary = Glass.Mint,
    onPrimary = Glass.OnMint,
    primaryContainer = Glass.Tint,
    onPrimaryContainer = Glass.Text,
    secondary = Glass.Mint,
    onSecondary = Glass.OnMint,
    tertiary = Glass.Warn,
    onTertiary = Color(0xFF2E1D00),
    error = Glass.Danger,
    onError = Color(0xFF3A0F08),
    background = Glass.Background,
    onBackground = Glass.Text,
    surface = Glass.Background,
    onSurface = Glass.Text,
    surfaceVariant = Glass.Tint,
    onSurfaceVariant = Glass.TextDim,
    outline = Glass.TextFaint,
    outlineVariant = Glass.Hairline,
)

private val GlassTypography = Typography(
    displaySmall = GlassType.LargeTitle,
    headlineMedium = GlassType.Title2,
    titleLarge = GlassType.Title3,
    titleMedium = GlassType.Headline,
    bodyLarge = GlassType.Body,
    bodyMedium = GlassType.Subhead,
    bodySmall = GlassType.Footnote,
    labelLarge = GlassType.Headline,
    labelSmall = GlassType.Caption,
)

/** True when the user has turned animations off (Android's "Remove animations" / animator scale 0). */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** What the glass renderer may do on this device right now. */
@Immutable
data class GlassEffects(
    /** Backdrop blur (Android 12+ RenderEffect). When false every surface uses the opaque-tint fallback. */
    val blur: Boolean = false,
)

val LocalGlassEffects = staticCompositionLocalOf { GlassEffects() }

/** Backdrop blur needs RenderEffect (API 31) and is skipped on low-RAM devices or when the user simplified glass. */
fun blurSupported(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        !(context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice

@Composable
private fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    var reduce by remember { mutableStateOf(readReduceMotion(context.contentResolver)) }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduce = readReduceMotion(resolver)
            }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer,
        )
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return reduce
}

private fun readReduceMotion(resolver: android.content.ContentResolver): Boolean =
    Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

@Composable
fun FocusGateTheme(simplifyGlass: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val effects = remember(simplifyGlass) { GlassEffects(blur = !simplifyGlass && blurSupported(context)) }
    CompositionLocalProvider(
        LocalReduceMotion provides rememberReduceMotion(),
        LocalGlassEffects provides effects,
        LocalContentColor provides Glass.Text,
    ) {
        MaterialTheme(colorScheme = GlassColorScheme, typography = GlassTypography, content = content)
    }
}

/** Motion tokens. Microinteractions 150 to 220 ms, navigation 280 to 420 ms, springs with almost no overshoot. */
object Motion {
    const val Micro = 180
    const val Fade = 220
    const val Navigate = 340

    /** Apple-like ease: quick start, long soft landing. */
    val Standard = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    fun <T> sheetSpring(): AnimationSpec<T> = spring(dampingRatio = 0.88f, stiffness = 380f)
    fun <T> settleSpring(): AnimationSpec<T> = spring(dampingRatio = 0.92f, stiffness = 520f)
    fun <T> pressSpring(): AnimationSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
}

/** The app's standard tween; collapses to an instant change when motion is reduced. */
@Composable
fun <T> calmSpec(durationMillis: Int = Motion.Fade): AnimationSpec<T> =
    if (LocalReduceMotion.current) snap() else tween(durationMillis, easing = Motion.Standard)

/** [spring]-based spec that collapses when motion is reduced. */
@Composable
fun <T> springOrSnap(spec: AnimationSpec<T>): AnimationSpec<T> = if (LocalReduceMotion.current) snap() else spec
