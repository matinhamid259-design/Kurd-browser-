package com.example.ui.theme

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.example.localization.AppLanguage
import com.example.localization.LocalBrowserStrings
import com.example.localization.stringsFor
import com.example.theme.BrowserThemeConfig
import com.example.theme.ThemePreset

val LocalBrowserThemeConfig = staticCompositionLocalOf { BrowserThemeConfig.DefaultThemes.first() }
val LocalReducedMotion = staticCompositionLocalOf { false }

private fun isEffectiveDark(config: BrowserThemeConfig, isSystemDark: Boolean, isPrivateMode: Boolean): Boolean = when {
    isPrivateMode -> true
    config.preset == ThemePreset.LIGHT -> false
    config.preset == ThemePreset.DARK ||
        config.preset == ThemePreset.MIDNIGHT ||
        config.preset == ThemePreset.PURPLE -> true
    else -> isSystemDark
}

fun buildColorScheme(config: BrowserThemeConfig, isSystemDark: Boolean, isPrivateMode: Boolean): ColorScheme {
    val accent = if (isPrivateMode) PrivateAccent else Color(config.accentColorHex)
    val effectiveDark = isEffectiveDark(config, isSystemDark, isPrivateMode)

    if (isPrivateMode) {
        return darkColorScheme(
            primary = accent,
            onPrimary = Color(0xFF190B2E),
            primaryContainer = Color(0xFF392359),
            onPrimaryContainer = Color(0xFFF2E7FE),
            secondary = Color(0xFF9F7AEA),
            onSecondary = Color(0xFF190B2E),
            background = PrivateBg,
            onBackground = Color(0xFFF3EFFA),
            surface = PrivateSurface,
            onSurface = Color(0xFFF3EFFA),
            surfaceVariant = Color(0xFF2B2142),
            onSurfaceVariant = Color(0xFFC9BEDE),
            outline = Color(0xFF4B3D6B)
        )
    }

    return when {
        !effectiveDark -> {
            lightColorScheme(
                primary = accent,
                onPrimary = Color.White,
                primaryContainer = lerp(accent, Color.White, 0.84f),
                onPrimaryContainer = lerp(accent, Color.Black, 0.55f),
                secondary = KurdGold,
                onSecondary = KurdDeepNavy,
                secondaryContainer = Color(0xFFFFF3D1),
                onSecondaryContainer = Color(0xFF422E00),
                background = KurdSurfaceLight,
                onBackground = Color(0xFF111827),
                surface = Color.White,
                onSurface = Color(0xFF111827),
                surfaceVariant = KurdSurfaceContainerLight,
                onSurfaceVariant = Color(0xFF4B5563),
                outline = Color(0xFFD1D5DB)
            )
        }
        config.preset == ThemePreset.MIDNIGHT -> {
            darkColorScheme(
                primary = accent,
                onPrimary = Color(0xFF04141F),
                primaryContainer = lerp(accent, MidnightBg, 0.72f),
                onPrimaryContainer = lerp(accent, Color.White, 0.78f),
                secondary = KurdGold,
                onSecondary = MidnightBg,
                background = MidnightBg,
                onBackground = Color(0xFFF1F5F9),
                surface = MidnightSurface,
                onSurface = Color(0xFFF1F5F9),
                surfaceVariant = MidnightSurfaceVariant,
                onSurfaceVariant = Color(0xFF94A3B8),
                outline = Color(0xFF243047)
            )
        }
        config.preset == ThemePreset.PURPLE -> {
            darkColorScheme(
                primary = accent,
                onPrimary = Color(0xFF1B0933),
                primaryContainer = lerp(accent, PurpleBg, 0.68f),
                onPrimaryContainer = lerp(accent, Color.White, 0.8f),
                secondary = KurdGold,
                onSecondary = PurpleBg,
                background = PurpleBg,
                onBackground = Color(0xFFF5F3FF),
                surface = PurpleSurface,
                onSurface = Color(0xFFF5F3FF),
                surfaceVariant = PurpleSurfaceVariant,
                onSurfaceVariant = Color(0xFFC4B5FD),
                outline = Color(0xFF42316E)
            )
        }
        else -> {
            darkColorScheme(
                primary = accent,
                onPrimary = Color(0xFF062016),
                primaryContainer = lerp(accent, KurdDeepNavy, 0.72f),
                onPrimaryContainer = lerp(accent, Color.White, 0.78f),
                secondary = KurdGold,
                onSecondary = KurdDeepNavy,
                background = KurdDeepNavy,
                onBackground = Color(0xFFF8FAFC),
                surface = KurdSlateDark,
                onSurface = Color(0xFFF8FAFC),
                surfaceVariant = Color(0xFF242E47),
                onSurfaceVariant = Color(0xFF94A3B8),
                outline = Color(0xFF334155)
            )
        }
    }
}

@Composable
fun KurdBrowserTheme(
    themeConfig: BrowserThemeConfig,
    language: AppLanguage,
    isPrivateMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isSystemDark = isSystemInDarkTheme()
    val effectiveDark = isEffectiveDark(themeConfig, isSystemDark, isPrivateMode)
    val colorScheme = remember(themeConfig, isSystemDark, isPrivateMode) {
        buildColorScheme(themeConfig, isSystemDark, isPrivateMode)
    }
    SideEffect {
        val activity = context.findComponentActivity() ?: return@SideEffect
        val style = if (effectiveDark) {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        }
        runCatching {
            activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        }
    }
    val reducedMotion = remember(context) {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val strings = remember(language) { stringsFor(language) }
    val typography = remember(language) { typographyFor(language) }

    CompositionLocalProvider(
        LocalBrowserThemeConfig provides themeConfig,
        LocalReducedMotion provides reducedMotion,
        LocalLayoutDirection provides layoutDirection,
        LocalBrowserStrings provides strings
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content
        )
    }
}

private tailrec fun Context.findComponentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> null
}
