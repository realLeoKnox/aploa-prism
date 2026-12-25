package com.aploa.prismmail

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * AploaMail · 主题设计令牌（Day / Night）。
 * Decode 极客风格取自 prism-mail frontend-decode（提交 043a4280）的 CSS 变量：
 * 画布、面板、卡片、细描边、正文/次要/弱化文字、电光蓝强调与语义色、文件夹粉彩。
 * 0.3.1 起另有一套「简约经典」中性柔和色板（style = VisualStyle.CLASSIC）。
 * 所有颜色只在这里定义，UI 层通过 LocalDecodeColors 读取，避免散落硬编码。
 */
/** 外观模式：跟随系统 / 浅色 / 深色（对应旧版 data-theme 的 system / light / dark）。 */
enum class AppearanceMode(val key: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色");

    companion object {
        fun fromKey(key: String): AppearanceMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/** 视觉风格：Decode 极客（电光蓝/等宽/刻度条/解码动效） / 简约经典（中性柔和、无衬线、关解码动效）。 */
enum class VisualStyle(val key: String, val label: String) {
    DECODE("decode", "Decode 极客"),
    CLASSIC("classic", "简约经典");

    companion object {
        fun fromKey(key: String): VisualStyle =
            entries.firstOrNull { it.key == key } ?: DECODE
    }
}

@Immutable
data class DecodeColors(
    val dark: Boolean,
    val canvas: Color,
    val sheet: Color,
    val reader: Color,
    val card: Color,
    val bgSubtle: Color,
    val bgHover: Color,
    val bgActive: Color,
    val bgInput: Color,
    val bgPill: Color,
    val hairline: Color,
    val borderStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val textFaint: Color,
    val accent: Color,
    val accentHover: Color,
    val accentSoft: Color,
    val accentRing: Color,
    val accentInk: Color,
    val btnPrimaryBg: Color,
    val btnPrimaryText: Color,
    val blue: Color,
    val emerald: Color,
    val amber: Color,
    val rose: Color,
    val toneLemon: Color,
    val toneLime: Color,
    val toneLilac: Color,
    val toneBlush: Color,
    val style: VisualStyle = VisualStyle.DECODE,
) {
    /** 粉彩色块上的墨色（Day/Night 一致）。 */
    val onToneInk: Color get() = Color(0xFF121212)

    /** Decode 极客风格才用等宽点缀与刻度条。 */
    val mono: Boolean get() = style == VisualStyle.DECODE
}

/** Day（浅色，默认）。 */
val DayDecodeColors = DecodeColors(
    dark = false,
    canvas = Color(0xFFEAECEF),
    sheet = Color(0xFFFFFFFF),
    reader = Color(0xFFFFFFFF),
    card = Color(0xFFF2F3F5),
    bgSubtle = Color(0x07121212),      // rgba(18,18,18,0.028)
    bgHover = Color(0x0B121212),       // rgba(18,18,18,0.045)
    bgActive = Color(0x11121212),      // rgba(18,18,18,0.068)
    bgInput = Color(0x0A121212),       // rgba(18,18,18,0.04)
    bgPill = Color(0x0E121212),        // rgba(18,18,18,0.055)
    hairline = Color(0x14121212),      // 细描边 #14121212
    borderStrong = Color(0x21121212),  // rgba(18,18,18,0.13)
    textPrimary = Color(0xFF121212),
    textSecondary = Color(0xFF55595F),
    textMuted = Color(0xFF8D9390),
    textFaint = Color(0xFFC3C3C3),
    accent = Color(0xFF1783FF),
    accentHover = Color(0xFF0B72EA),
    accentSoft = Color(0x171783FF),    // rgba(23,131,255,0.09)
    accentRing = Color(0x331783FF),    // rgba(23,131,255,0.20)
    accentInk = Color(0xFF0A63C9),
    btnPrimaryBg = Color(0xFF121212),
    btnPrimaryText = Color(0xFFFFFFFF),
    blue = Color(0xFF1783FF),
    emerald = Color(0xFF14915A),
    amber = Color(0xFFC98500),
    rose = Color(0xFFE5484D),
    toneLemon = Color(0xFFF4F9A7),
    toneLime = Color(0xFFB3F4A8),
    toneLilac = Color(0xFFDFC8F5),
    toneBlush = Color(0xFFFFD1D4),
)

/** Night（深色）。 */
val NightDecodeColors = DecodeColors(
    dark = true,
    canvas = Color(0xFF101113),
    sheet = Color(0xFF18191B),
    reader = Color(0xFF18191B),
    card = Color(0xFF222326),
    bgSubtle = Color(0x08FFFFFF),      // rgba(255,255,255,0.03)
    bgHover = Color(0x0DFFFFFF),       // rgba(255,255,255,0.05)
    bgActive = Color(0x15FFFFFF),      // rgba(255,255,255,0.082)
    bgInput = Color(0x0BFFFFFF),       // rgba(255,255,255,0.045)
    bgPill = Color(0x12FFFFFF),        // rgba(255,255,255,0.07)
    hairline = Color(0x12FFFFFF),      // 细描边 #12FFFFFF
    borderStrong = Color(0x21FFFFFF),  // rgba(255,255,255,0.13)
    textPrimary = Color(0xFFEEEFF1),
    textSecondary = Color(0xFFA9ADB3),
    textMuted = Color(0xFF7B8086),
    textFaint = Color(0xFF4A4D52),
    accent = Color(0xFF1A8BFF),
    accentHover = Color(0xFF4AA3FF),
    accentSoft = Color(0x241A8BFF),    // rgba(26,139,255,0.14)
    accentRing = Color(0x4D1A8BFF),    // rgba(26,139,255,0.30)
    accentInk = Color(0xFF6FB4FF),
    btnPrimaryBg = Color(0xFFEEEFF1),
    btnPrimaryText = Color(0xFF121212),
    blue = Color(0xFF1A8BFF),
    emerald = Color(0xFF4EC87E),
    amber = Color(0xFFE8A838),
    rose = Color(0xFFF06A6E),
    toneLemon = Color(0xFFB9BF5C),
    toneLime = Color(0xFF7FC075),
    toneLilac = Color(0xFFA88BC9),
    toneBlush = Color(0xFFCC8F95),
)

/** 简约经典 · Day：中性柔和色板（低饱和石板灰蓝强调色、柔和粉彩）。 */
val DayClassicColors = DecodeColors(
    dark = false,
    canvas = Color(0xFFF6F6F7),
    sheet = Color(0xFFFFFFFF),
    reader = Color(0xFFFFFFFF),
    card = Color(0xFFF0F1F3),
    bgSubtle = Color(0x0A121212),
    bgHover = Color(0x12121212),
    bgActive = Color(0x1A121212),
    bgInput = Color(0x0D121212),
    bgPill = Color(0x0F121212),
    hairline = Color(0x1A121212),
    borderStrong = Color(0x2E121212),
    textPrimary = Color(0xFF1B1C1F),
    textSecondary = Color(0xFF5B5F66),
    textMuted = Color(0xFF8B9097),
    textFaint = Color(0xFFC5C8CC),
    accent = Color(0xFF5B6B82),
    accentHover = Color(0xFF4A596E),
    accentSoft = Color(0x175B6B82),
    accentRing = Color(0x335B6B82),
    accentInk = Color(0xFF47576D),
    btnPrimaryBg = Color(0xFF1B1C1F),
    btnPrimaryText = Color(0xFFFFFFFF),
    blue = Color(0xFF5B6B82),
    emerald = Color(0xFF2F855A),
    amber = Color(0xFFB7791F),
    rose = Color(0xFFD14D4D),
    toneLemon = Color(0xFFF1EFCB),
    toneLime = Color(0xFFD2E8D3),
    toneLilac = Color(0xFFE4DDEF),
    toneBlush = Color(0xFFF1D9DB),
    style = VisualStyle.CLASSIC,
)

/** 简约经典 · Night。 */
val NightClassicColors = DecodeColors(
    dark = true,
    canvas = Color(0xFF141516),
    sheet = Color(0xFF1C1D1F),
    reader = Color(0xFF1C1D1F),
    card = Color(0xFF26272A),
    bgSubtle = Color(0x0AFFFFFF),
    bgHover = Color(0x0FFFFFFF),
    bgActive = Color(0x17FFFFFF),
    bgInput = Color(0x0CFFFFFF),
    bgPill = Color(0x12FFFFFF),
    hairline = Color(0x14FFFFFF),
    borderStrong = Color(0x24FFFFFF),
    textPrimary = Color(0xFFECECEE),
    textSecondary = Color(0xFFA8ABB0),
    textMuted = Color(0xFF7C8086),
    textFaint = Color(0xFF4B4D51),
    accent = Color(0xFF9AAFCC),
    accentHover = Color(0xFFB4C6DE),
    accentSoft = Color(0x269AAFCC),
    accentRing = Color(0x4D9AAFCC),
    accentInk = Color(0xFFB4C7DF),
    btnPrimaryBg = Color(0xFFECECEE),
    btnPrimaryText = Color(0xFF141516),
    blue = Color(0xFF9AAFCC),
    emerald = Color(0xFF6FBF8F),
    amber = Color(0xFFD9A441),
    rose = Color(0xFFE07171),
    toneLemon = Color(0xFFB8B98A),
    toneLime = Color(0xFF8FB890),
    toneLilac = Color(0xFFB3A5C9),
    toneBlush = Color(0xFFC99AA0),
    style = VisualStyle.CLASSIC,
)

val LocalDecodeColors = staticCompositionLocalOf { DayDecodeColors }

/** 有效解码动效开关：Decode 极客风格且用户未关闭动效时为 true（经典风格恒为 false）。 */
val LocalDecodeMotion = staticCompositionLocalOf { true }

/** Decode 色世界：电光蓝 + 四种粉彩（lemon / lime / lilac / blush）。 */
enum class ToneKind { BLUE, LEMON, LIME, LILAC, BLUSH }

data class ToneColors(val bg: Color, val fg: Color)

fun DecodeColors.toneOf(kind: ToneKind): ToneColors = when (kind) {
    ToneKind.BLUE -> ToneColors(blue, Color.White)
    ToneKind.LEMON -> ToneColors(toneLemon, onToneInk)
    ToneKind.LIME -> ToneColors(toneLime, onToneInk)
    ToneKind.LILAC -> ToneColors(toneLilac, onToneInk)
    ToneKind.BLUSH -> ToneColors(toneBlush, onToneInk)
}

/** Decode FOLDER_LOOK：文件夹符号（@ ★ ↗ ✎ ×）与对应色世界。 */
fun folderSymbol(folder: String): String = when (folder) {
    "starred" -> "★"
    "sent" -> "↗"
    "drafts" -> "✎"
    "trash" -> "×"
    else -> "@"
}

fun folderTone(folder: String): ToneKind = when (folder) {
    "starred" -> ToneKind.LEMON
    "sent" -> ToneKind.LIME
    "drafts" -> ToneKind.LILAC
    "trash" -> ToneKind.BLUSH
    else -> ToneKind.BLUE
}

/** 收件域色调：从粉彩 + 电光蓝里稳定取一个（同一个域始终同色）。 */
fun domainTone(domain: String): ToneKind {
    val kinds = listOf(
        ToneKind.LEMON, ToneKind.LIME, ToneKind.LILAC, ToneKind.BLUSH, ToneKind.BLUE,
    )
    val key = domain.trim().lowercase()
    if (key.isEmpty()) return ToneKind.BLUE
    var h = 17
    for (ch in key) h = (h * 31 + ch.code) and 0x7FFFFFFF
    return kinds[h % kinds.size]
}

/**
 * 等宽 + tabular-nums：时间、未读徽标、域名/收件人计数、状态条数字。
 * Decode 极客风格用等宽字体；简约经典风格退化为常规无衬线。
 */
@Composable
fun monoTracking(
    size: Int,
    weight: FontWeight = FontWeight.Normal,
    color: Color = Color.Unspecified,
): TextStyle {
    val mono = LocalDecodeColors.current.mono
    return TextStyle(
        fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
        fontFeatureSettings = "tnum",
        fontSize = size.sp,
        fontWeight = weight,
        color = color,
    )
}

/**
 * 主题：外观模式（深浅）× 视觉风格（Decode / 经典），同时把令牌注入 MaterialTheme、
 * LocalDecodeColors 与 LocalDecodeMotion（有效解码动效开关）。
 */
@Composable
fun DecodeTheme(
    dark: Boolean = isSystemInDarkTheme(),
    style: VisualStyle = VisualStyle.DECODE,
    decodeMotion: Boolean = true,
    content: @Composable () -> Unit,
) {
    val c = when (style) {
        VisualStyle.DECODE -> if (dark) NightDecodeColors else DayDecodeColors
        VisualStyle.CLASSIC -> if (dark) NightClassicColors else DayClassicColors
    }
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent,
            onPrimary = Color.White,
            primaryContainer = c.accentSoft,
            onPrimaryContainer = c.accentInk,
            secondary = c.textSecondary,
            onSecondary = c.sheet,
            secondaryContainer = c.bgPill,
            onSecondaryContainer = c.textPrimary,
            tertiary = c.accentInk,
            onTertiary = c.sheet,
            background = c.canvas,
            onBackground = c.textPrimary,
            surface = c.sheet,
            onSurface = c.textPrimary,
            surfaceVariant = c.card,
            onSurfaceVariant = c.textSecondary,
            surfaceTint = Color.Transparent,
            inverseSurface = c.textPrimary,
            inverseOnSurface = c.sheet,
            inversePrimary = c.accentInk,
            error = c.rose,
            onError = Color.White,
            errorContainer = c.rose.copy(alpha = 0.16f),
            onErrorContainer = c.rose,
            outline = c.borderStrong,
            outlineVariant = c.hairline,
            scrim = Color(0x8C121212),
            surfaceBright = c.sheet,
            surfaceContainer = c.card,
            surfaceContainerHigh = c.sheet,
            surfaceContainerHighest = c.sheet,
            surfaceContainerLow = c.sheet,
            surfaceContainerLowest = c.sheet,
            surfaceDim = c.canvas,
        )
    } else {
        lightColorScheme(
            primary = c.accent,
            onPrimary = Color.White,
            primaryContainer = c.accentSoft,
            onPrimaryContainer = c.accentInk,
            secondary = c.textSecondary,
            onSecondary = c.sheet,
            secondaryContainer = c.bgPill,
            onSecondaryContainer = c.textPrimary,
            tertiary = c.accentInk,
            onTertiary = c.sheet,
            background = c.canvas,
            onBackground = c.textPrimary,
            surface = c.sheet,
            onSurface = c.textPrimary,
            surfaceVariant = c.card,
            onSurfaceVariant = c.textSecondary,
            surfaceTint = Color.Transparent,
            inverseSurface = c.textPrimary,
            inverseOnSurface = c.sheet,
            inversePrimary = c.accentInk,
            error = c.rose,
            onError = Color.White,
            errorContainer = c.rose.copy(alpha = 0.12f),
            onErrorContainer = c.rose,
            outline = c.borderStrong,
            outlineVariant = c.hairline,
            scrim = Color(0x47121212),
            surfaceBright = c.sheet,
            surfaceContainer = c.card,
            surfaceContainerHigh = c.sheet,
            surfaceContainerHighest = c.sheet,
            surfaceContainerLow = c.sheet,
            surfaceContainerLowest = c.sheet,
            surfaceDim = c.canvas,
        )
    }
    val effectiveMotion = style == VisualStyle.DECODE && decodeMotion
    CompositionLocalProvider(
        LocalDecodeColors provides c,
        LocalDecodeMotion provides effectiveMotion,
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
