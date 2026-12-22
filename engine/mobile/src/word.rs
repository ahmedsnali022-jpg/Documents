//! Word documents (.docx and the other word-processor formats) through storytold/wordcraft's
//! engine: opened, laid out into pages, drawn and read the way the viewer reads a PDF (see
//! [`crate::office`]).

use std::sync::{Arc, Mutex, MutexGuard, PoisonError};

use kurbo::Affine;
use pdfcraft_render::{PageText, TextGlyph};

use wordcraft_engine::Session;
use wordcraft_engine::doc::{Block, Document};
use wordcraft_engine::layout::display::{DisplayOptions, Draw, page_display};
use wordcraft_engine::layout::{DocLayout, Page};
use wordcraft_engine::render::RenderOptions;

use crate::office::{ASCENT, DESCENT, OfficeDoc, is_web_link, text_glyph};
use crate::{DocumentInfo, DocumentKind, LinkInfo, MobileError, PageInfo, RenderedImage, TileRect};

/// Where the caret is on a page (points), and the selection's rectangles when there is one.
#[derive(Debug, Clone, uniffi::Record)]
pub struct WordCaret {
    pub page: u32,
    pub x: f32,
    pub top: f32,
    pub height: f32,
    /// The selected text's rectangles, five numbers each: page, x0, y0, x1, y1 (empty for a caret).
    pub selection: Vec<f32>,
}

/// A paragraph picked for editing in place: its text, and the box it fills on its page (points).
#[derive(Debug, Clone, uniffi::Record)]
pub struct WordParagraph {
    pub text: String,
    pub page: u32,
    pub x0: f32,
    pub y0: f32,
    pub x1: f32,
    pub y1: f32,
    /// Where the tap landed inside the paragraph, in UTF-16 code units (what the app's text field
    /// counts, and so where its caret and its typing go), not in the bytes WordCraft counts.
    pub offset: u32,
}

/// Commands that only move the caret or read: the document's version stays.
fn changes_nothing(command: &str) -> bool {
    command.starts_with("caret.") || command.starts_with("select.") || command == "format.state" || command == "list.get"
}

/// One open Word document: the engine's session (document, layout, history) and its text layers.
pub(crate) struct WordDocument {
    state: Mutex<WordState>,
    /// One slot per page of the current layout, built when first asked for.
    texts: Mutex<(u64, Vec<Option<Arc<PageText>>>)>,
    /// Where the paragraph being edited was tapped (page, x, y): every replacement puts the caret back
    /// there first, so it always takes the paragraph he tapped and never the one after it.
    tap: Mutex<Option<(u32, f32, f32)>>,
}

struct WordState {
    session: Session,
    name: String,
    path: String,
    file_size: u64,
    encrypted: bool,
    /// Bumped by every change to the document: the app's page caches key on it.
    generation: u64,
}

/// A failed open, with the password cases told apart so the app can ask for one.
fn open_error(e: String) -> MobileError {
    if wordcraft_engine::io::needs_password(&e) {
        MobileError::NeedsPassword
    } else if wordcraft_engine::io::wrong_password(&e) {
        MobileError::WrongPassword
    } else {
        MobileError::Open(e)
    }
}

/// How the viewer draws a page: as printed, headers and footers at full strength.
fn render_options() -> RenderOptions {
    RenderOptions { display: display_options(), ..RenderOptions::default() }
}

fn display_options() -> DisplayOptions {
    DisplayOptions { dim_header: false, dim_body: false, ..DisplayOptions::default() }
}

