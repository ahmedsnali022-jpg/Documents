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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chethan616.clearpdf.R
import com.chethan616.clearpdf.ui.glass.GlassSheet
import com.chethan616.clearpdf.ui.theme.Candy
import com.chethan616.clearpdf.ui.theme.ClearType
import com.chethan616.clearpdf.ui.theme.clear
import com.chethan616.clearpdf.ui.theme.outfit

/** A note's paper: a solid colour, a soft two-stop gradient, or the app's own background. */
internal enum class NotePaper(val label: Int, val solid: Color?, val gradient: List<Color>?) {
    App(R.string.note_paper_app, null, null),
    Cream(R.string.note_paper_cream, Color(0xFFFBF6EA), null),
    Mint(R.string.note_paper_mint, Color(0xFFEFF6F0), null),
    Blush(R.string.note_paper_blush, Color(0xFFFDF0EC), null),
    Night(R.string.note_paper_night, Color(0xFF1D2027), null),
    Warm(R.string.note_paper_warm, null, listOf(Color(0xFFFFF8EE), Color(0xFFF7E7D6))),
    Cool(R.string.note_paper_cool, null, listOf(Color(0xFFEFF5FF), Color(0xFFE2EBFA))),
    ;

    val dark: Boolean get() = this == Night
}

/** A note's type: the app's own face, a serif, a grotesque, a soft sans, or the phone's font (Arabic). */
internal enum class NoteFont(val label: Int, val family: FontFamily?) {
    System(R.string.note_font_system, null),
    Serif(R.string.note_font_serif, FontFamily.Serif),
    Grotesque(R.string.note_font_grotesque, outfit(500)),
    Mono(R.string.note_font_mono, FontFamily.Monospace),
}

/** The ink, or the one that suits the paper. */
internal enum class NoteInk(val label: Int, val colour: Color?) {
    Auto(R.string.note_ink_auto, null),
    Ink(R.string.note_ink_ink, Color(0xFF172033)),
    Sky(R.string.note_ink_sky, Candy.Sky),
    Tomato(R.string.note_ink_tomato, Candy.Tomato),
}

internal data class NoteLook(
    val paper: NotePaper = NotePaper.App,
    val font: NoteFont = NoteFont.System,
    val ink: NoteInk = NoteInk.Auto,
) {
    /** The background brush, or null when the app's own background shows through. */
    fun brush(): Brush? = paper.gradient?.let { Brush.verticalGradient(it) } ?: paper.solid?.let { Brush.verticalGradient(listOf(it, it)) }

    fun inkColour(themeInk: Color): Color = ink.colour ?: when {
        paper.dark -> Color(0xFFEDEDF2)
        paper == NotePaper.App -> themeInk
        else -> Color(0xFF172033)
    }

    fun fontFamily(): FontFamily = font.family ?: FontFamily.Default
}

/** The look, kept across notes: the next note opens with the last one's paper, type and ink. */
@Composable
internal fun rememberNoteLook(): NoteLookState {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("app", android.content.Context.MODE_PRIVATE) }
    var look by remember {
        mutableStateOf(
            NoteLook(
                paper = NotePaper.values().getOrElse(prefs.getInt("note_paper", 0)) { NotePaper.App },
                font = NoteFont.values().getOrElse(prefs.getInt("note_font", 0)) { NoteFont.System },
                ink = NoteInk.values().getOrElse(prefs.getInt("note_ink", 0)) { NoteInk.Auto },
            ),
        )
    }
    return remember(look) {
        NoteLookState(look) { next ->
            look = next
            prefs.edit().putInt("note_paper", next.paper.ordinal).putInt("note_font", next.font.ordinal).putInt("note_ink", next.ink.ordinal).apply()
        }
    }
}

internal class NoteLookState(val look: NoteLook, private val set: (NoteLook) -> Unit) {
    fun set(paper: NotePaper = look.paper, font: NoteFont = look.font, ink: NoteInk = look.ink) =
        set(NoteLook(paper, font, ink))

    /** Put a whole look back, as Cancel does with the one the sheet opened with. */
    fun restore(next: NoteLook) = set(next.paper, next.font, next.ink)
}

/**
 * The note's look in a small sheet: a few papers, a few types, a few inks. Presets only, so it
 * stays one glance and one tap, and every choice is saved as it is made.
 */
@Composable
internal fun NoteLookSheet(state: NoteLookState, onDismiss: () -> Unit) {
    val c = clear
    val look = state.look
    // what the note looked like when the sheet opened: Cancel puts it back
    val was = remember { state.look }
    GlassSheet(onDismiss = { state.restore(was); onDismiss() }, title = stringResource(R.string.note_look_title), subtitle = stringResource(R.string.note_look_body)) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
            Text(stringResource(R.string.note_look_paper), style = ClearType.Eyebrow, color = c.inkSoft)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NotePaper.values().forEach { p ->
                    val on = p == look.paper
                    Box(
                        Modifier
                            .size(38.dp)
                            .background(
                                p.gradient?.let { Brush.verticalGradient(it) }
                                    ?: p.solid?.let { Brush.verticalGradient(listOf(it, it)) }
                                    ?: Brush.verticalGradient(listOf(c.glass, c.glass)),
                                CircleShape,
                            )
                            .border(if (on) 2.dp else 1.dp, if (on) Candy.Sky else c.line, CircleShape)
                            .clickable { state.set(paper = p) },
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.note_look_type), style = ClearType.Eyebrow, color = c.inkSoft)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NoteFont.values().forEach { f ->
                    val on = f == look.font
                    Box(
                        Modifier
                            .weight(1f)
                            .height(46.dp)
                            .background(if (on) Candy.Sky.copy(alpha = 0.14f) else Color.Transparent, androidx.compose.foundation.shape.RoundedCornerShape(13.dp))
                            .border(if (on) 2.dp else 1.dp, if (on) Candy.Sky else c.line, androidx.compose.foundation.shape.RoundedCornerShape(13.dp))
                            .clickable { state.set(font = f) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(f.label),
                            style = ClearType.Body.copy(fontFamily = f.family ?: FontFamily.Default, fontSize = 15.sp),
                            color = c.ink,
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.note_look_ink), style = ClearType.Eyebrow, color = c.inkSoft)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NoteInk.values().forEach { k ->
                    val on = k == look.ink
                    val swatch = k.colour ?: look.inkColour(c.ink)
                    Box(
                        Modifier
                            .size(34.dp)
                            .background(swatch, CircleShape)
                            .border(if (on) 2.dp else 1.dp, if (on) Candy.Sky else c.line, CircleShape)
                            .clickable { state.set(ink = k) },
                    )
                }
            }
            // a way out on the sheet: Done keeps the look, Cancel puts back the one it opened with
            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                com.chethan616.clearpdf.ui.glass.SolidButton(
                    stringResource(R.string.common_cancel), { state.restore(was); onDismiss() }, Modifier.weight(1f),
                    weight = com.chethan616.clearpdf.ui.glass.ButtonWeight.Secondary,
                )
                com.chethan616.clearpdf.ui.glass.SolidButton(
                    stringResource(R.string.common_done), onDismiss, Modifier.weight(1f),
                    weight = com.chethan616.clearpdf.ui.glass.ButtonWeight.Primary,
                )
            }
        }
    }
}
