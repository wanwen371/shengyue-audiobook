package com.shengyue.audiobook.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Unified design tokens strictly implementing DESIGN.md — **Onyx Chapters**.
 *
 * Chrome ladder (dark, home mode):
 *   Page (#000000) -> Sheet (#17171A) -> Key (#2E2E31) -> Lift (#3D3C41)
 * Accent:
 *   Pure White (#FFFFFF) with Pure Black (#000000) content. No accent hue in chrome.
 * Colour enters ONLY via content: 16:9 posters & hue-flooded item cards.
 */
object OnyxTokens {
    // ── Dark Chrome (Primary Mode) ────────────────────────────────────────────
    val Page = Color(0xFF000000)
    val Sheet = Color(0xFF17171A)
    val Key = Color(0xFF2E2E31)
    val Lift = Color(0xFF3D3C41)
    val White = Color(0xFFFFFFFF)
    val OnWhite = Color(0xFF000000)

    // ── Dark Text Hierarchy ───────────────────────────────────────────────────
    val Ink = Color(0xFFFFFFFF)
    val Ink2 = Color(0xFFB8B7BC)
    val Ink3 = Color(0xFF77767B)

    // ── Scrims & Only Allowed Stroke ──────────────────────────────────────────
    val ScrimBadge = Color.Black.copy(alpha = 0.72f)
    val ScrimControl = Color.Black.copy(alpha = 0.30f)
    val ScrimDisc = Color.Black.copy(alpha = 0.26f)
    val ScrimStageBadge = Color.Black.copy(alpha = 0.48f)
    val ScrimStageBtn = Color.Black.copy(alpha = 0.42f)
    val ScrimModal = Color.Black.copy(alpha = 0.50f)
    val CapsuleEdge = Color.White.copy(alpha = 0.08f)

    // ── Light Mode (Secondary) ────────────────────────────────────────────────
    val LightPage = Color(0xFFF2F2F4)
    val LightSheet = Color(0xFFFFFFFF)
    val LightKey = Color(0xFFE6E6EA)
    val LightLift = Color(0xFFD2D2D8)
    val LightInk = Color(0xFF111113)
    val LightInk2 = Color(0xFF5E5D63)
    val LightInk3 = Color(0xFF9A999F)

    // ── Corner Radii ──────────────────────────────────────────────────────────
    val RadiusBadge = 5.dp
    val RadiusThumbMini = 7.dp
    val RadiusThumbNow = 8.dp
    val RadiusThumb = 10.dp
    val RadiusKey = 13.dp
    val RadiusStepRow = 16.dp
    val RadiusRow = 19.dp
    val RadiusNowBar = 20.dp
    val RadiusTile = 22.dp
    val RadiusStage = 24.dp
    val RadiusCard = 30.dp

    // ── Spacing & Metrics ─────────────────────────────────────────────────────
    val SurfaceInset = 12.dp
    val StageInset = 8.dp
    val TextMargin = 20.dp
    val RailHeight = 4.dp
    val RailGap = 4.dp
    val RailMiniHeight = 3.dp
    val RailMiniGap = 3.dp
    val BottomFadeHeight = 144.dp

    // ── Control Dimensions ────────────────────────────────────────────────────
    val SmallDisc = 38.dp
    val HeaderDisc = 40.dp
    val SquareKeySize = 46.dp
    val FlankDisc = 58.dp
    val PrimaryDisc = 84.dp
    val PrimaryDiscCompact = 74.dp
    val CapsuleBtnHeight = 46.dp
    val StatusDisc = 28.dp

    // ── Typography Metrics ────────────────────────────────────────────────────
    val HeroFigureSize = 56.sp
    val PageTitleSize = 32.sp
    val TileFigureSize = 30.sp
    val StageTitleSize = 24.sp
    val PartNameSize = 19.sp
    val SectionHeadSize = 17.sp
    val RowTitleSize = 16.sp
    val CapsLabelSize = 11.sp
    val CapsTracking = 0.6.sp

    // ── Content Hue Pairs (Posters & Hue Cards Only) ──────────────────────────
    data class PosterPalette(
        val topLeft: Color,
        val bottomRight: Color,
        val motif: Color,
        val quiet: Color,
        val cardTop: Color,
        val cardMid: Color,
        val cardBottom: Color,
        val motifStyle: Int,
    )

    val PosterPalettes: List<PosterPalette> = listOf(
        // Vermilion
        PosterPalette(
            topLeft = Color(0xFFE8452C),
            bottomRight = Color(0xFFB8220F),
            motif = Color(0xFFFFE9D6),
            quiet = Color(0xFF7C150A),
            cardTop = Color(0xFFE23A22),
            cardMid = Color(0xFFA8200F),
            cardBottom = Color(0xFF3E1512),
            motifStyle = 0,
        ),
        // Navy
        PosterPalette(
            topLeft = Color(0xFF243272),
            bottomRight = Color(0xFF121A44),
            motif = Color(0xFFF7B23B),
            quiet = Color(0xFF3B4C96),
            cardTop = Color(0xFF2F3F8E),
            cardMid = Color(0xFF1B2458),
            cardBottom = Color(0xFF12152E),
            motifStyle = 1,
        ),
        // Teal
        PosterPalette(
            topLeft = Color(0xFF2F7479),
            bottomRight = Color(0xFF194449),
            motif = Color(0xFFD7F2E8),
            quiet = Color(0xFF7FC4BE),
            cardTop = Color(0xFF2F7479),
            cardMid = Color(0xFF1B4B50),
            cardBottom = Color(0xFF0E2124),
            motifStyle = 2,
        ),
        // Sun
        PosterPalette(
            topLeft = Color(0xFFF6CF55),
            bottomRight = Color(0xFFEBA736),
            motif = Color(0xFF1D2440),
            quiet = Color(0xFFCC8E24),
            cardTop = Color(0xFFEBA736),
            cardMid = Color(0xFF8C621C),
            cardBottom = Color(0xFF241B0D),
            motifStyle = 3,
        ),
        // Violet
        PosterPalette(
            topLeft = Color(0xFF7C5CF2),
            bottomRight = Color(0xFF4428A8),
            motif = Color(0xFFF3EDFF),
            quiet = Color(0xFF5D3FD3),
            cardTop = Color(0xFF7C5CF2),
            cardMid = Color(0xFF4428A8),
            cardBottom = Color(0xFF1B1238),
            motifStyle = 4,
        ),
        // Bone
        PosterPalette(
            topLeft = Color(0xFFEFE8DC),
            bottomRight = Color(0xFFD8CDBB),
            motif = Color(0xFF23201C),
            quiet = Color(0xFFD8452F),
            cardTop = Color(0xFF6B655D),
            cardMid = Color(0xFF3E3A35),
            cardBottom = Color(0xFF1C1A18),
            motifStyle = 5,
        ),
        // Pink
        PosterPalette(
            topLeft = Color(0xFFF497AE),
            bottomRight = Color(0xFFE2648A),
            motif = Color(0xFF4A1230),
            quiet = Color(0xFFBA446A),
            cardTop = Color(0xFFD95980),
            cardMid = Color(0xFF7E2B46),
            cardBottom = Color(0xFF261019),
            motifStyle = 6,
        ),
    )

    fun paletteFor(seed: Long, title: String = ""): PosterPalette {
        val h = if (seed != 0L) seed else title.hashCode().toLong()
        val idx = ((h % PosterPalettes.size) + PosterPalettes.size) % PosterPalettes.size
        return PosterPalettes[idx.toInt()]
    }
}