impl WordDocument {
    /// Open the Word document at absolute path `path` (`ext` is what [`crate::office::sniff`] found),
    /// with `password` if it needs one. `locale` (a BCP 47 tag) picks the paper of formats that
    /// give none.
    pub(crate) fn open(path: &str, ext: &str, bytes: &[u8], password: Option<&str>, locale: Option<&str>) -> Result<WordDocument, MobileError> {
        let name = crate::office::file_name(path);
        let region = wordcraft_engine::Region::from_locale_vars(|_| None, || locale.map(str::to_string));
        // wordcraft picks its reader by the name's extension
        let stem = std::path::Path::new(&name).file_stem().map(|s| s.to_string_lossy().into_owned()).unwrap_or_default();
        let (doc, encrypted) = wordcraft_engine::io::open_bytes_in(&format!("{stem}.{ext}"), bytes, password, &region).map_err(open_error)?;
        let mut session = Session::new(doc);
        session.system_region = region;
        // a reader, not an editor: no spelling and grammar squiggles under the words
        session.view.proofing = false;
        session.path = Some(path.into());
        if encrypted {
            session.password = password.map(wordcraft_engine::io::Password::new);
        }
        let state = WordState { session, name, path: path.to_string(), file_size: bytes.len() as u64, encrypted, generation: 0 };
        Ok(WordDocument { state: Mutex::new(state), texts: Mutex::new((0, Vec::new())), tap: Mutex::new(None) })
    }

    fn lock(&self) -> MutexGuard<'_, WordState> {
        self.state.lock().unwrap_or_else(PoisonError::into_inner)
    }

    /// The document and its current layout, to draw or read without holding the lock (the
    /// document's blocks are shared, so the copy is cheap).
    fn snapshot(&self) -> (Document, Arc<DocLayout>, u64) {
        let mut s = self.lock();
        let layout = s.session.layout();
        (s.session.doc.clone(), layout, s.generation)
    }
}

impl WordDocument {
    /// Run WordCraft command `command` with `params` (`text.insert {text}`, `format.bold`,
    /// `para.alignCenter`, `caret.set {page, x, y}`, `edit.undo`, ...); its JSON result.
    pub(crate) fn run(&self, command: &str, params: &serde_json::Value) -> Result<serde_json::Value, MobileError> {
        let mut s = self.lock();
        let out = s.session.run(command, params).map_err(|e| MobileError::Command(e.to_string()))?;
        if !changes_nothing(command) {
            s.generation = s.generation.wrapping_add(1);
        }
        Ok(out)
    }

    /// The paragraph at point (`x`, `y`) of page `page`, selected (without its paragraph mark), with
    /// its text and box: what the app edits in place, as it edits a PDF's text.
    pub(crate) fn paragraph_at(&self, page: u32, x: f32, y: f32) -> Result<Option<WordParagraph>, MobileError> {
        if !self.place_at_tap(page, x, y) {
            return Ok(None);
        }
        *self.tap.lock().unwrap_or_else(PoisonError::into_inner) = Some((page, x, y));
        // where in the paragraph the tap landed, before selecting the paragraph moves the focus to its end
        let offset = self.caret_offset();
        self.run("select.paragraph", &serde_json::json!({}))?;
        // the paragraph mark stays out of the selection: replacing the text keeps the paragraph
        let mut text = self.lock().session.selected_text();
        while text.ends_with(['\n', '\r']) {
            text.pop();
            self.run("caret.left", &serde_json::json!({ "extend": true }))?;
        }
        let Some(c) = self.caret() else { return Ok(None) };
        let mut rects = c.selection.chunks(5).filter(|r| r.len() == 5);
        let Some(first) = rects.next() else {
            return Ok(Some(WordParagraph { text, page: c.page, x0: c.x, y0: c.top, x1: c.x + 1.0, y1: c.top + c.height, offset }));
        };
        let page_of = first.first().copied().unwrap_or(0.0) as u32;
        let mut b = [first[1], first[2], first[3], first[4]];
        for r in rects.filter(|r| r.first().copied().unwrap_or(-1.0) as u32 == page_of) {
            b = [b[0].min(r[1]), b[1].min(r[2]), b[2].max(r[3]), b[3].max(r[4])];
        }
        // The paragraph stays selected, as the in-place editor needs it: typing into the selection
        // replaces the paragraph. A caller that wants a caret back asks for the offset instead,
        // and set_caret_offset counts it from the tap, not from this selection.
        Ok(Some(WordParagraph { text, page: page_of, x0: b[0], y0: b[1], x1: b[2], y1: b[3], offset }))
    }

