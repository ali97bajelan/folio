package com.example.folio.presentation.window

import com.example.folio.presentation.design.FolioWindowTokens

/** The top-level navigation treatment selected for the usable window region. */
enum class FolioNavigationPresentation {
    BOTTOM_BAR,
    START_RAIL,
}

enum class FolioFoldOrientation {
    VERTICAL,
    HORIZONTAL,
}

enum class FolioFoldOcclusion {
    NONE,
    FULL,
}

/** Rectangles and inset values use dp in the current app-window coordinate space. */
data class FolioWindowBounds(
    val leftDp: Float,
    val topDp: Float,
    val rightDp: Float,
    val bottomDp: Float,
) {
    val widthDp: Float get() = (rightDp - leftDp).coerceAtLeast(0f)
    val heightDp: Float get() = (bottomDp - topDp).coerceAtLeast(0f)
    val area: Double get() = widthDp.toDouble() * heightDp.toDouble()
    val isEmpty: Boolean get() = widthDp <= 0f || heightDp <= 0f
}

data class FolioWindowInsets(
    val leftDp: Float = 0f,
    val topDp: Float = 0f,
    val rightDp: Float = 0f,
    val bottomDp: Float = 0f,
)

data class FolioWindowFold(
    val bounds: FolioWindowBounds,
    val orientation: FolioFoldOrientation,
    val isSeparating: Boolean,
    val occlusion: FolioFoldOcclusion,
)

data class FolioWindowLayoutInput(
    /** Current app-window bounds, with a window-local origin. */
    val windowBounds: FolioWindowBounds,
    /** System bars and cutouts. IME insets are kept separate and do not affect navigation. */
    val safeDrawingInsets: FolioWindowInsets = FolioWindowInsets(),
    val imeInsets: FolioWindowInsets = FolioWindowInsets(),
    val foldingFeatures: List<FolioWindowFold> = emptyList(),
) {
    /** Bounds after persistent system and cutout insets, before fold partitioning. */
    val safeDrawingBounds: FolioWindowBounds
        get() = safeDrawingInsets.applyTo(windowBounds)
}

data class FolioWindowLayout(
    val usableBounds: FolioWindowBounds,
    val navigationPresentation: FolioNavigationPresentation,
) {
    val standardContentWidthDp: Float
        get() = minOf(usableBounds.widthDp, FolioWindowTokens.Content.standardMaxWidth.value)

    val formContentWidthDp: Float
        get() = minOf(usableBounds.widthDp, FolioWindowTokens.Content.formMaxWidth.value)
}

/** Resolves navigation and the one safe contiguous region used by the app shell. */
object FolioWindowLayoutPolicy {
    fun resolve(
        input: FolioWindowLayoutInput,
        isRtl: Boolean,
    ): FolioWindowLayout {
        var usableBounds = input.safeDrawingBounds

        input.foldingFeatures
            .asSequence()
            .filter { it.isSeparating || it.occlusion == FolioFoldOcclusion.FULL }
            .forEach { fold ->
                val regions = usableBounds.splitBy(fold) ?: return@forEach
                usableBounds = when {
                    regions.isEmpty() -> usableBounds.emptyAtStart()
                    regions.size == 1 -> regions.single()
                    else -> chooseRegion(regions[0], regions[1], fold.orientation, isRtl)
                }
            }

        val navigationPresentation = if (
            usableBounds.widthDp < FolioWindowTokens.Navigation.railMinWidth.value ||
            usableBounds.heightDp < FolioWindowTokens.Navigation.railMinHeight.value
        ) {
            FolioNavigationPresentation.BOTTOM_BAR
        } else {
            FolioNavigationPresentation.START_RAIL
        }

        return FolioWindowLayout(
            usableBounds = usableBounds,
            navigationPresentation = navigationPresentation,
        )
    }

    private fun chooseRegion(
        first: FolioWindowBounds,
        second: FolioWindowBounds,
        orientation: FolioFoldOrientation,
        isRtl: Boolean,
    ): FolioWindowBounds {
        if (first.area > second.area) return first
        if (second.area > first.area) return second

        return when (orientation) {
            FolioFoldOrientation.VERTICAL -> if (isRtl) second else first
            FolioFoldOrientation.HORIZONTAL -> first
        }
    }

    private fun FolioWindowBounds.splitBy(fold: FolioWindowFold): List<FolioWindowBounds>? {
        val feature = fold.bounds
        return when (fold.orientation) {
            FolioFoldOrientation.VERTICAL -> {
                if (feature.bottomDp < topDp || feature.topDp > bottomDp ||
                    feature.rightDp < leftDp || feature.leftDp > rightDp ||
                    feature.topDp > topDp || feature.bottomDp < bottomDp
                ) {
                    return null
                }

                val left = FolioWindowBounds(
                    leftDp = leftDp,
                    topDp = topDp,
                    rightDp = feature.leftDp.coerceIn(leftDp, rightDp),
                    bottomDp = bottomDp,
                )
                val right = FolioWindowBounds(
                    leftDp = feature.rightDp.coerceIn(leftDp, rightDp),
                    topDp = topDp,
                    rightDp = rightDp,
                    bottomDp = bottomDp,
                )
                listOf(left, right).filterNot(FolioWindowBounds::isEmpty)
            }

            FolioFoldOrientation.HORIZONTAL -> {
                if (feature.rightDp < leftDp || feature.leftDp > rightDp ||
                    feature.bottomDp < topDp || feature.topDp > bottomDp ||
                    feature.leftDp > leftDp || feature.rightDp < rightDp
                ) {
                    return null
                }

                val top = FolioWindowBounds(
                    leftDp = leftDp,
                    topDp = topDp,
                    rightDp = rightDp,
                    bottomDp = feature.topDp.coerceIn(topDp, bottomDp),
                )
                val bottom = FolioWindowBounds(
                    leftDp = leftDp,
                    topDp = feature.bottomDp.coerceIn(topDp, bottomDp),
                    rightDp = rightDp,
                    bottomDp = bottomDp,
                )
                listOf(top, bottom).filterNot(FolioWindowBounds::isEmpty)
            }
        }
    }

    private fun FolioWindowBounds.emptyAtStart(): FolioWindowBounds =
        FolioWindowBounds(leftDp, topDp, leftDp, topDp)
}

private fun FolioWindowInsets.applyTo(bounds: FolioWindowBounds): FolioWindowBounds {
    val safeLeft = (bounds.leftDp + leftDp.coerceAtLeast(0f)).coerceIn(bounds.leftDp, bounds.rightDp)
    val safeTop = (bounds.topDp + topDp.coerceAtLeast(0f)).coerceIn(bounds.topDp, bounds.bottomDp)
    val safeRight = (bounds.rightDp - rightDp.coerceAtLeast(0f)).coerceIn(safeLeft, bounds.rightDp)
    val safeBottom = (bounds.bottomDp - bottomDp.coerceAtLeast(0f)).coerceIn(safeTop, bounds.bottomDp)
    return FolioWindowBounds(safeLeft, safeTop, safeRight, safeBottom)
}
