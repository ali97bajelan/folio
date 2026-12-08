package com.example.folio.presentation.window

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Reads the current app-window size, system safe insets, IME insets, and live fold data.
 *
 * Configuration dimensions and WindowManager folding bounds use a window-local origin. Safe
 * insets include system bars and cutouts. An empty fold list is the full-window fallback until
 * WindowInfoTracker emits the current layout.
 */
@Composable
fun rememberFolioWindowLayoutInput(): FolioWindowLayoutInput {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val rootInsets = ViewCompat.getRootWindowInsets(LocalView.current)
    val safeInsetsPx = rootInsets?.getInsets(
        WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
    ) ?: Insets.NONE
    val imeInsetsPx = rootInsets?.getInsets(WindowInsetsCompat.Type.ime()) ?: Insets.NONE

    val foldingFeaturesFlow = remember(activity, density) {
        activity?.let { currentActivity ->
            WindowInfoTracker.getOrCreate(currentActivity)
                .windowLayoutInfo(currentActivity)
                .map { layoutInfo ->
                    layoutInfo.displayFeatures
                        .filterIsInstance<FoldingFeature>()
                        .mapNotNull { feature -> feature.toFolioWindowFold(density) }
                }
        } ?: flowOf(emptyList())
    }
    val foldingFeatures by foldingFeaturesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    return FolioWindowLayoutInput(
        windowBounds = FolioWindowBounds(
            leftDp = 0f,
            topDp = 0f,
            rightDp = configuration.screenWidthDp.coerceAtLeast(0).toFloat(),
            bottomDp = configuration.screenHeightDp.coerceAtLeast(0).toFloat(),
        ),
        safeDrawingInsets = safeInsetsPx.toFolioWindowInsets(density),
        imeInsets = imeInsetsPx.toFolioWindowInsets(density),
        foldingFeatures = foldingFeatures,
    )
}

private fun Insets.toFolioWindowInsets(density: Density): FolioWindowInsets = with(density) {
    FolioWindowInsets(
        leftDp = left.toDp().value,
        topDp = top.toDp().value,
        rightDp = right.toDp().value,
        bottomDp = bottom.toDp().value,
    )
}

private fun FoldingFeature.toFolioWindowFold(density: Density): FolioWindowFold? {
    val featureBounds = bounds
    val foldOrientation = when (orientation) {
        FoldingFeature.Orientation.VERTICAL -> FolioFoldOrientation.VERTICAL
        FoldingFeature.Orientation.HORIZONTAL -> FolioFoldOrientation.HORIZONTAL
        else -> return null
    }
    return with(density) {
        FolioWindowFold(
            bounds = FolioWindowBounds(
                leftDp = featureBounds.left.toDp().value,
                topDp = featureBounds.top.toDp().value,
                rightDp = featureBounds.right.toDp().value,
                bottomDp = featureBounds.bottom.toDp().value,
            ),
            orientation = foldOrientation,
            isSeparating = isSeparating,
            occlusion = if (occlusionType == FoldingFeature.OcclusionType.FULL) {
                FolioFoldOcclusion.FULL
            } else {
                FolioFoldOcclusion.NONE
            },
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.findActivity()
    else -> null
}