    /// Put the caret where a tap at (`page`, `x`, `y`) puts it: in the line the tap is in, at the
    /// character on that line nearest the tap. Word reads a click that way, line first and then
    /// character, and it is what keeps a tap in a right-to-left line from opening the paragraph
    /// below it: WordCraft's own hit test weighs a line's distance in x far more than its height,
    /// so at the right margin of an Arabic line the next paragraph's shorter line can win.
    fn place_at_tap(&self, page: u32, x: f32, y: f32) -> bool {
        let mut s = self.lock();
        let layout = s.session.layout();
        let Some(pos) = hit_line(&layout, page as usize, x, y) else { return false };
        s.session.page_hint = page as usize;
        s.session.sel = wordcraft_engine::Selection::caret(pos);
        true
    }

    /// Where the caret sits inside its paragraph, in UTF-16 code units from the paragraph's start:
    /// what typing needs so a paragraph is edited where it was tapped, not at its end, and what
    /// the app's text field counts its own selection in.
    pub(crate) fn caret_offset(&self) -> u32 {
        let s = self.lock();
        let f = s.session.sel.focus.clone();
        let units = s.session.doc.para_at(&f).map_or(0, |p| utf16_offset(&p.text, f.off));
        u32::try_from(units).unwrap_or(0)
    }

    /// Put the caret at [off] UTF-16 code units into its paragraph, clamped to the paragraph's
    /// length. WordCraft counts bytes, so a tap in an Arabic paragraph (two bytes a letter) has to
    /// be taken back into them here, or the caret lands about twice as far along the line.
    pub(crate) fn set_caret_offset(&self, off: u32) {
        // From the tap again: selecting a paragraph leaves the caret at its end, which is the next
        // paragraph's first character, so an offset set here would be counted inside the paragraph
        // below the one that was tapped (the app sets this offset from the field's own selection
        // right after a tap).
        if let Some((page, x, y)) = *self.tap.lock().unwrap_or_else(PoisonError::into_inner) {
            self.place_at_tap(page, x, y);
        }
        let mut s = self.lock();
        let f = s.session.sel.focus.clone();
        let byte = match s.session.doc.para_at(&f) {
            Some(p) => byte_offset(&p.text, off as usize),
            None => 0,
        };
        s.session.sel = wordcraft_engine::Selection::caret(wordcraft_engine::doc::Pos { off: byte, ..f });
    }

    /// Replace the text of the paragraph the caret is in, in place: what the app types into while a
    /// paragraph is edited. The paragraph keeps its own mark and its own properties, so the page
    /// re-lays it out with the document's margins, line height, font and bidi rather than a field's.
    pub(crate) fn replace_paragraph(&self, text: &str) -> Result<(), MobileError> {
        // from the tap again: selecting a paragraph leaves the caret at its end, which is the next
        // paragraph's first character, and a second replacement would take that paragraph instead
        if let Some((page, x, y)) = *self.tap.lock().unwrap_or_else(PoisonError::into_inner) {
            self.place_at_tap(page, x, y);
        }
        // the paragraph around the caret, then only its own text: from the paragraph's start to its
        // end, not the mark that ends it. Trimming the mark off by its character failed in a
        // right-to-left paragraph, where the mark is not the last thing the selection reads back.
        self.run("select.paragraph", &serde_json::json!({}))?;
        {
            let mut s = self.lock();
            let anchor = s.session.sel.anchor.clone();
            if let Some(p) = s.session.doc.para_at(&anchor) {
                let len = p.len();
                let focus = wordcraft_engine::doc::Pos { off: len, ..anchor.clone() };
                s.session.sel = wordcraft_engine::Selection { anchor, focus };
            }
        }
        self.run("text.insert", &serde_json::json!({ "text": text }))?;
        Ok(())
    }

    /// The caret a tap at (page, x, y) means, without touching the selection: what the editor
    /// draws the moment the tap lands, so he sees where he is before he types. Reading the
    /// selection instead gives the end of the paragraph the tap selected.
    pub(crate) fn caret_at_tap(&self, page: u32, x: f32, y: f32) -> Option<WordCaret> {
        let mut s = self.lock();
        let layout = s.session.layout();
        let pos = hit_line(&layout, page as usize, x, y)?;
        let c = layout.caret_on(&pos, page as usize)?;
        Some(WordCaret { page: u32::try_from(c.page).unwrap_or(u32::MAX), x: c.x, top: c.top, height: c.height, selection: Vec::new() })
    }

