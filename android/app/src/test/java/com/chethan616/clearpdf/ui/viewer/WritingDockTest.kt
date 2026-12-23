package com.chethan616.clearpdf.ui.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The writing bar's panel on a phone: it hugs its two rows and never fills the screen, and its
 * names grow with the text size instead of being cut to a cell.
 *
 * This is the regression he hit in build 20: a full-height panel with the rows far apart, because
 * a key inside a row that had no height of its own filled the height it was offered.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WritingDockTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun thePanelHugsItsTwoRowsAtEveryTextSize() {
        var scale by mutableStateOf(1f)
        var density: Density? = null
        compose.setContent {
            val d = LocalDensity.current
            density = d
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale), LocalToolbarLabels provides true) {
                Box(Modifier.fillMaxWidth()) {
                    WritingDock(
                        above = WritingTool.DEFAULT.take(6),
                        below = WritingTool.DEFAULT.drop(6),
                        chosen = { false },
                        onPick = {},
                    ) { Text("Arrange the tools") }
                }
            }
        }
        compose.waitForIdle()
        val d = requireNotNull(density)
        val normal = with(d) { compose.onNodeWithTag("writing-dock").fetchSemanticsNode().size.height.toDp().value }
        assertTrue("the panel is ${normal}dp tall on a phone: it must hug its two rows", normal in 120f..180f)
        // a name is as wide as its own words, so it grows with the text instead of being cut
        // its own laid-out width, not the part of it that happens to be on screen
        val small = compose.onNodeWithText("Arrange the tools").fetchSemanticsNode().size.width
        scale = 2f
        compose.waitForIdle()
        val big = compose.onNodeWithText("Arrange the tools").fetchSemanticsNode().size.width
        val tall = with(d) { compose.onNodeWithTag("writing-dock").fetchSemanticsNode().size.height.toDp().value }
        assertTrue("the panel grew to ${tall}dp at the largest text size", tall in 120f..180f)
        assertTrue("the name did not grow with the text: $small then $big", big > small * 1.3f)
        // the numbers, and a picture of the panel, so the bar can be seen without a phone
        println("WRITINGDOCK-HEIGHT-DP:$normal")
        println("WRITINGDOCK-TALL-DP:$tall")
        println("WRITINGDOCK-NAME-PX:$small,$big")
        val png = runCatching {
            val image = compose.onNodeWithTag("writing-dock").captureToImage().asAndroidBitmap()
            val bytes = java.io.ByteArrayOutputStream()
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bytes)
            android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP)
        }.getOrNull()
        println("WRITINGDOCK-PNG:" + (png ?: "none"))
    }
}
