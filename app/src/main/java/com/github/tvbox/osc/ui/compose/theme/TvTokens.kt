package com.github.tvbox.osc.ui.compose.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Centralized 10-Foot Compose for TV Design Tokens.
 * Mapped from docs/design-delivery/design-tokens.json & design-spec.html
 * against the 1920x1080 (960x540dp) television canvas.
 */
object TvTokens {

    object SafeInset {
        val Horizontal = 48.dp
        val Vertical = 27.dp
    }

    object Layout {
        const val HomeShelfColumns = 5
        const val CategoryGridColumns = 5
        const val SearchThumbColumns = 3
        const val PosterAspectRatio = 2f / 3f
        val CardGapHome = 12.dp
        val CardGapGrid = 16.dp
        val TopBarHeight = 68.dp
    }

    object Colors {
        // Core TV Surfaces
        val Background = Color(0xFF07090D)
        val Surface1 = Color(0xFF11151E)
        val Surface2 = Color(0xFF181E2B)
        val Surface3 = Color(0xFF222A3B)

        // Text Hierarchy (WCAG AA >= 4.5:1 on dark surfaces)
        val TextPrimary = Color(0xFFF5F7FA)
        val TextSecondary = Color(0xC2EBF0F8) // rgba(235, 240, 248, 0.76)
        val TextMuted = Color(0x8FD7E0EE)     // rgba(215, 224, 238, 0.56)

        // Brand & Semantic Accents
        val Accent = Color(0xFFF5F7FA)
        val AccentBlue = Color(0xFF5EA6FF)
        val AccentBlueFill = Color(0x3D5EA6FF)    // rgba(94, 166, 255, 0.24)
        val AccentBlueBorder = Color(0xAD5EA6FF)  // rgba(94, 166, 255, 0.68)
        val AccentCyan = Color(0xFF4DD4D0)
        val Danger = Color(0xFFFF5D6C)
        val DangerFill = Color(0x33FF5D6C)
        val DangerBorder = Color(0x8CFF5D6C)
        val Success = Color(0xFF45D483)
        val Warning = Color(0xFFF5B841)

        // Focus System (10-Foot 0.2s legibility)
        val FocusFill = Color(0xFFF5F7FA)
        val FocusInk = Color(0xFF0B0E14)
        val FocusRing = Color(0xF5FFFFFF)       // rgba(255, 255, 255, 0.96)
        val FocusTabBg = Color(0x29FFFFFF)      // rgba(255, 255, 255, 0.16)
        val FocusGlow = Color(0x38FFFFFF)       // rgba(255, 255, 255, 0.22)

        // Liquid Glass Tokens (Haze 2.2.0 on regular pages ONLY)
        val GlassDockBgTop = Color(0x21FFFFFF)    // rgba(255, 255, 255, 0.13)
        val GlassDockBgBottom = Color(0x0FFFFFFF) // rgba(255, 255, 255, 0.06)
        val GlassDockBorder = Color(0x38FFFFFF)   // rgba(255, 255, 255, 0.22)
        val GlassDockTint = Color(0x66121722)     // subtle dark obsidian tint behind Haze glass
        val GlassPanelBg = Color(0xB8141924)      // rgba(20, 25, 36, 0.72)
        val GlassPanelBorder = Color(0x2EFFFFFF)  // rgba(255, 255, 255, 0.18)
        val GlassPillBg = Color(0x1CFFFFFF)       // rgba(255, 255, 255, 0.11)
        val GlassPillBorder = Color(0x2EFFFFFF)   // rgba(255, 255, 255, 0.18)