    /// The caret (or the selection) as it is drawn.
    pub(crate) fn caret(&self) -> Option<WordCaret> {
        let mut s = self.lock();
        let layout = s.session.layout();
        let sel = s.session.sel.clone();
        let c = layout.caret(&sel.focus)?;
        let selection = if sel.anchor == sel.focus {
            Vec::new()
        } else {
            layout
                .selection_rects(&s.session.doc, &sel.anchor, &sel.focus, c.page)
                .into_iter()
                .flat_map(|(page, r)| [page as f32, r.x, r.y, r.x + r.w, r.y + r.h])
                .collect()
        };
        Some(WordCaret { page: u32::try_from(c.page).unwrap_or(u32::MAX), x: c.x, top: c.top, height: c.height, selection })
    }
}

impl OfficeDoc for WordDocument {
    fn info(&self, id: u64) -> DocumentInfo {
        let (doc, layout, generation) = self.snapshot();
        let s = self.lock();
        let some = |v: &str| (!v.trim().is_empty()).then(|| v.to_string());
        DocumentInfo {
            id,
            kind: DocumentKind::Word,
            name: s.name.clone(),
            path: Some(s.path.clone()),
            pages: layout.pages.iter().map(|p| PageInfo { width: p.w, height: p.h, label: p.number.to_string(), rotation: 0 }).collect(),
            title: some(&doc.core.title),
            author: some(&doc.core.creator),
            subject: some(&doc.core.subject),
            keywords: some(&doc.core.keywords),
            creator: None,
            producer: None,
            pdf_version: String::new(),
            file_size: s.file_size,
            encrypted: s.encrypted,
            tagged: false,
            read_only_reason: None,
            allows_printing: true,
            allows_copying: true,
            allows_annotation: false,
            allows_form_filling: false,
            allows_assembly: false,
            dirty: s.session.dirty,
            undo: s.session.undo_label().map(str::to_string),
            redo: s.session.redo_label().map(str::to_string),
            fields: 0,
            has_outline: !headings_of(&doc, &layout).is_empty(),
            attachments: 0,
            signed: false,
            comments_hidden: false,
            generation,
        }
    }

    fn render_page(&self, page: u32, scale: f32, tile: Option<TileRect>) -> Result<RenderedImage, MobileError> {
        let (doc, layout, _) = self.snapshot();
        let p = page_of(&layout, page)?;
        let opts = render_options();
        let out = match tile {
            None => wordcraft_engine::render::render_page(&doc, p, scale, &opts),
            Some(t) => {
                let view = Affine::translate((-f64::from(t.x), -f64::from(t.y))) * Affine::scale(f64::from(scale));
                wordcraft_engine::render::render_region(&doc, p, t.width.max(1), t.height.max(1), view, &opts)
            }
        };
        Ok(RenderedImage { width: out.width, height: out.height, rgba: out.pixels })
    }

    /// Built once per document version.
    fn page_text(&self, page: u32) -> Result<Arc<PageText>, MobileError> {
        let (doc, layout, generation) = self.snapshot();
        let p = page_of(&layout, page)?;
        let mut texts = self.texts.lock().unwrap_or_else(PoisonError::into_inner);
        if texts.0 != generation || texts.1.len() != layout.pages.len() {
            *texts = (generation, vec![None; layout.pages.len()]);
        }
        if let Some(Some(t)) = texts.1.get(page as usize) {
            return Ok(t.clone());
        }
        let mut glyphs = Vec::new();
        collect_glyphs(&page_display(&doc, p, &display_options()), &mut glyphs);
        let text = Arc::new(pdfcraft_render::text::layout(glyphs));
        if let Some(slot) = texts.1.get_mut(page as usize) {
            *slot = Some(text.clone());
        }
        Ok(text)
    }

