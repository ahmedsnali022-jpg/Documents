package com.chethan616.clearpdf.ui.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chethan616.clearpdf.R
import com.chethan616.clearpdf.notes.NoteAlign
import com.chethan616.clearpdf.notes.NoteLine
import com.chethan616.clearpdf.notes.NoteLineSizes
import com.chethan616.clearpdf.notes.NoteNumbers
import com.chethan616.clearpdf.ui.glass.GlassSheet
import com.chethan616.clearpdf.ui.theme.Candy
import com.chethan616.clearpdf.ui.theme.ClearType
import com.chethan616.clearpdf.ui.theme.clear

/** The colours a line can wear, with the note's own ink first. */
private val LineColours = listOf(
    null to R.string.note_format_ink,
    Candy.Tomato to R.string.note_colour_red,
    Candy.Tangerine to R.string.note_colour_orange,
    Candy.Lemon to R.string.note_colour_yellow,
    Candy.Lime to R.string.note_colour_green,
    Candy.Mint to R.string.note_colour_teal,
    Candy.Sky to R.string.note_colour_blue,
    Candy.Grape to R.string.note_colour_violet,
    Candy.Bubblegum to R.string.note_colour_pink,
)

/**
 * The line's own look in a small sheet: its colour, its size, where it sits, the marks in front of
 * the lines, and whether it is a heading. Everything is saved as it is made, on the line the caret
 * is in, or on every line of the note when he says so.
 */
@Composable
internal fun NoteFormatSheet(
    look: NoteLine,
    numbers: NoteNumbers,
    numberStart: Int,
    heading: Boolean,
    onDismiss: () -> Unit,
    onLine: (NoteLine) -> Unit,
    onAll: (NoteLine) -> Unit,
    onNumbers: (NoteNumbers, Int) -> Unit,
    onHeading: () -> Unit,
) {
    val c = clear
    var whole by remember { mutableStateOf(false) }
    fun apply(next: NoteLine) = if (whole) onAll(next) else onLine(next)
    GlassSheet(onDismiss = onDismiss, title = stringResource(R.string.note_format_title), subtitle = stringResource(R.string.note_format_body)) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FormatChip(stringResource(R.string.note_format_this_line), !whole, Modifier.weight(1f)) { whole = false }
                FormatChip(stringResource(R.string.note_format_whole), whole, Modifier.weight(1f)) { whole = true }
            }

            Eyebrow(stringResource(R.string.note_format_colour))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((colour, label) in LineColours) {
                    val on = if (colour == null) look.colour == null else look.colour == colour.toArgb()
                    Box(
                        Modifier.size(32.dp)
                            .background(colour ?: c.ink.copy(alpha = 0.55f), CircleShape)
                            .border(if (on) 2.dp else 1.dp, if (on) Candy.Sky else c.line, CircleShape)
                            .clickable { apply(look.copy(colour = colour?.toArgb())) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (on) Text("✓", color = Color.White, fontSize = 15.sp)
                    }
                }
            }

            Eyebrow(stringResource(R.string.note_format_size))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((i, size) in NoteLineSizes.withIndex()) {
                    val label = stringResource(
                        when (i) {
                            0 -> R.string.note_format_size_small
                            1 -> R.string.note_format_size_normal
                            2 -> R.string.note_format_size_large
                            else -> R.string.note_format_size_bigger
                        },
                    )
                    FormatChip(label, look.size == size, Modifier.weight(1f)) { apply(look.copy(size = size)) }
                }
            }

            Eyebrow(stringResource(R.string.note_format_align))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FormatChip(stringResource(R.string.note_format_auto), look.align == null && look.rtl == null, Modifier.weight(1f)) {
                    apply(look.copy(align = null, rtl = null))
                }
                FormatChip(stringResource(R.string.note_format_right), look.align == NoteAlign.Right, Modifier.weight(1f)) {
                    apply(look.copy(align = NoteAlign.Right))
                }
                FormatChip(stringResource(R.string.note_format_centre), look.align == NoteAlign.Centre, Modifier.weight(1f)) {
                    apply(look.copy(align = NoteAlign.Centre))
                }
                FormatChip(stringResource(R.string.note_format_left), look.align == NoteAlign.Left, Modifier.weight(1f)) {
                    apply(look.copy(align = NoteAlign.Left))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FormatChip(stringResource(R.string.note_format_rtl), look.rtl == true, Modifier.weight(1f)) { apply(look.copy(rtl = true)) }
                FormatChip(stringResource(R.string.note_format_ltr), look.rtl == false, Modifier.weight(1f)) { apply(look.copy(rtl = false)) }
            }

            Eyebrow(stringResource(R.string.note_format_marks))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FormatChip(stringResource(R.string.note_format_none), numbers == NoteNumbers.Off, Modifier.weight(1f)) { onNumbers(NoteNumbers.Off, numberStart) }
                FormatChip(stringResource(R.string.note_format_numbers), numbers == NoteNumbers.Numbers, Modifier.weight(1f)) { onNumbers(NoteNumbers.Numbers, numberStart) }
                FormatChip(stringResource(R.string.note_format_bullets), numbers == NoteNumbers.Bullets, Modifier.weight(1f)) { onNumbers(NoteNumbers.Bullets, numberStart) }
            }
            if (numbers == NoteNumbers.Numbers) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.note_format_start, numberStart), color = c.ink, style = ClearType.Body, modifier = Modifier.weight(1f))
                    FormatChip("−", false, Modifier.width(46.dp)) { if (numberStart > 1) onNumbers(numbers, numberStart - 1) }
                    Spacer(Modifier.width(8.dp))
                    FormatChip("+", false, Modifier.width(46.dp)) { if (numberStart < 9999) onNumbers(numbers, numberStart + 1) }
                }
            }

            Eyebrow(stringResource(R.string.note_format_style))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FormatChip(stringResource(R.string.note_format_body_text), !heading, Modifier.weight(1f)) { if (heading) onHeading() }
                FormatChip(stringResource(R.string.note_format_heading), heading, Modifier.weight(1f)) { if (!heading) onHeading() }
            }

            Spacer(Modifier.height(10.dp))
            FormatChip(stringResource(R.string.note_format_reset), false, Modifier.fillMaxWidth()) { apply(NoteLine()) }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Eyebrow(label: String) {
    Text(label, style = ClearType.Eyebrow, color = clear.inkSoft, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
}

/** One choice in the sheet: lit when it is the line's, plain when it is not. */
@Composable
private fun FormatChip(label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = clear
    Box(
        modifier
            .height(42.dp)
            .background(if (on) Candy.Sky.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(13.dp))
            .border(if (on) 2.dp else 1.dp, if (on) Candy.Sky else c.line, RoundedCornerShape(13.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = c.ink, style = ClearType.Body.copy(fontSize = 14.sp), maxLines = 1)
    }
}
