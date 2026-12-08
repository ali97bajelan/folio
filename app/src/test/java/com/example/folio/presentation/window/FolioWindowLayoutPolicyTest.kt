package com.example.folio.presentation.window

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolioWindowLayoutPolicyTest {
    @Test
    fun widthBelow600UsesBottomBarAnd600UsesStartRail() {
        assertEquals(
            FolioNavigationPresentation.BOTTOM_BAR,
            resolve(width = 599f, height = 800f).navigationPresentation,
        )
        assertEquals(
            FolioNavigationPresentation.START_RAIL,
            resolve(width = 600f, height = 800f).navigationPresentation,
        )
    }

    @Test
    fun standardContentWidthTracks839AndCapsAt840Dp() {
        assertEquals(839f, resolve(width = 839f, height = 800f).standardContentWidthDp, 0f)
        assertEquals(840f, resolve(width = 840f, height = 800f).standardContentWidthDp, 0f)
        assertEquals(840f, resolve(width = 1_000f, height = 800f).standardContentWidthDp, 0f)
        assertEquals(600f, resolve(width = 1_000f, height = 800f).formContentWidthDp, 0f)
    }

    @Test
    fun heightBelow480UsesBottomBarAnd480UsesStartRail() {
        assertEquals(
            FolioNavigationPresentation.BOTTOM_BAR,
            resolve(width = 700f, height = 479f).navigationPresentation,
        )
        assertEquals(
            FolioNavigationPresentation.START_RAIL,
            resolve(width = 700f, height = 480f).navigationPresentation,
        )
    }

    @Test
    fun splitWindowUsesCurrentAppWindowBounds() {
        val narrowSplitWindow = resolve(width = 560f, height = 800f)
        val wideSplitWindow = resolve(width = 640f, height = 800f)

        assertEquals(FolioNavigationPresentation.BOTTOM_BAR, narrowSplitWindow.navigationPresentation)
        assertEquals(FolioNavigationPresentation.START_RAIL, wideSplitWindow.navigationPresentation)
    }

    @Test
    fun verticalSeparatingFoldChoosesLargestRegionAndUsesLogicalStartForTies() {
        val fold = FolioWindowFold(
            bounds = FolioWindowBounds(leftDp = 495f, topDp = 0f, rightDp = 505f, bottomDp = 800f),
            orientation = FolioFoldOrientation.VERTICAL,
            isSeparating = true,
            occlusion = FolioFoldOcclusion.NONE,
        )

        val ltr = resolve(width = 1_000f, height = 800f, folds = listOf(fold), isRtl = false)
        val rtl = resolve(width = 1_000f, height = 800f, folds = listOf(fold), isRtl = true)

        assertEquals(0f, ltr.usableBounds.leftDp, 0f)
        assertEquals(495f, ltr.usableBounds.rightDp, 0f)
        assertEquals(505f, rtl.usableBounds.leftDp, 0f)
        assertEquals(1_000f, rtl.usableBounds.rightDp, 0f)
    }

    @Test
    fun horizontalSeparatingFoldUsesTopRegionForEqualAreas() {
        val fold = FolioWindowFold(
            bounds = FolioWindowBounds(leftDp = 0f, topDp = 495f, rightDp = 800f, bottomDp = 505f),
            orientation = FolioFoldOrientation.HORIZONTAL,
            isSeparating = true,
            occlusion = FolioFoldOcclusion.NONE,
        )

        val layout = resolve(width = 800f, height = 1_000f, folds = listOf(fold))

        assertEquals(0f, layout.usableBounds.topDp, 0f)
        assertEquals(495f, layout.usableBounds.bottomDp, 0f)
    }

    @Test
    fun cutoutInsetsReduceTheUsableBoundsBeforeSelectingNavigation() {
        val layout = resolve(
            width = 600f,
            height = 800f,
            safeDrawingInsets = FolioWindowInsets(leftDp = 24f, rightDp = 24f, topDp = 30f),
        )

        assertEquals(24f, layout.usableBounds.leftDp, 0f)
        assertEquals(576f, layout.usableBounds.rightDp, 0f)
        assertEquals(30f, layout.usableBounds.topDp, 0f)
        assertEquals(FolioNavigationPresentation.BOTTOM_BAR, layout.navigationPresentation)
    }

    @Test
    fun nonseparatingNonoccludingCreaseLeavesFullSafeRegionAvailable() {
        val crease = FolioWindowFold(
            bounds = FolioWindowBounds(leftDp = 399f, topDp = 0f, rightDp = 401f, bottomDp = 800f),
            orientation = FolioFoldOrientation.VERTICAL,
            isSeparating = false,
            occlusion = FolioFoldOcclusion.NONE,
        )

        val layout = resolve(width = 800f, height = 800f, folds = listOf(crease))

        assertEquals(FolioWindowBounds(0f, 0f, 800f, 800f), layout.usableBounds)
    }

    @Test
    fun fullOcclusionSplitsTheUsableRegionEvenWithoutSeparatingFlag() {
        val fold = FolioWindowFold(
            bounds = FolioWindowBounds(leftDp = 398f, topDp = 0f, rightDp = 402f, bottomDp = 800f),
            orientation = FolioFoldOrientation.VERTICAL,
            isSeparating = false,
            occlusion = FolioFoldOcclusion.FULL,
        )

        val layout = resolve(width = 800f, height = 800f, folds = listOf(fold))

        assertTrue(layout.usableBounds.widthDp < 400f)
    }

    @Test
    fun changingOnlyImeInsetsDoesNotChangeNavigationOrUsableRegion() {
        val baselineInput = input(width = 700f, height = 600f)
        val keyboardInput = baselineInput.copy(imeInsets = FolioWindowInsets(bottomDp = 320f))

        val baseline = FolioWindowLayoutPolicy.resolve(baselineInput, isRtl = false)
        val withKeyboard = FolioWindowLayoutPolicy.resolve(keyboardInput, isRtl = false)

        assertEquals(baseline.navigationPresentation, withKeyboard.navigationPresentation)
        assertEquals(baseline.usableBounds, withKeyboard.usableBounds)
        assertNotEquals(keyboardInput.imeInsets, baselineInput.imeInsets)
    }

    private fun resolve(
        width: Float,
        height: Float,
        safeDrawingInsets: FolioWindowInsets = FolioWindowInsets(),
        folds: List<FolioWindowFold> = emptyList(),
        isRtl: Boolean = false,
    ): FolioWindowLayout = FolioWindowLayoutPolicy.resolve(
        input(
            width = width,
            height = height,
            safeDrawingInsets = safeDrawingInsets,
            folds = folds,
        ),
        isRtl = isRtl,
    )

    private fun input(
        width: Float,
        height: Float,
        safeDrawingInsets: FolioWindowInsets = FolioWindowInsets(),
        folds: List<FolioWindowFold> = emptyList(),
    ) = FolioWindowLayoutInput(
        windowBounds = FolioWindowBounds(leftDp = 0f, topDp = 0f, rightDp = width, bottomDp = height),
        safeDrawingInsets = safeDrawingInsets,
        foldingFeatures = folds,
    )
}