    /// One rectangle per run of linked text.
    fn links(&self, page: u32) -> Result<Vec<LinkInfo>, MobileError> {
        let (doc, layout, _) = self.snapshot();
        let p = page_of(&layout, page)?;
        let mut out = Vec::new();
        collect_links(&page_display(&doc, p, &display_options()), &mut out);
        Ok(out)
    }

    fn export(&self, format: &str) -> Result<Vec<u8>, MobileError> {
        if !crate::office::formats(DocumentKind::Word).contains(&format) {
            return Err(crate::office::unknown_format(DocumentKind::Word, format));
        }
        let s = self.lock();
        // the engine picks its writer by the name's extension
        wordcraft_engine::io::save_bytes(&format!("document.{format}"), &s.session.doc).map_err(MobileError::Command)
    }

    fn save(&self, path: &str) -> Result<(), MobileError> {
        let mut s = self.lock();
        let password = s.session.password.as_ref().map(|p| p.as_str().to_string());
        let opts = wordcraft_engine::io::ExportOptions::default();
        wordcraft_engine::io::save_path_with(std::path::Path::new(path), &s.session.doc, password.as_deref(), &opts).map_err(MobileError::Command)?;
        s.session.dirty = false;
        Ok(())
    }

    fn outline(&self) -> Vec<crate::OutlineEntry> {
        let (doc, layout, _) = self.snapshot();
        headings_of(&doc, &layout)
    }

    fn as_word(&self) -> Option<&WordDocument> {
        Some(self)
    }

    /// The text layers go; they are built again when needed.
    fn release_memory(&self) {
        *self.texts.lock().unwrap_or_else(PoisonError::into_inner) = (0, Vec::new());
    }
}

/// The document's headings (paragraphs with an outline level, as its Navigation Pane lists them) in
/// reading order, each with the page it starts on.
fn headings_of(doc: &Document, layout: &DocLayout) -> Vec<crate::OutlineEntry> {
    use wordcraft_engine::layout::outline::{BODY, levels};
    let mut found: Vec<(u8, String, Option<u32>)> = Vec::new();
    for (i, (level, block)) in levels(doc).into_iter().zip(doc.body.iter()).enumerate() {
        if level >= BODY {
            continue;
        }
        let Block::Para(p) = &**block else { continue };
        let text = p.plain_text().replace(['\u{FFFC}', '\n', '\r'], " ").trim().to_string();
        if text.is_empty() {
            continue;
        }
        let page = layout.pages.iter().rposition(|pg| pg.first_block <= i).and_then(|n| u32::try_from(n).ok());
        found.push((level, text, page));
    }
    // the shallowest level present is the top, so a document that starts at Heading 2 still nests sensibly
    let top = found.iter().map(|f| f.0).min().unwrap_or(1);
    (0..found.len())
        .map(|k| {
            let (level, ref title, page) = found[k];
            let children = found[k + 1..].iter().take_while(|n| n.0 > level).count();
            crate::OutlineEntry { title: title.clone(), level: u32::from(level - top), page, children: u32::try_from(children).unwrap_or(u32::MAX) }
        })
        .collect()
}

fn page_of(layout: &DocLayout, page: u32) -> Result<&Page, MobileError> {
    let n = layout.pages.len();
    layout
        .pages
        .get(page as usize)
        .ok_or_else(|| MobileError::Render(format!("page {} is out of range: the document has {n} pages", u64::from(page) + 1)))
}

/// The caret a tap at (`x`, `y`) on page `page` means: the line whose box holds the tap (the
/// nearest line by height when it is between two), then the character on that line nearest `x`.
fn hit_line(layout: &DocLayout, page: usize, x: f32, y: f32) -> Option<wordcraft_engine::doc::Pos> {
    let p = layout.pages.get(page)?;
    let lines = wordcraft_engine::layout::hit::page_lines(p, wordcraft_engine::doc::StoryRef::Body);
    let above_or_below = |l: &wordcraft_engine::layout::hit::LineHit| {
        if y < l.top {
            l.top - y
        } else if y > l.bottom {
            y - l.bottom
        } else {
            0.0
        }
    };
    let l = lines.iter().min_by(|a, b| above_or_below(a).total_cmp(&above_or_below(b)))?;
    Some(wordcraft_engine::doc::Pos { story: l.story, path: l.path.clone(), off: l.para.off_at_x(l.li, x - l.x) })
}

