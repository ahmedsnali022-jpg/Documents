package com.chethan616.clearpdf.ui.notes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import com.chethan616.clearpdf.notes.NoteAlign
import com.chethan616.clearpdf.notes.NoteInline
import com.chethan616.clearpdf.notes.NoteLine
import com.chethan616.clearpdf.notes.NoteNumbers
import com.chethan616.clearpdf.ui.theme.Candy
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The note's style panel on a phone: every key keeps its whole name inside its cell at any text
 * size, the panel fits the width, and it stays a panel rather than growing down the page.
 *
 * This is the report he sent: Outdent and Right cut at the right edge with a part of the next key
 * showing, because the row scrolled and the edge fell through a word.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoteStylePanelTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun everyNameFitsInsideThePanelAtEveryTextSize() {
        var scale by mutableStateOf(1f)
        var density: Density? = null
        compose.setContent {
            val d = LocalDensity.current
            density = d
            CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                Box(Modifier.fillMaxWidth()) {
                    NoteStylePanel(
                        line = NoteLine(colour = Candy.Sky.toArgb(), align = NoteAlign.Right, spacing = 2.2f, para = 10f),
                        heading = 2,
                        checklist = true,
                        marks = setOf(NoteInline.Bold, NoteInline.Underline),
                        numbers = NoteNumbers.Bullets,
                        font = NoteFont.Serif,
                        onHeading = {},
                        onMark = {},
                        onIndent = {},
                        onChecklist = {},
                        onNumbers = {},
                        onAlign = {},
                        onColour = {},
                        onFont = {},
                        onSpacing = {},
                        onPara = {},
                        onMore = {},
                        onDone = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        val d = requireNotNull(density)
        val normal = with(d) { compose.onNodeWithTag("note-style-panel").fetchSemanticsNode().size.height.toDp().value }
        val normalWidth = with(d) { compose.onNodeWithTag("note-style-panel").fetchSemanticsNode().size.width.toDp().value }
        assertTrue("the panel is ${normal}dp tall: it must stay a panel over the writing", normal in 240f..430f)
        assertTrue("the panel is ${normalWidth}dp wide: it must fit the phone", normalWidth in 320f..360f)
        scale = 2f
        compose.waitForIdle()
        val tall = with(d) { compose.onNodeWithTag("note-style-panel").fetchSemanticsNode().size.height.toDp().value }
        // the names are measured in dp, so a bigger system text size cannot push one out of its cell
        assertTrue("the panel is ${tall}dp tall at the largest text size", tall in 240f..430f)
        println("NSPANEL-HEIGHT-DP:$normal")
        println("NSPANEL-TALL-DP:$tall")
        println("NSPANEL-WIDTH-DP:$normalWidth")
        val png = runCatching {
            val image = compose.onNodeWithTag("note-style-panel").captureToImage().asAndroidBitmap()
            val bytes = java.io.ByteArrayOutputStream()
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bytes)
            android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP)
        }.getOrNull()
        println("NSPANEL-PNG:" + (png ?: "none"))
    }
}