        // Solid Fallback Tokens (Low-RAM / non-HW-accel / user Fallback preference)
        val FallbackDockBgTop = Color(0xED181D28)    // rgba(24, 29, 40, 0.93)
        val FallbackDockBgBottom = Color(0xF210141D) // rgba(16, 20, 29, 0.95)
        val FallbackDockBorder = Color(0x24FFFFFF)   // rgba(255, 255, 255, 0.14)
        val FallbackPanelBg = Color(0xF512161F)      // rgba(18, 22, 31, 0.96)
        val FallbackPanelBorder = Color(0x24FFFFFF)  // rgba(255, 255, 255, 0.14)
        val FallbackPillBg = Color(0xEB1C2230)       // rgba(28, 34, 48, 0.92)

        // Video Overlay Scrim Tokens (STRICTLY NO BLUR over SurfaceView / TextureView)
        val VideoScrimTopBrush = Brush.verticalGradient(
            0f to Color(0xE605070B), 0.60f to Color(0x7305070B), 1f to Color(0x0005070B),
        )
        val VideoScrimBottomBrush = Brush.verticalGradient(
            0f to Color(0x0005070B), 0.45f to Color(0xB805070B), 1f to Color(0xF005070B),
        )
        val VideoDrawerBg = Color(0xEB0B0E15)     // rgba(11, 14, 21, 0.92)
        val VideoDrawerBorder = Color(0x24FFFFFF) // rgba(255, 255, 255, 0.14)

        // Poster / Card / Modal Backdrop Helpers
        val CardFrameTop = Color(0xFF1A2130)
        val CardFrameBottom = Color(0xFF0F131C)
        val CardFrameBorder = Color(0x24FFFFFF)
        val BadgeDarkBg = Color(0xD6080B10)       // rgba(8, 11, 16, 0.84)
        val BadgeRemarkText = Color(0xFFDCE9FF)
        val ModalScrim = Color(0xB804060A)        // rgba(4, 6, 10, 0.72)

        val GlassDockBrush: Brush
            get() = Brush.verticalGradient(listOf(GlassDockBgTop, GlassDockBgBottom))

        val FallbackDockBrush: Brush
            get() = Brush.verticalGradient(listOf(FallbackDockBgTop, FallbackDockBgBottom))

        val CardFrameBrush: Brush
            get() = Brush.linearGradient(listOf(CardFrameTop, CardFrameBottom))

    }

    object Blur {
        val DockRadius = 21.dp   // 28px * 0.75
        val PanelRadius = 18.dp  // 24px * 0.75
    }

    object Radii {
        val DockTop = 20.dp      // ~26-28px * 0.75; bottom corners are 0.dp (straight cut)
        val Card = 11.dp         // 14px * 0.75
        val Modal = 16.dp        // 20px * 0.75
        val Pill = 999.dp
        val Small = 6.dp         // 8px * 0.75

        val DockShape = RoundedCornerShape(topStart = DockTop, topEnd = DockTop, bottomStart = 0.dp, bottomEnd = 0.dp)
        val CardShape = RoundedCornerShape(Card)
        val ModalShape = RoundedCornerShape(Modal)
        val PillShape = RoundedCornerShape(Pill)
        val SmallShape = RoundedCornerShape(Small)
    }

    object Focus {
        const val CardScale = 1.075f
        const val ButtonScale = 1.05f
        const val IconButtonScale = 1.10f
        const val TabScale = 1.04f
        val RingWidth = 2.5.dp
    }

    object Motion {
        const val FocusDurationMs = 190
        const val BackdropDurationMs = 300
        val EaseSpring = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
        val EaseOut = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    }

    object Type {
        // 原型 1280 × 720 映射到电视 960 × 540 dp，默认字体缩放下每 CSS px 对应 0.75 sp。
        val HeroTitle = 37.5.sp
        val HeroTitleCompact = 30.sp
        val ModalTitle = 22.5.sp
        val SectionTitle = 18.75.sp
        val TopBarTab = 20.25.sp
        val TopBarClock = 22.5.sp
        val Source = 17.25.sp
        val RecommendationTab = 16.5.sp
        val Button = 18.sp
        val Body = 18.sp
        val PosterTitle = 18.sp
        val Caption = 16.5.sp
        val Badge = 15.75.sp
    }
}