/// The characters WordCraft counts a paragraph's text in: bytes. The app's text field counts
/// UTF-16 code units (Compose's `TextRange`, which is what its caret and its selection are), so
/// every offset that crosses between the engine and the app goes through these three, or a tap in
/// Arabic lands twice as far along the line as it was put.
fn utf16_len(text: &str) -> usize {
    text.chars().map(char::len_utf16).sum()
}

/// Byte offset `byte` in `text` as a UTF-16 offset, rounding back to a character boundary (a byte
/// offset from the engine always is one; a tap that was clamped might not be).
fn utf16_offset(text: &str, byte: usize) -> usize {
    let mut byte = byte.min(text.len());
    while byte > 0 && !text.is_char_boundary(byte) {
        byte -= 1;
    }
    utf16_len(text.get(..byte).unwrap_or_default())
}

/// UTF-16 offset `units` in `text` as a byte offset: the start of the character that offset falls
/// in, and the end of the text past the last one.
fn byte_offset(text: &str, units: usize) -> usize {
    let mut seen = 0;
    for (i, c) in text.char_indices() {
        if seen >= units {
            return i;
        }
        seen += c.len_utf16();
    }
    text.len()
}

/// The glyphs of `draws` (and of the groups in them) as text glyphs, in page points. Glyphs that
/// show only white space are left out: the text layer puts word spaces back from the gaps.
/// Known limit: text in turned or rotated boxes is left out of the text layer.
fn collect_glyphs(draws: &[Draw], out: &mut Vec<TextGlyph>) {
    for d in draws {
        match d {
            Draw::Glyphs { size, glyphs, text, ranges, .. } => run_glyphs(*size, glyphs, text, ranges, out),
            Draw::Figure { draws, .. } => collect_glyphs(draws, out),
            Draw::Clip { items, .. } => collect_glyphs(items, out),
            _ => {}
        }
    }
}

/// The text each glyph of a run shows: from its byte range, else one character per glyph when
/// the counts agree, else the whole text on the first glyph.
fn glyph_texts(glyphs: usize, text: &str, ranges: &[std::ops::Range<usize>]) -> Vec<String> {
    if ranges.len() == glyphs {
        let mut prev: Option<&std::ops::Range<usize>> = None;
        return ranges
            .iter()
            .map(|r| {
                // the second glyph of a cluster (a mark on a letter) shows nothing more
                let same = prev.is_some_and(|p| p == r);
                prev = Some(r);
                if same { String::new() } else { text.get(r.clone()).unwrap_or_default().to_string() }
            })
            .collect();
    }
    let chars: Vec<char> = text.chars().collect();
    if chars.len() == glyphs {
        return chars.into_iter().map(String::from).collect();
    }
    (0..glyphs).map(|i| if i == 0 { text.to_string() } else { String::new() }).collect()
}

fn run_glyphs(size: f32, glyphs: &[(u32, f32, f32)], text: &str, ranges: &[std::ops::Range<usize>], out: &mut Vec<TextGlyph>) {
    if glyphs.is_empty() || !(size.is_finite() && size > 0.0) {
        return;
    }
    let texts = glyph_texts(glyphs.len(), text, ranges);
    // the last glyph's advance isn't in the run: the run's average, else half an em
    let average = match (glyphs.first(), glyphs.last()) {
        (Some(a), Some(b)) if glyphs.len() > 1 && b.1 > a.1 => (b.1 - a.1) / (glyphs.len() - 1) as f32,
        _ => size * 0.5,
    };
    for (i, ((_, x, baseline), t)) in glyphs.iter().zip(texts).enumerate() {
        if t.trim().is_empty() {
            continue;
        }
        let next = glyphs.get(i + 1).map(|g| g.1).filter(|n| *n > *x);
        let x1 = next.unwrap_or(x + average.min(size));
        out.push(text_glyph(t, f64::from(*x), f64::from(x1), f64::from(*baseline), f64::from(size), Affine::IDENTITY));
    }
}

