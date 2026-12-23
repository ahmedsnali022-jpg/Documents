package com.chethan616.clearpdf.ui.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import com.chethan616.clearpdf.R
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chethan616.clearpdf.notes.NoteAlign
import com.chethan616.clearpdf.notes.NoteLine
import com.chethan616.clearpdf.notes.NoteInline
import com.chethan616.clearpdf.notes.NoteNumbers
import com.chethan616.clearpdf.ui.theme.Candy
import com.chethan616.clearpdf.ui.theme.ClearType
import com.chethan616.clearpdf.ui.theme.clear

/** The colours a line can wear; the first is the note's own ink. */
private val PanelColours = listOf(
    null,
    Candy.Tomato,
    Candy.Tangerine,
    Candy.Lemon,
    Candy.Lime,
    Candy.Mint,
    Candy.Sky,
    Candy.Grape,
    Candy.Bubblegum,
)

/**
 * The note's style, one panel of keys that sits over the writing like the phone's own notes app:
 * a heading level, the inline marks, the list marks, where the line sits, its colour and type, and
 * the room between lines. Every key acts on the line the caret is on and is kept for what he types
 * next, so he chooses first and writes after. Nothing here is translucent: the panel is a solid
 * page, and no key squeezes its name to fit.
 */
@Composable
internal fun NoteStylePanel(
    line: NoteLine,
    heading: Int,
    checklist: Boolean,
    marks: Set<NoteInline>,
    numbers: NoteNumbers,
    font: NoteFont,
    onHeading: (Int) -> Unit,
    onMark: (NoteInline) -> Unit,
    onIndent: (Boolean) -> Unit,
    onChecklist: () -> Unit,
    onNumbers: (NoteNumbers) -> Unit,
    onAlign: (NoteAlign?) -> Unit,
    onColour: (Int?) -> Unit,
    onFont: (NoteFont) -> Unit,
    onSpacing: (Float) -> Unit,
    onPara: (Float) -> Unit,
    onMore: () -> Unit,
    onDone: () -> Unit,
) {
    val c = clear
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 400.dp)
            .background(if (c.dark) Color(0xFF17171B) else Color.White, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
            .padding(top = 10.dp, bottom = 12.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        // the way out, at the top where the thumb already is
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.style_panel_title), style = ClearType.Eyebrow, color = c.inkSoft, modifier = Modifier.weight(1f))
            // the whole note's look, its numbers and their start, on the sheet that always had them
            Box(
                Modifier
                    .height(34.dp)
                    .background(Color.Transparent, RoundedCornerShape(12.dp))
                    .border(1.dp, c.line, RoundedCornerShape(12.dp))
                    .clickable(onClick = onMore)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.style_panel_whole), color = c.ink, style = ClearType.Body.copy(fontSize = 14.sp), maxLines = 1, softWrap = false) }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .height(34.dp)
                    .background(Candy.Sky, RoundedCornerShape(12.dp))
                    .clickable(onClick = onDone)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.style_panel_done), color = Color.White, style = ClearType.Body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), maxLines = 1) }
        }

        StyleRow {
            StyleKey(stringResource(R.string.style_body), heading == 0) { onHeading(0) }
            for (level in 1..4) {
                StyleKey("H$level", heading == level) { onHeading(level) }
            }
        }

        StyleRow {
            StyleKey("B", marks.contains(NoteInline.Bold), weight = FontWeight.ExtraBold) { onMark(NoteInline.Bold) }
            StyleKey("I", marks.contains(NoteInline.Italic), italic = true) { onMark(NoteInline.Italic) }
            StyleKey("U", marks.contains(NoteInline.Underline), underline = true) { onMark(NoteInline.Underline) }
            StyleKey("S", marks.contains(NoteInline.Strike), strike = true) { onMark(NoteInline.Strike) }
            StyleGap()
            StyleKey(stringResource(R.string.style_indent)) { onIndent(true) }
            StyleKey(stringResource(R.string.style_outdent)) { onIndent(false) }
        }

        StyleRow {
            StyleKey("1.", numbers == NoteNumbers.Numbers) { onNumbers(if (numbers == NoteNumbers.Numbers) NoteNumbers.Off else NoteNumbers.Numbers) }
            StyleKey("\u2022", numbers == NoteNumbers.Bullets) { onNumbers(if (numbers == NoteNumbers.Bullets) NoteNumbers.Off else NoteNumbers.Bullets) }
            StyleKey("\u2610", checklist) { onChecklist() }
            StyleGap()
            StyleKey(stringResource(R.string.style_left), line.align == NoteAlign.Left) { onAlign(if (line.align == NoteAlign.Left) null else NoteAlign.Left) }
            StyleKey(stringResource(R.string.style_centre), line.align == NoteAlign.Centre) { onAlign(if (line.align == NoteAlign.Centre) null else NoteAlign.Centre) }
            StyleKey(stringResource(R.string.style_right), line.align == NoteAlign.Right) { onAlign(if (line.align == NoteAlign.Right) null else NoteAlign.Right) }
        }

        StyleRow {
            for (colour in PanelColours) {
                val on = if (colour == null) line.colour == null else line.colour == colour.toArgb()
                Box(
                    Modifier
                        .padding(end = 10.dp)
                        .size(34.dp)
                        .background(colour ?: c.ink.copy(alpha = 0.5f), CircleShape)
                        .border(if (on) 2.5.dp else 1.dp, if (on) Candy.Sky else c.line, CircleShape)
                        .clickable { onColour(colour?.toArgb()) },
                    contentAlignment = Alignment.Center,
                ) { if (on) Text("\u2713", color = Color.White, fontSize = 15.sp, maxLines = 1) }
            }
        }

        StyleRow {
            for (f in NoteFont.values()) {
                StyleKey(stringResource(f.label), font == f, family = f.family ?: FontFamily.Default) { onFont(f) }
            }
        }

        StyleRow {
            StyleKey(stringResource(R.string.style_lines_10), (line.spacing ?: 1.3f) == 1.0f) { onSpacing(1.0f) }
            StyleKey(stringResource(R.string.style_lines_13), (line.spacing ?: 1.3f) == 1.3f) { onSpacing(1.3f) }
            StyleKey(stringResource(R.string.style_lines_17), (line.spacing ?: 1.3f) == 1.7f) { onSpacing(1.7f) }
            StyleGap()
            StyleKey(stringResource(R.string.style_above_0), (line.para ?: 0f) == 0f) { onPara(0f) }
            StyleKey(stringResource(R.string.style_above_10), (line.para ?: 0f) == 10f) { onPara(10f) }
            StyleKey(stringResource(R.string.style_above_20), (line.para ?: 0f) == 20f) { onPara(20f) }
        }
        Spacer(Modifier.height(4.dp))
    }
}


/** One row of keys: it scrolls sideways rather than squeezing a name into a box too small for it. */
@Composable
private fun StyleRow(content: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** A little air between two groups of keys on the same row. */
@Composable
private fun StyleGap() {
    Spacer(Modifier.width(10.dp))
}

/** One key of the panel: lit when it is what the line carries, plain when it is not. */
@Composable
private fun StyleKey(
    label: String,
    on: Boolean = false,
    weight: FontWeight = FontWeight.Medium,
    italic: Boolean = false,
    underline: Boolean = false,
    strike: Boolean = false,
    family: FontFamily = FontFamily.Default,
    onClick: () -> Unit,
) {
    val c = clear
    Box(
        Modifier
            .height(44.dp)
            .background(if (on) Candy.Sky.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(13.dp))
            .border(if (on) 2.dp else 1.dp, if (on) Candy.Sky else c.line, RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = c.ink,
            style = ClearType.Body.copy(
                fontSize = 15.sp,
                fontWeight = weight,
                fontFamily = family,
                fontStyle = if (italic) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
                textDecoration = when {
                    underline -> androidx.compose.ui.text.style.TextDecoration.Underline
                    strike -> androidx.compose.ui.text.style.TextDecoration.LineThrough
                    else -> null
                },
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}
