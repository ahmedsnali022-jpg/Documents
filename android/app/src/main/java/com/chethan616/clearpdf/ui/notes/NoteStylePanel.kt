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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chethan616.clearpdf.R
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

/** The room a line can be given between its own lines: from tight to very open. */
private val PanelSpacing = listOf(1.0f, 1.3f, 1.7f, 2.2f, 3.0f)

/** The room above a line, in dp. */
private val PanelPara = listOf(0f, 10f, 20f)

/**
 * The note's style, one panel of keys that sits over the writing like the phone's own notes app:
 * a heading level, the inline marks, the list marks, where the line sits, its colour and type, and
 * the room between lines. Every key acts on the line the panel was opened for and is kept for what
 * he types next, so he chooses first and writes after, and a choice stays until he changes it.
 *
 * The keys share each row's width between them and never scroll: a name is measured in dp, so a
 * bigger system text size cannot push it out of its cell, and no word is ever sliced at the edge.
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
            .testTag("note-style-panel")
            .heightIn(max = 420.dp)
            .background(if (c.dark) Color(0xFF17171B) else Color.White, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
            .padding(top = 10.dp, bottom = 12.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        // the way out, at the top where the thumb already is
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.style_panel_title), style = ClearType.Eyebrow, color = c.inkSoft, modifier = Modifier.weight(1f))
            PanelKey(stringResource(R.string.style_panel_whole), Modifier.weight(1.4f), on = false, onClick = onMore)
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .weight(1f)
                    .height(34.dp)
                    .background(Candy.Sky, RoundedCornerShape(12.dp))
                    .clickable(onClick = onDone),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.style_panel_done),
                    color = Color.White,
                    style = ClearType.Body.copy(
                        // measured in dp, so a bigger system text size cannot push it out of its cell
                        fontSize = with(LocalDensity.current) { 11.dp.toSp() },
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        PanelRow {
            PanelKey(stringResource(R.string.style_body), Modifier.weight(1f), heading == 0) { onHeading(0) }
            for (level in 1..4) {
                PanelKey("H$level", Modifier.weight(1f), heading == level) { onHeading(level) }
            }
        }

        PanelRow {
            PanelKey("B", Modifier.weight(1f), marks.contains(NoteInline.Bold), weight = FontWeight.ExtraBold) { onMark(NoteInline.Bold) }
            PanelKey("I", Modifier.weight(1f), marks.contains(NoteInline.Italic), italic = true) { onMark(NoteInline.Italic) }
            PanelKey("U", Modifier.weight(1f), marks.contains(NoteInline.Underline), underline = true) { onMark(NoteInline.Underline) }
            PanelKey("S", Modifier.weight(1f), marks.contains(NoteInline.Strike), strike = true) { onMark(NoteInline.Strike) }
            PanelKey(stringResource(R.string.style_indent), Modifier.weight(1.6f)) { onIndent(true) }
            PanelKey(stringResource(R.string.style_outdent), Modifier.weight(1.6f)) { onIndent(false) }
        }

        PanelRow {
            PanelKey("1.", Modifier.weight(1f), numbers == NoteNumbers.Numbers) { onNumbers(if (numbers == NoteNumbers.Numbers) NoteNumbers.Off else NoteNumbers.Numbers) }
            PanelKey("\u2022", Modifier.weight(1f), numbers == NoteNumbers.Bullets) { onNumbers(if (numbers == NoteNumbers.Bullets) NoteNumbers.Off else NoteNumbers.Bullets) }
            PanelKey("\u2610", Modifier.weight(1f), checklist) { onChecklist() }
            PanelKey(stringResource(R.string.style_left), Modifier.weight(1.3f), line.align == NoteAlign.Left) { onAlign(if (line.align == NoteAlign.Left) null else NoteAlign.Left) }
            PanelKey(stringResource(R.string.style_centre), Modifier.weight(1.3f), line.align == NoteAlign.Centre) { onAlign(if (line.align == NoteAlign.Centre) null else NoteAlign.Centre) }
            PanelKey(stringResource(R.string.style_right), Modifier.weight(1.3f), line.align == NoteAlign.Right) { onAlign(if (line.align == NoteAlign.Right) null else NoteAlign.Right) }
        }

        // the colours, sharing one row between them
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (colour in PanelColours) {
                val on = if (colour == null) line.colour == null else line.colour == colour.toArgb()
                Box(
                    Modifier
                        .weight(1f)
                        .height(34.dp)
                        .background(colour ?: c.ink.copy(alpha = 0.5f), CircleShape)
                        .border(if (on) 2.5.dp else 1.dp, if (on) Candy.Sky else c.line, CircleShape)
                        .clickable { onColour(colour?.toArgb()) },
                    contentAlignment = Alignment.Center,
                ) { if (on) Text("\u2713", color = Color.White, fontSize = 15.sp, maxLines = 1) }
            }
        }

        PanelRow {
            for (f in NoteFont.values()) {
                PanelKey(stringResource(f.label), Modifier.weight(1f), font == f, family = f.family ?: FontFamily.Default) { onFont(f) }
            }
        }

        // the room between the lines: from tight to very open, and the room above a line
        PanelRow {
            for (value in PanelSpacing) {
                PanelKey(
                    stringResource(R.string.style_lines, value),
                    Modifier.weight(1f),
                    (line.spacing ?: 1.3f) == value,
                ) { onSpacing(value) }
            }
        }
        PanelRow {
            for (value in PanelPara) {
                PanelKey(
                    stringResource(R.string.style_above, value.toInt()),
                    Modifier.weight(1f),
                    (line.para ?: 0f) == value,
                ) { onPara(value) }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** One row of keys: they share the width between them, so nothing is pushed past the edge. */
@Composable
private fun PanelRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** One key of the panel: lit when it is what the line carries, plain when it is not. */
@Composable
private fun PanelKey(
    label: String,
    modifier: Modifier = Modifier,
    on: Boolean = false,
    weight: FontWeight = FontWeight.Medium,
    italic: Boolean = false,
    underline: Boolean = false,
    strike: Boolean = false,
    family: FontFamily = FontFamily.Default,
    onClick: () -> Unit,
) {
    val c = clear
    val caption = with(LocalDensity.current) { 11.dp.toSp() }
    Box(
        modifier
            .height(44.dp)
            .background(if (on) Candy.Sky.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(13.dp))
            .border(if (on) 2.dp else 1.dp, if (on) Candy.Sky else c.line, RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = c.ink,
            style = ClearType.Body.copy(
                fontSize = caption,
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
            textAlign = TextAlign.Center,
        )
    }
}