/// The web and mail links in `draws`: each linked glyph run's box.
fn collect_links(draws: &[Draw], out: &mut Vec<LinkInfo>) {
    for d in draws {
        match d {
            Draw::Glyphs { size, glyphs, link: Some(uri), .. } if is_web_link(uri) => {
                let (Some(first), Some(last)) = (glyphs.first(), glyphs.last()) else { continue };
                let x1 = last.1 + size * 0.5;
                let top = glyphs.iter().map(|g| g.2).fold(f32::INFINITY, f32::min) - size * ASCENT;
                let bottom = glyphs.iter().map(|g| g.2).fold(f32::NEG_INFINITY, f32::max) + size * DESCENT;
                // a link set in several runs: one rectangle per run, all going to the same place
                out.push(LinkInfo { rect: vec![first.1, top, x1, bottom], uri: Some(uri.clone()), page: None, top: None });
            }
            Draw::Figure { draws, .. } => collect_links(draws, out),
            Draw::Clip { items, .. } => collect_links(items, out),
            _ => {}
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn glyph_texts_follow_the_byte_ranges() {
        assert_eq!(glyph_texts(3, "abc", &[0..1, 1..2, 2..3]), ["a", "b", "c"]);
        // a ligature: two glyphs for one cluster keep its text once
        assert_eq!(glyph_texts(2, "fi", &[0..2, 0..2]), ["fi", ""]);
        assert_eq!(glyph_texts(2, "ab", &[]), ["a", "b"]);
        assert_eq!(glyph_texts(2, "abc", &[]), ["abc", ""]);
    }

    /// The app counts UTF-16 code units, WordCraft counts bytes: an Arabic letter is two bytes, so
    /// without the conversion a tap comes back about twice as far along the line as it was put.
    #[test]
    fn offsets_cross_between_bytes_and_the_fields_utf16_units() {
        let arabic = "سعر 2026 دولار";
        assert_eq!(arabic.chars().count(), 14);
        assert_eq!(arabic.len(), 22);
        assert_eq!(utf16_offset(arabic, 0), 0);
        assert_eq!(utf16_offset(arabic, "سعر".len()), 3);
        assert_eq!(utf16_offset(arabic, arabic.len()), 14);
        // a byte offset inside a letter rounds back to the start of that letter
        assert_eq!(utf16_offset(arabic, 5), 2);
        assert_eq!(byte_offset(arabic, 3), "سعر".len());
        assert_eq!(byte_offset(arabic, 14), arabic.len());
        assert_eq!(byte_offset(arabic, 99), arabic.len());
        // an emoji is two UTF-16 units, as Compose's TextRange counts it, and four bytes
        let emoji = "a😀b";
        assert_eq!(utf16_offset(emoji, 5), 3);
        assert_eq!(utf16_offset(emoji, emoji.len()), 4);
        assert_eq!(byte_offset(emoji, 3), 5);
        assert_eq!(byte_offset(emoji, 4), emoji.len());
        // and the two are inverses everywhere a caret can be
        for k in 0..=14 {
            assert_eq!(utf16_offset(arabic, byte_offset(arabic, k)), k);
        }
    }

    #[test]
    fn spaces_are_left_to_the_gaps() {
        let mut out = Vec::new();
        run_glyphs(10.0, &[(1, 0.0, 20.0), (2, 5.0, 20.0), (3, 10.0, 20.0)], "a b", &[0..1, 1..2, 2..3], &mut out);
        let texts: Vec<&str> = out.iter().map(|g| g.text.as_str()).collect();
        assert_eq!(texts, ["a", "b"]);
        let a = out.first().map(|g| g.rect).unwrap_or_default();
        let want = [0.0, 12.0, 5.0, 22.2];
        assert!(a.iter().zip(want).all(|(g, w)| (g - w).abs() < 1e-4), "{a:?}");
    }
}
