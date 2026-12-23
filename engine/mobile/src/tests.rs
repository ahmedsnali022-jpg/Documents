//! Host tests of the API the Android app uses (`cargo test -p artefact-mobile`).

use std::path::PathBuf;
use std::sync::atomic::{AtomicU32, Ordering};

use super::*;

/// A fresh folder for one test's files.
fn scratch() -> PathBuf {
    static N: AtomicU32 = AtomicU32::new(0);
    let dir = std::env::temp_dir().join(format!("artefact-mobile-test-{}-{}", std::process::id(), N.fetch_add(1, Ordering::Relaxed)));
    std::fs::create_dir_all(&dir).unwrap();
    dir
}

/// A blank PDF of `pages` US Letter pages, written to a fresh folder.
fn blank_pdf(pages: usize) -> String {
    let bytes = pdfcraft_engine::Session::new().create_blank(612.0, 792.0, pages).unwrap();
    let path = scratch().join("blank.pdf");
    std::fs::write(&path, bytes.as_slice()).unwrap();
    path.to_string_lossy().into_owned()
}

#[test]
fn opens_a_document_and_describes_its_pages() {
    let s = MobileSession::new();
    let info = s.open(blank_pdf(3), None).unwrap();
    assert_eq!(info.name, "blank.pdf");
    assert_eq!(info.pages.len(), 3);
    assert_eq!((info.pages[0].width, info.pages[0].height), (612.0, 792.0));
    assert_eq!(info.pages[2].label, "3");
    assert!(!info.dirty);
    assert!(info.undo.is_none());
    assert_eq!(s.documents(), vec![info.id]);
}

#[test]
fn renders_a_page_and_a_tile() {
    let s = MobileSession::new();
    let doc = s.open(blank_pdf(1), None).unwrap().id;
    let img = s.render_page(doc, 0, 0.5, None).unwrap();
    assert_eq!((img.width, img.height), (306, 396));
    assert_eq!(img.rgba.len(), 306 * 396 * 4);
    // a blank page is opaque white
    assert!(img.rgba.chunks(4).all(|p| p == [255, 255, 255, 255]));
    let tile = s.render_page(doc, 0, 2.0, Some(TileRect { x: 100, y: 200, width: 64, height: 32 })).unwrap();
    assert_eq!((tile.width, tile.height), (64, 32));
    // renderers are reused, and again after an edit changes the document
    s.render_page(doc, 0, 0.25, None).unwrap();
    s.execute("page_rotate".into(), format!(r#"{{"doc": {doc}, "degrees": 90}}"#)).unwrap();
    let turned = s.render_page(doc, 0, 0.5, None).unwrap();
    assert_eq!((turned.width, turned.height), (396, 306));
}

#[test]
fn refuses_bad_render_requests() {
    let s = MobileSession::new();
    let doc = s.open(blank_pdf(2), None).unwrap().id;
    assert!(matches!(s.render_page(doc, 2, 1.0, None), Err(MobileError::Render(_))));
    for scale in [0.0, -1.0, f32::NAN, f32::INFINITY] {
        assert!(matches!(s.render_page(doc, 0, scale, None), Err(MobileError::Render(_))), "{scale}");
    }
    assert!(matches!(s.render_page(doc + 1, 0, 1.0, None), Err(MobileError::NoDocument(_))));
    // an absurd scale is capped, not an allocation of terabytes
    let huge = s.render_page(doc, 0, 1.0e9, None).unwrap();
    assert!(huge.width <= pdfcraft_render::MAX_SIDE as u32 && huge.height <= pdfcraft_render::MAX_SIDE as u32);
}

#[test]
fn runs_tools_and_tracks_undo() {
    let s = MobileSession::new();
    let doc = s.open(blank_pdf(2), None).unwrap().id;
    let before = s.document(doc).unwrap().generation;
    let out = s.execute("page_delete".into(), format!(r#"{{"doc": {doc}, "pages": [2]}}"#)).unwrap();
    let v: Value = serde_json::from_str(&out).unwrap();
    assert_eq!(v["pages"], 1);
    let info = s.document(doc).unwrap();
    assert_eq!(info.pages.len(), 1);
    assert!(info.dirty);
    assert!(info.undo.is_some());
    assert_ne!(info.generation, before);
    s.execute("edit_undo".into(), format!(r#"{{"doc": {doc}}}"#)).unwrap();
    assert_eq!(s.document(doc).unwrap().pages.len(), 2);
}

#[test]
fn reports_tool_errors_instead_of_failing_hard() {
    let s = MobileSession::new();
    assert!(matches!(s.execute("no_such_tool".into(), String::new()), Err(MobileError::Command(_))));
    assert!(matches!(s.execute("doc_info".into(), "{not json".into()), Err(MobileError::Command(_))));
    assert!(matches!(s.execute("doc_info".into(), r#"{"doc": 99}"#.into()), Err(MobileError::Command(_))));
    assert!(matches!(s.execute("doc_info".into(), "[1, 2]".into()), Err(MobileError::Command(_))));
    assert!(!s.tools().is_empty());
}

#[test]
fn open_failures_are_told_apart() {
    let s = MobileSession::new();
    assert!(matches!(s.open("relative.pdf".into(), None), Err(MobileError::Open(_))));
    let junk = scratch().join("junk.pdf");
    std::fs::write(&junk, b"this is not a pdf").unwrap();
    assert!(matches!(s.open(junk.to_string_lossy().into_owned(), None), Err(MobileError::Open(_))));
    let missing = scratch().join("missing.pdf");
    assert!(matches!(s.open(missing.to_string_lossy().into_owned(), None), Err(MobileError::Open(_))));
}

#[test]
fn asks_for_a_password_and_opens_with_the_right_one() {
    let s = MobileSession::new();
    let path = blank_pdf(1);
    let doc = s.open(path.clone(), None).unwrap().id;
    s.execute("doc_protect".into(), format!(r#"{{"doc": {doc}, "open_password": "secret"}}"#)).unwrap();
    let locked = scratch().join("locked.pdf").to_string_lossy().into_owned();
    s.execute("doc_save".into(), json!({ "doc": doc, "path": locked }).to_string()).unwrap();
    s.close(doc, true).unwrap();
    assert!(matches!(s.open(locked.clone(), None), Err(MobileError::NeedsPassword)));
    assert!(matches!(s.open(locked.clone(), Some("wrong".into())), Err(MobileError::WrongPassword)));
    let info = s.open(locked, Some("secret".into())).unwrap();
    assert!(info.encrypted);
    let img = s.render_page(info.id, 0, 0.1, None).unwrap();
    assert!(img.width > 0);
}

#[test]
fn flattens_the_outline() {
    let s = MobileSession::new();
    let doc = s.open(blank_pdf(3), None).unwrap().id;
    assert!(s.outline(doc).unwrap().is_empty());
    s.execute("bookmark_add".into(), format!(r#"{{"doc": {doc}, "title": "Intro", "page": 1}}"#)).unwrap();
    s.execute("bookmark_add".into(), format!(r#"{{"doc": {doc}, "title": "End", "page": 3}}"#)).unwrap();
    let outline = s.outline(doc).unwrap();
    assert_eq!(outline.iter().map(|e| (e.title.as_str(), e.level, e.page)).collect::<Vec<_>>(), vec![("Intro", 0, Some(0)), ("End", 0, Some(2))]);
    assert!(s.document(doc).unwrap().has_outline);
}

#[test]
fn closing_refuses_to_lose_edits() {
    let s = MobileSession::new();
    let doc = s.open(blank_pdf(2), None).unwrap().id;
    s.execute("page_delete".into(), format!(r#"{{"doc": {doc}, "pages": [1]}}"#)).unwrap();
    assert!(s.close(doc, false).is_err());
    s.close(doc, true).unwrap();
    assert!(s.documents().is_empty());
    assert!(matches!(s.document(doc), Err(MobileError::NoDocument(_))));
}

/// A PDF made from plain text, written to a fresh folder.
fn text_pdf(text: &str) -> String {
    let bytes = pdfcraft_engine::Session::new().create_from_text("Notes", text).unwrap();
    let path = scratch().join("notes.pdf");
    std::fs::write(&path, bytes.as_slice()).unwrap();
    path.to_string_lossy().into_owned()
}

#[test]
fn selects_words_and_reads_their_text() {
    let s = MobileSession::new();
    let doc = s.open(text_pdf("Hello brave world\nSecond line here"), None).unwrap().id;
    assert!(s.glyph_count(doc, 0).unwrap() > 20);
    let hits = s.find_in_page(doc, 0, "brave".into(), false, false).unwrap();
    assert_eq!(hits.len(), 1);
    let hit = &hits[0];
    assert_eq!(s.text_of(doc, hit.range).unwrap(), "brave");
    assert_eq!(hit.rects.len(), 4);
    assert!(hit.context.contains("Hello brave world"));
    // a long press in the middle of the word selects all of it
    let (cx, cy) = ((hit.rects[0] + hit.rects[2]) / 2.0, (hit.rects[1] + hit.rects[3]) / 2.0);
    let word = s.word_at(doc, 0, cx, cy, 4.0).unwrap().unwrap();
    assert_eq!(word, hit.range);
    // far from any text there is no word
    assert!(s.word_at(doc, 0, 600.0, 780.0, 4.0).unwrap().is_none());
    // a range across the line break reads both lines
    let all = TextRange { page: 0, start: 0, end: s.glyph_count(doc, 0).unwrap() };
    assert_eq!(s.text_of(doc, all).unwrap(), "Hello brave world\nSecond line here");
    assert_eq!(s.text_rects(doc, all).unwrap().len(), 8);
    // out-of-range glyph indices are clamped, not a crash
    let wild = TextRange { page: 0, start: 5, end: u32::MAX };
    assert!(s.text_of(doc, wild).is_ok());
    assert!(s.glyph_rect(doc, 0, u32::MAX).unwrap().is_empty());
    assert!(s.text_of(doc, TextRange { page: 9, start: 0, end: 1 }).is_err());
}

#[test]
fn search_options_and_fresh_text_after_an_edit() {
    let s = MobileSession::new();
    let doc = s.open(text_pdf("Cat cat CAT category"), None).unwrap().id;
    assert_eq!(s.find_in_page(doc, 0, "cat".into(), false, false).unwrap().len(), 4);
    assert_eq!(s.find_in_page(doc, 0, "cat".into(), true, false).unwrap().len(), 2);
    assert_eq!(s.find_in_page(doc, 0, "cat".into(), false, true).unwrap().len(), 3);
    assert!(s.find_in_page(doc, 0, "  ".into(), false, false).unwrap().is_empty());
    let before = s.find_in_page(doc, 0, "Cat".into(), true, false).unwrap()[0].rects.clone();
    // turning the page changes where the text is: the cache follows the document's version
    s.execute("page_rotate".into(), format!(r#"{{"doc": {doc}, "degrees": 90}}"#)).unwrap();
    let after = s.find_in_page(doc, 0, "Cat".into(), true, false).unwrap()[0].rects.clone();
    assert_ne!(before, after);
}

#[test]
fn lists_comments_links_widgets_and_thumbnails() {
    let s = MobileSession::new();
    let path = blank_pdf(2);
    let doc = s.open(path.clone(), None).unwrap().id;
    assert!(s.comments(doc).unwrap().is_empty());
    s.execute(
        "comment_add".into(),
        json!({"doc": doc, "page": 2, "type": "note", "at": [100, 120], "contents": "Look here", "author": "Ann"}).to_string(),
    )
    .unwrap();
    let comments = s.comments(doc).unwrap();
    assert_eq!(comments.len(), 1);
    let c = &comments[0];
    assert_eq!((c.page, c.subtype.as_str(), c.contents.as_deref(), c.author.as_deref()), (1, "Text", Some("Look here"), Some("Ann")));
    // its rectangle is in page points from the top-left, where it was put
    assert!((c.rect[0] - 100.0).abs() < 1.0 && (c.rect[1] - 120.0).abs() < 1.0, "{:?}", c.rect);
    // the index is the one the comment tools take (1-based there)
    s.execute("comment_delete".into(), json!({"doc": doc, "page": c.page + 1, "index": c.index + 1}).to_string()).unwrap();
    assert!(s.comments(doc).unwrap().is_empty());

    s.execute("link_add".into(), json!({"doc": doc, "page": 1, "rect": [50, 60, 150, 80], "to_page": 2}).to_string()).unwrap();
    s.execute("link_add".into(), json!({"doc": doc, "page": 1, "rect": [50, 100, 150, 120], "url": "https://example.org/a"}).to_string()).unwrap();
    let links = s.links(doc, 0).unwrap();
    assert_eq!(links.len(), 2);
    let to_page = links.iter().find(|l| l.page.is_some()).unwrap();
    assert_eq!(to_page.page, Some(1));
    assert!((to_page.rect[1] - 60.0).abs() < 1.0 && (to_page.rect[3] - 80.0).abs() < 1.0, "{:?}", to_page.rect);
    assert_eq!(links.iter().find_map(|l| l.uri.clone()).as_deref(), Some("https://example.org/a"));
    assert!(s.links(doc, 7).unwrap().is_empty());

    s.execute("form_add_field".into(), json!({"doc": doc, "page": 1, "type": "text", "rect": [72, 200, 272, 224], "name": "who"}).to_string())
        .unwrap();
    s.execute("form_add_field".into(), json!({"doc": doc, "page": 1, "type": "checkbox", "rect": [72, 240, 90, 258], "name": "ok"}).to_string())
        .unwrap();
    let widgets = s.widgets(doc).unwrap();
    let who = widgets.iter().find(|w| w.field == "who").unwrap();
    assert_eq!((who.kind.as_str(), who.page), ("text", 0));
    assert!((who.rect[0] - 72.0).abs() < 1.0 && (who.rect[1] - 200.0).abs() < 1.0, "{:?}", who.rect);
    s.execute("form_fill".into(), json!({"doc": doc, "values": {"who": "Bo", "ok": true}}).to_string()).unwrap();
    let widgets = s.widgets(doc).unwrap();
    assert_eq!(widgets.iter().find(|w| w.field == "who").unwrap().value.as_deref(), Some("Bo"));
    assert!(widgets.iter().find(|w| w.field == "ok").unwrap().on);

    let thumb = file_thumbnail(path, 100).unwrap();
    assert!(thumb.height <= 100 && thumb.height >= 99 && thumb.width < thumb.height);
    assert!(file_thumbnail("/no/such/file.pdf".into(), 100).is_err());
    assert!(s.attachments(doc).unwrap().is_empty());
    assert!(s.save_attachment(doc, 0, scratch().join("x").to_string_lossy().into_owned()).is_err());
}

/// A WAV file of 16-bit mono PCM at 16 kHz holding `samples`.
fn wav_file(samples: &[i16]) -> String {
    let data: Vec<u8> = samples.iter().flat_map(|s| s.to_le_bytes()).collect();
    let mut w = Vec::new();
    w.extend_from_slice(b"RIFF");
    w.extend_from_slice(&(36 + data.len() as u32).to_le_bytes());
    w.extend_from_slice(b"WAVEfmt ");
    w.extend_from_slice(&16u32.to_le_bytes());
    w.extend_from_slice(&[1, 0, 1, 0]);
    w.extend_from_slice(&16000u32.to_le_bytes());
    w.extend_from_slice(&32000u32.to_le_bytes());
    w.extend_from_slice(&[2, 0, 16, 0]);
    w.extend_from_slice(b"data");
    w.extend_from_slice(&(data.len() as u32).to_le_bytes());
    w.extend_from_slice(&data);
    let path = scratch().join("voice.wav");
    std::fs::write(&path, w).unwrap();
    path.to_string_lossy().into_owned()
}

#[test]
fn a_voice_comment_keeps_its_recording() {
    let s = MobileSession::new();
    let doc = s.open(blank_pdf(1), None).unwrap().id;
    let samples: Vec<i16> = (0..1600).map(|i| ((i as f32 * 0.2).sin() * 12000.0) as i16).collect();
    let wav = wav_file(&samples);
    let args = serde_json::json!({ "doc": doc, "page": 1, "type": "sound", "at": [100, 100], "path": wav, "author": "Tester" });
    s.execute("comment_add".into(), args.to_string()).unwrap();
    let c = s.comments(doc).unwrap();
    assert_eq!(c.len(), 1);
    assert_eq!(c[0].subtype, "Sound");
    // the icon sits where the page was tapped
    assert!((c[0].rect[0] - 100.0).abs() < 0.5 && (c[0].rect[1] - 100.0).abs() < 0.5, "{:?}", c[0].rect);
    // the recording comes back out as the same samples
    let out = scratch().join("out.wav");
    s.save_sound(doc, 0, c[0].index, out.to_string_lossy().into_owned()).unwrap();
    let back = std::fs::read(&out).unwrap();
    assert_eq!(&back[..4], b"RIFF");
    assert_eq!(u32::from_le_bytes([back[24], back[25], back[26], back[27]]), 16000);
    let pcm: Vec<i16> = back[44..].as_chunks::<2>().0.iter().map(|b| i16::from_le_bytes(*b)).collect();
    assert_eq!(pcm, samples);
    // it survives saving and reopening
    let saved = scratch().join("voice.pdf");
    s.execute("doc_save".into(), serde_json::json!({ "doc": doc, "path": saved, "full": true }).to_string()).unwrap();
    let again = s.open(saved.to_string_lossy().into_owned(), None).unwrap().id;
    let c = s.comments(again).unwrap();
    assert_eq!(c[0].subtype, "Sound");
    s.save_sound(again, 0, c[0].index, out.to_string_lossy().into_owned()).unwrap();
    assert_eq!(std::fs::read(&out).unwrap(), back);
    // not a recording: a clear error, no comment
    let bad = scratch().join("bad.wav");
    std::fs::write(&bad, b"RIFF....WAVEjunk").unwrap();
    let args = serde_json::json!({ "doc": doc, "page": 1, "type": "sound", "at": [10, 10], "path": bad });
    assert!(s.execute("comment_add".into(), args.to_string()).is_err());
    assert!(s.save_sound(doc, 0, 99, out.to_string_lossy().into_owned()).is_err());
}

/// A one-page PDF with a file attached to the document (`data.csv`) and one on a comment (`note.txt`).
fn attachments_pdf() -> String {
    let objects = [
        "<< /Type /Catalog /Pages 2 0 R /Names << /EmbeddedFiles 6 0 R >> >>",
        "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Annots [4 0 R] >>",
        "<< /Type /Annot /Subtype /FileAttachment /Rect [10 10 30 30] /FS 5 0 R /Contents (note) >>",
        "<< /Type /Filespec /F (note.txt) /EF << /F 7 0 R >> >>",
        "<< /Names [(data.csv) 8 0 R] >>",
        "<< /Type /EmbeddedFile /Length 5 >>\nstream\nhello\nendstream",
        "<< /Type /Filespec /F (data.csv) /EF << /F 9 0 R >> >>",
        "<< /Type /EmbeddedFile /Length 3 >>\nstream\na,b\nendstream",
    ];
    let mut pdf = String::from("%PDF-1.7\n");
    let mut offsets = Vec::new();
    for (i, body) in objects.iter().enumerate() {
        offsets.push(pdf.len());
        pdf.push_str(&format!("{} 0 obj\n{body}\nendobj\n", i + 1));
    }
    let xref = pdf.len();
    pdf.push_str(&format!("xref\n0 {}\n0000000000 65535 f \n", objects.len() + 1));
    for o in offsets {
        pdf.push_str(&format!("{o:010} 00000 n \n"));
    }
    pdf.push_str(&format!("trailer\n<< /Size {} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF\n", objects.len() + 1));
    let path = scratch().join("attachments.pdf");
    std::fs::write(&path, pdf).unwrap();
    path.to_string_lossy().into_owned()
}

#[test]
fn tells_document_attachments_from_comment_attachments() {
    let s = MobileSession::new();
    let info = s.open(attachments_pdf(), None).unwrap();
    // only the document's own file counts for the Attachments list
    assert_eq!(info.attachments, 1);
    let list = s.attachments(info.id).unwrap();
    let doc_file = list.iter().find(|a| a.name == "data.csv").unwrap();
    let comment_file = list.iter().find(|a| a.name == "note.txt").unwrap();
    assert!(!doc_file.on_page);
    assert!(comment_file.on_page);
}

#[test]
fn reading_blocks_split_paragraphs_and_map_characters_to_glyphs() {
    let s = MobileSession::new();
    let doc = s.open(text_pdf("First paragraph here.\n\nSecond one follows."), None).unwrap().id;
    let blocks = s.reading_blocks(doc, 0).unwrap();
    let texts: Vec<&str> = blocks.iter().map(|b| b.text.as_str()).collect();
    assert_eq!(texts, vec!["First paragraph here.", "Second one follows."]);
    for b in &blocks {
        // one glyph per character, within the block's range and in order
        assert_eq!(b.glyph_of_char.len(), b.text.chars().count());
        assert!(b.glyph_of_char.windows(2).all(|w| w[0] <= w[1]));
        assert!(b.glyph_of_char.iter().all(|&g| g >= b.range.start && g < b.range.end));
    }
    // the word "Second" maps to glyphs whose text is that word
    let second = &blocks[1];
    let range = TextRange { page: 0, start: second.glyph_of_char[0], end: second.glyph_of_char[5] + 1 };
    assert_eq!(s.text_of(doc, range).unwrap(), "Second");
}

#[test]
fn signs_with_a_digital_id_and_trusts_its_signer() {
    let s = MobileSession::new();
    let dir = scratch();
    let id = dir.join("me.p12").to_string_lossy().into_owned();
    let made = json!({ "name": "Test Signer", "email": "signer@example.com", "password": "secret12", "path": id });
    s.execute("sign_id_create".into(), made.to_string()).unwrap();
    // the file's certificate, and a wrong password told apart
    let info = digital_id_info(id.clone(), "secret12".into()).unwrap();
    assert_eq!(info.name, "Test Signer");
    assert_eq!(info.email.as_deref(), Some("signer@example.com"));
    assert!(info.self_signed && info.valid_to > info.valid_from && info.problem.is_none());
    assert_eq!(info.sha256.replace(' ', "").len(), 64);
    assert!(matches!(digital_id_info(id.clone(), "wrong".into()), Err(MobileError::WrongPassword)));
    let junk = dir.join("junk.p12");
    std::fs::write(&junk, b"not a digital id").unwrap();
    assert!(matches!(digital_id_info(junk.to_string_lossy().into_owned(), "x".into()), Err(MobileError::Command(_))));

    // signing writes the signed file over the working copy the document was opened from
    let path = blank_pdf(1);
    let doc = s.open(path.clone(), None).unwrap().id;
    assert!(s.signer_certificate(doc, "Signature1".into()).unwrap().is_none());
    let args =
        json!({ "doc": doc, "id": id, "password": "secret12", "page": 1, "rect": [72, 72, 252, 122], "graphic": { "text": "Test" }, "out": path });
    let out: Value = serde_json::from_str(&s.execute("sign_document".into(), args.to_string()).unwrap()).unwrap();
    let field = out["signature"]["field"].as_str().unwrap().to_string();
    assert_eq!(out["signature"]["status"], "unknown");
    let info = s.document(doc).unwrap();
    assert!(info.signed && !info.dirty && info.undo.is_none());
    assert_eq!(std::fs::read(&path).unwrap().len() as u64, out["bytes"].as_u64().unwrap());

    // trusting the signer's certificate makes the signature valid
    let cert = s.signer_certificate(doc, field).unwrap().unwrap();
    let cer = dir.join("signer.cer");
    std::fs::write(&cer, &cert).unwrap();
    s.execute("sign_trust".into(), json!({ "paths": [cer.to_string_lossy()] }).to_string()).unwrap();
    let list: Value = serde_json::from_str(&s.execute("sign_list".into(), json!({ "doc": doc }).to_string()).unwrap()).unwrap();
    assert_eq!(list["all_valid"], true);

    // an edit after signing is saved incrementally: the signature stays valid
    s.execute("comment_add".into(), json!({ "doc": doc, "page": 1, "type": "note", "at": [300, 300], "contents": "after" }).to_string()).unwrap();
    s.execute("doc_save".into(), json!({ "doc": doc }).to_string()).unwrap();
    let list: Value = serde_json::from_str(&s.execute("sign_list".into(), json!({ "doc": doc }).to_string()).unwrap()).unwrap();
    assert_eq!(list["signatures"][0]["status"], "valid");
    assert_eq!(list["signatures"][0]["modification"], "allowed");
}

/// A form's scripts run through the calls the app makes: filling a field recalculates a scripted
/// total and returns its alert, and a button's script (from `form_actions`) runs with `js_run`.
#[test]
fn form_scripts_run_when_fields_are_filled_and_buttons_pressed() {
    let s = MobileSession::new();
    let doc = s.open(blank_pdf(1), None).unwrap().id;
    let run = |tool: &str, args: Value| -> Value { serde_json::from_str(&s.execute(tool.into(), args.to_string()).unwrap()).unwrap() };
    for (i, name) in ["a", "b", "total"].into_iter().enumerate() {
        let y = 100 + 30 * i;
        run("form_add_field", json!({"doc": doc, "page": 1, "type": "text", "rect": [200, y, 360, y + 20], "name": name}));
    }
    run("form_add_field", json!({"doc": doc, "page": 1, "type": "button", "rect": [200, 200, 360, 224], "name": "double", "caption": "Double a"}));
    let sum = "event.value = Number(this.getField(\"a\").value) + Number(this.getField(\"b\").value); if (event.value > 9) app.alert(\"Big\");";
    run("form_set_script", json!({"doc": doc, "field": "total", "event": "calculate", "script": sum}));
    let double = "var a = this.getField(\"a\"); a.value = Number(a.value) * 2; app.alert(\"a is now \" + a.value);";
    run("form_set_script", json!({"doc": doc, "field": "double", "event": "mouse_up", "script": double}));
    let total = |s: &MobileSession| s.widgets(doc).unwrap().into_iter().find(|w| w.field == "total").and_then(|w| w.value);

    run("form_fill", json!({"doc": doc, "values": {"a": "2"}}));
    let filled = run("form_fill", json!({"doc": doc, "values": {"b": "3"}}));
    assert_eq!(total(&s).as_deref(), Some("5"), "{filled}");
    let actions = run("form_actions", json!({"doc": doc, "field": "double"}));
    let script = actions["actions"][0]["javascript"].as_str().unwrap().to_owned();
    let pressed = run("js_run", json!({"doc": doc, "field": "double", "script": script}));
    assert_eq!(pressed["alerts"], json!(["a is now 4"]), "{pressed}");
    assert_eq!(total(&s).as_deref(), Some("7"));
    let big = run("form_fill", json!({"doc": doc, "values": {"b": "8"}}));
    assert_eq!(big["alerts"], json!(["Big"]), "{big}");
}

/// Dump a page of a real document as raw RGBA (width, height, then the pixels) so it can be looked
/// at: `FIXTURE=<path> DUMP=<path> cargo test -p artefact-mobile dump_a_page -- --ignored --nocapture`.
#[test]
#[ignore]
fn dump_a_page() {
    let Ok(path) = std::env::var("FIXTURE") else { return };
    let out = std::env::var("DUMP").unwrap_or_else(|_| "/tmp/page.rgba".into());
    let scale: f32 = std::env::var("DUMP_SCALE").ok().and_then(|v| v.parse().ok()).unwrap_or(2.0);
    let s = MobileSession::new();
    let d = s.open(path, None).unwrap();
    let text = s.page_plain_text(d.id, 0).unwrap();
    println!("PLAIN TEXT:\n{text}");
    let img = s.render_page(d.id, 0, scale, None).unwrap();
    let mut bytes = Vec::with_capacity(8 + img.rgba.len());
    bytes.extend_from_slice(&img.width.to_le_bytes());
    bytes.extend_from_slice(&img.height.to_le_bytes());
    bytes.extend_from_slice(&img.rgba);
    std::fs::write(&out, bytes).unwrap();
    println!("WROTE {out} {}x{}", img.width, img.height);
}

/// A Word document (.docx) holding `text`, written by WordCraft into a fresh folder as `name`.
fn word_file(text: &str, name: &str) -> String {
    let doc = wordcraft_engine::doc::Document::from_text(text);
    let bytes = wordcraft_engine::io::save_bytes("doc.docx", &doc).unwrap();
    let path = scratch().join(name);
    std::fs::write(&path, bytes).unwrap();
    path.to_string_lossy().into_owned()
}

#[test]
fn opens_a_word_document_beside_the_pdfs() {
    let s = MobileSession::new();
    let pdf = s.open(blank_pdf(1), None).unwrap();
    let word = s.open(word_file("Quarterly results were strong.", "Report.docx"), None).unwrap();
    assert_eq!(word.kind, DocumentKind::Word);
    assert_eq!(pdf.kind, DocumentKind::Pdf);
    assert_ne!(word.id, pdf.id);
    assert_eq!(word.name, "Report.docx");
    assert_eq!(word.pages.len(), 1);
    assert!(word.pages[0].width > 500.0 && word.pages[0].height > 700.0, "{:?}", word.pages[0]);
    assert!(word.read_only_reason.is_none(), "Word documents are editable");
    assert_eq!(s.documents(), vec![pdf.id, word.id]);
    assert_eq!(s.document(word.id).unwrap().pages.len(), 1);
    // the PDF-only lists are empty, not errors
    assert!(s.comments(word.id).unwrap().is_empty());
    assert!(s.widgets(word.id).unwrap().is_empty());
    assert!(s.outline(word.id).unwrap().is_empty());
    s.close(word.id, false).unwrap();
    assert_eq!(s.documents(), vec![pdf.id]);
}

#[test]
fn a_word_document_is_told_by_its_bytes_not_its_name() {
    // a working copy named as a PDF is still read as the Word document it is
    let s = MobileSession::new();
    let info = s.open(word_file("Hello.", "Letter.pdf"), None).unwrap();
    assert_eq!(info.kind, DocumentKind::Word);
}

#[test]
fn renders_a_word_page_and_a_tile_with_its_text() {
    let s = MobileSession::new();
    let doc = s.open(word_file("Inked words on the page.", "Ink.docx"), None).unwrap();
    let page = s.render_page(doc.id, 0, 1.0, None).unwrap();
    assert_eq!((page.width, page.height), (doc.pages[0].width.ceil() as u32, doc.pages[0].height.ceil() as u32));
    assert_eq!(page.rgba.len() as u32, page.width * page.height * 4);
    // the words are drawn: some pixel of the page is dark
    let dark = page.rgba.as_chunks::<4>().0.iter().any(|p| p[0] < 100 && p[3] == 255);
    assert!(dark, "nothing drawn on the page");
    let tile = s.render_page(doc.id, 0, 2.0, Some(TileRect { x: 100, y: 100, width: 64, height: 32 })).unwrap();
    assert_eq!((tile.width, tile.height), (64, 32));
    assert!(s.render_page(doc.id, 5, 1.0, None).is_err());
}

#[test]
fn a_word_page_can_be_searched_selected_and_read() {
    let s = MobileSession::new();
    let doc = s.open(word_file("The quick brown fox jumps over the lazy dog.", "Fox.docx"), None).unwrap().id;
    assert!(s.glyph_count(doc, 0).unwrap() > 30);
    assert_eq!(s.page_plain_text(doc, 0).unwrap().trim(), "The quick brown fox jumps over the lazy dog.");
    let hits = s.find_in_page(doc, 0, "brown fox".into(), false, false).unwrap();
    assert_eq!(hits.len(), 1);
    let hit = hits.first().unwrap();
    assert_eq!(s.text_of(doc, hit.range).unwrap(), "brown fox");
    assert_eq!(hit.rects.len(), 4);
    // a long press on "brown" selects the word
    let [x0, y0, x1, y1] = [hit.rects[0], hit.rects[1], hit.rects[2], hit.rects[3]];
    let word = s.word_at(doc, 0, x0 + 2.0, (y0 + y1) / 2.0, 2.0).unwrap().unwrap();
    assert_eq!(s.text_of(doc, word).unwrap(), "brown");
    assert!(x1 > x0);
    let blocks = s.reading_blocks(doc, 0).unwrap();
    assert_eq!(blocks.len(), 1);
    assert_eq!(blocks[0].text, "The quick brown fox jumps over the lazy dog.");
}

#[test]
fn a_word_thumbnail_fits_the_size_asked() {
    let img = file_thumbnail(word_file("Thumb.", "Thumb.docx"), 120).unwrap();
    assert_eq!(img.width.max(img.height), 120);
}

#[test]
#[ignore = "renders the file in ARTEFACT_SAMPLE to raw RGBA beside it, for a look"]
fn render_sample() {
    let Ok(path) = std::env::var("ARTEFACT_SAMPLE") else { return };
    let s = MobileSession::new();
    let info = s.open(path.clone(), None).unwrap();
    eprintln!("{:?} pages {} title {:?}", info.kind, info.pages.len(), info.title);
    for p in 0..info.pages.len() as u32 {
        let img = s.render_page(info.id, p, 1.5, None).unwrap();
        std::fs::write(format!("{path}.{p}.{}x{}.rgba", img.width, img.height), &img.rgba).unwrap();
        eprintln!("hits {:?}", s.find_in_page(info.id, p, "revenue".into(), false, false).unwrap().len());
        eprintln!("links {:?}", s.links(info.id, p).unwrap());
    }
}

/// A presentation (.pptx) whose title slide reads `title`, written by DeckCraft into a fresh folder.
fn deck_file(title: &str, name: &str) -> String {
    let mut p = deckcraft_model::defaults::new_presentation(None);
    let slide = std::sync::Arc::make_mut(p.slides.first_mut().unwrap());
    let shape = slide.shapes.iter_mut().find(|s| s.ph.is_some()).unwrap();
    shape.text = Some(deckcraft_model::text::TextBody::from_text(title));
    let path = scratch().join(name);
    std::fs::write(&path, deckcraft_pptx::export(&p).unwrap()).unwrap();
    path.to_string_lossy().into_owned()
}

#[test]
fn a_slide_reports_its_speaker_notes() {
    let mut p = deckcraft_model::defaults::new_presentation(None);
    let slide = std::sync::Arc::make_mut(p.slides.first_mut().unwrap());
    slide.notes = deckcraft_model::text::TextBody::from_text("Say hello, then show the chart.");
    let path = scratch().join("Notes.pptx");
    std::fs::write(&path, deckcraft_pptx::export(&p).unwrap()).unwrap();
    let s = MobileSession::new();
    let id = s.open(path.to_string_lossy().into_owned(), None).unwrap().id;
    assert!(s.slide_notes(id, 0).unwrap().contains("Say hello"), "{:?}", s.slide_notes(id, 0));
    assert_eq!(s.slide_notes(id, 99).unwrap(), "", "no such slide: empty");
    let pdf = s.open(blank_pdf(1), None).unwrap().id;
    assert!(s.slide_notes(pdf, 0).is_err(), "a PDF has no slide notes");
}

#[test]
fn opens_a_presentation_as_slides() {
    let s = MobileSession::new();
    let info = s.open(deck_file("Quarterly results", "Deck.pptx"), None).unwrap();
    assert_eq!(info.kind, DocumentKind::Slides);
    assert_eq!(info.pages.len(), 1);
    assert!(info.pages[0].width > info.pages[0].height, "a slide is wide: {:?}", info.pages[0]);
    let page = s.render_page(info.id, 0, 0.5, None).unwrap();
    assert_eq!(page.rgba.len() as u32, page.width * page.height * 4);
    let tile = s.render_page(info.id, 0, 1.0, Some(TileRect { x: 10, y: 10, width: 40, height: 20 })).unwrap();
    assert_eq!((tile.width, tile.height), (40, 20));
    assert!(s.render_page(info.id, 1, 1.0, None).is_err());
    let hits = s.find_in_page(info.id, 0, "results".into(), false, false).unwrap();
    assert_eq!(hits.len(), 1);
    assert_eq!(s.text_of(info.id, hits[0].range).unwrap(), "results");
    assert_eq!(file_thumbnail(deck_file("Thumb", "T.pptx"), 100).unwrap().width, 100);
}

/// A workbook: `csv` read by GridCraft and written as `name` (.csv as it is, .xlsx by its writer).
fn book_file(csv: &str, name: &str) -> String {
    let path = scratch().join(name);
    let bytes = if name.ends_with(".csv") {
        csv.as_bytes().to_vec()
    } else {
        let (wb, _) = gridcraft_engine::io::open_bytes("t.csv", csv.as_bytes()).unwrap();
        gridcraft_engine::io::save_bytes(&wb, name).unwrap()
    };
    std::fs::write(&path, bytes).unwrap();
    path.to_string_lossy().into_owned()
}

#[test]
fn opens_a_workbook_and_serves_its_cells() {
    let s = MobileSession::new();
    for name in ["Prices.xlsx", "Prices.csv"] {
        let info = s.open(book_file("Fruit,Price\nApples,3\nPears,4.5\n", name), None).unwrap();
        assert_eq!(info.kind, DocumentKind::Sheets, "{name}");
        let sheets = s.sheets(info.id).unwrap();
        assert_eq!(sheets.len(), 1);
        assert_eq!((sheets[0].rows, sheets[0].cols), (3, 2));
        let cells = s.sheet_cells(info.id, 0, 0, 10, 0, 5).unwrap();
        let text = |r: u32, c: u32| cells.iter().find(|x| x.row == r && x.col == c).map(|x| x.text.clone());
        assert_eq!(text(1, 0).as_deref(), Some("Apples"));
        assert_eq!(text(2, 1).as_deref(), Some("4.5"));
        // General: numbers right, text left
        assert_eq!(cells.iter().find(|x| x.text == "3").map(|x| x.align.as_str()), Some("r"));
        assert_eq!(cells.iter().find(|x| x.text == "Pears").map(|x| x.align.as_str()), Some("l"));
        let axes = s.sheet_axes(info.id, 0, 0, 3, 0, 2).unwrap();
        assert!(axes.col_widths.iter().all(|w| *w > 20.0) && axes.row_heights.iter().all(|h| *h > 8.0), "{axes:?}");
        let hits = s.sheet_find(info.id, 0, "pear".into(), false, 10).unwrap();
        assert_eq!(hits.len(), 1);
        assert_eq!((hits[0].row0, hits[0].col0), (2, 0));
        assert!(s.sheet_cells(info.id, 0, 0, 1000, 0, 1000).is_err(), "a window too large is refused");
        assert!(s.render_page(info.id, 0, 0.5, None).is_ok());
    }
    let pdf = s.open(blank_pdf(1), None).unwrap();
    assert!(s.sheets(pdf.id).is_err());
}

#[test]
fn resized_sheet_headers_survive_save_and_reopen() {
    let session = MobileSession::new();
    let path = book_file("Name,Score\nAlice,9", "scores.xlsx");
    let id = session.open(path.clone(), None).unwrap().id;
    let original = session.sheet_axes(id, 0, 0, 2, 0, 2).unwrap();
    for (command, params) in [("home.columnWidth", json!({"cols": "A:A", "width": 144})), ("home.rowHeight", json!({"rows": "2:2", "height": 56}))] {
        let area = CellSpan { row0: 0, col0: 0, row1: 0, col1: 0 };
        session.sheet_command(id, 0, area, command.into(), params.to_string()).unwrap();
    }
    session.save_office(id, path.clone()).unwrap();
    let reopened = MobileSession::new();
    let id = reopened.open(path, None).unwrap().id;
    let axes = reopened.sheet_axes(id, 0, 0, 2, 0, 2).unwrap();
    assert!((axes.col_widths[0] - 108.0).abs() < 1.0);
    assert!((axes.row_heights[1] - 42.0).abs() < 0.1);
    assert_eq!(axes.col_widths[1], original.col_widths[1]);
    assert_eq!(axes.row_heights[0], original.row_heights[0]);
}

#[test]
fn develops_a_photo_and_saves_it() {
    let (w, h) = (64usize, 48usize);
    let img = lightcraft_raster::Rgba8 { width: w, height: h, data: vec![[90u8, 110, 130, 255]; w * h] };
    let png = lightcraft_codecs::encode_png(&lightcraft_codecs::EncodeImage::rgba8(&img), &lightcraft_codecs::EncodeMeta::default()).unwrap();
    let dir = scratch();
    let path = dir.join("photo.png").to_string_lossy().into_owned();
    std::fs::write(&path, png).unwrap();
    let e = PhotoEditor::new();
    let plain = e.render(path.clone(), String::new(), 32).unwrap();
    assert_eq!((plain.width, plain.height), (32, 24));
    let bright = e.render(path.clone(), r#"{"light":{"exposure":1.5}}"#.into(), 32).unwrap();
    let mean = |r: &RenderedImage| r.rgba.iter().step_by(4).map(|v| u32::from(*v)).sum::<u32>() / (r.width * r.height);
    assert!(mean(&bright) > mean(&plain) + 10, "{} vs {}", mean(&bright), mean(&plain));
    assert!(e.render(path.clone(), "{not json".into(), 32).is_err());
    let out = dir.join("out.jpg").to_string_lossy().into_owned();
    e.export_jpeg(path, r#"{"light":{"exposure":0.5}}"#.into(), out.clone(), 90).unwrap();
    assert!(std::fs::read(out).unwrap().starts_with(&[0xFF, 0xD8]));
}

#[test]
fn office_documents_export_to_pdf_and_their_own_formats() {
    let s = MobileSession::new();
    let dir = scratch();
    let cases = [
        (word_file("Exported words.", "W.docx"), vec!["pdf", "docx", "odt", "rtf", "html", "md", "txt"]),
        (deck_file("Exported slide", "S.pptx"), vec!["pdf", "pptx"]),
        (book_file("a,b\n1,2\n", "B.xlsx"), vec!["pdf", "xlsx", "csv"]),
    ];
    for (path, formats) in cases {
        let id = s.open(path.clone(), None).unwrap().id;
        assert_eq!(s.export_formats(id), formats, "{path}");
        for f in &formats {
            let out = dir.join(format!("out.{f}")).to_string_lossy().into_owned();
            s.export_office(id, f.to_string(), out.clone()).unwrap_or_else(|e| panic!("{path} as {f}: {e}"));
            let bytes = std::fs::read(&out).unwrap();
            assert!(!bytes.is_empty(), "{path} as {f}");
            if *f == "pdf" {
                assert!(bytes.starts_with(b"%PDF"), "{path} as pdf");
                // and it opens in the PDF engine
                assert!(!s.open(out.clone(), None).unwrap().pages.is_empty());
            }
        }
        assert!(s.export_office(id, "exe".into(), dir.join("x").to_string_lossy().into_owned()).is_err());
    }
}

#[test]
fn a_word_document_lists_its_headings_with_their_pages() {
    let s = MobileSession::new();
    let id = s
        .open(
            word_file(
                "Overview
Some body text here.
Details
More body text.",
                "Outline.docx",
            ),
            None,
        )
        .unwrap()
        .id;
    assert!(!s.document(id).unwrap().has_outline, "no headings yet");
    assert!(s.outline(id).unwrap().is_empty());
    s.word_command(id, "caret.docStart".into(), "{}".into()).unwrap();
    s.word_command(id, "para.heading1".into(), "{}".into()).unwrap();
    s.word_command(id, "caret.docEnd".into(), "{}".into()).unwrap();
    s.word_command(id, "caret.up".into(), "{}".into()).unwrap();
    s.word_command(id, "para.heading2".into(), "{}".into()).unwrap();
    let doc = s.document(id).unwrap();
    assert!(doc.has_outline);
    let heads = s.outline(id).unwrap();
    assert_eq!(heads.iter().map(|h| h.title.as_str()).collect::<Vec<_>>(), ["Overview", "Details"], "{heads:?}");
    assert_eq!((heads[0].level, heads[1].level), (0, 1), "Heading 2 nests under Heading 1");
    assert_eq!(heads[0].children, 1);
    assert_eq!(heads[0].page, Some(0));
}

#[test]
fn a_sheet_with_cyrillic_text_exports_to_a_pdf_that_shows_it() {
    // gridcraft's PDF writer is vendored with embedded faces: non-Latin text used to be a
    // non-embedded CID font that the viewer could not draw.
    let s = MobileSession::new();
    let path = book_file(
        "Привет,мир
Γειά,Hello
",
        "Cyr.xlsx",
    );
    let id = s.open(path, None).unwrap().id;
    let out = scratch().join("cyr.pdf").to_string_lossy().into_owned();
    s.export_office(id, "pdf".into(), out.clone()).unwrap();
    let raw = std::fs::read(&out).unwrap();
    let raw = String::from_utf8_lossy(&raw);
    assert!(raw.contains("/FontFile2") && !raw.contains("STSong-Light"), "Cyrillic is embedded");
    let pdf = s.open(out, None).unwrap().id;
    let text = s.page_plain_text(pdf, 0).unwrap();
    assert!(text.contains("Привет") && text.contains("Γειά") && text.contains("Hello"), "{text}");
}

#[test]
fn a_workbook_is_edited_recalculated_undone_and_saved() {
    let s = MobileSession::new();
    let path = book_file("Item,Price\nApples,3\nPears,4\n", "Edit.xlsx");
    let id = s.open(path.clone(), None).unwrap().id;
    let text = |r: u32, c: u32| s.sheet_cells(id, 0, 0, 10, 0, 5).unwrap().into_iter().find(|x| x.row == r && x.col == c).map(|x| x.text);
    s.sheet_set_cell(id, 0, 3, 1, "=SUM(B2:B3)".into()).unwrap();
    assert_eq!(text(3, 1).as_deref(), Some("7"));
    assert_eq!(s.sheet_input(id, 0, 3, 1).unwrap(), "=SUM(B2:B3)");
    // a changed input recalculates what depends on it
    s.sheet_set_cell(id, 0, 1, 1, "10".into()).unwrap();
    assert_eq!(text(3, 1).as_deref(), Some("14"));
    let b2 = CellSpan { row0: 1, col0: 1, row1: 1, col1: 1 };
    s.sheet_command(id, 0, b2, "home.bold".into(), String::new()).unwrap();
    assert!(s.sheet_cells(id, 0, 1, 1, 1, 1).unwrap()[0].bold);
    let info = s.document(id).unwrap();
    assert!(info.dirty && info.undo.is_some());
    s.sheet_command(id, 0, b2, "edit.undo".into(), String::new()).unwrap();
    assert!(!s.sheet_cells(id, 0, 1, 1, 1, 1).unwrap()[0].bold);
    s.save_office(id, path.clone()).unwrap();
    assert!(!s.document(id).unwrap().dirty);
    let again = s.open(path, None).unwrap().id;
    assert_eq!(s.sheet_input(again, 0, 3, 1).unwrap(), "=SUM(B2:B3)");
    assert!(s.sheet_command(id, 0, b2, "no.such.command".into(), String::new()).is_err());
}

/// A Word document whose paragraphs are all right-to-left and flush right, as an Arabic document
/// is (`<w:bidi/>`, `<w:jc w:val="right"/>`), so the layout under test is the document's own.
fn word_file_rtl(text: &str, name: &str) -> String {
    let mut doc = wordcraft_engine::doc::Document::from_text(text);
    for path in doc.para_paths(wordcraft_engine::doc::StoryRef::Body).iter() {
        let p = doc.para_mut(wordcraft_engine::doc::StoryRef::Body, path).unwrap();
        p.props.bidi = Some(true);
        p.props.align = Some(wordcraft_engine::doc::props::Align::Right);
    }
    let bytes = wordcraft_engine::io::save_bytes("doc.docx", &doc).unwrap();
    let path = scratch().join(name);
    std::fs::write(&path, bytes).unwrap();
    path.to_string_lossy().into_owned()
}

/// The paragraph around `text`, and its box, before anything is typed.
fn paragraph_holding(s: &MobileSession, id: u64, text: &str) -> WordParagraph {
    let hit = s.find_in_page(id, 0, text.into(), false, false).unwrap();
    let r = &hit[0].rects;
    s.word_paragraph_at(id, 0, r[0] + 1.0, (r[1] + r[3]) / 2.0).unwrap().unwrap()
}

fn lines_of(s: &MobileSession, id: u64) -> Vec<String> {
    s.page_plain_text(id, 0).unwrap().lines().map(|l| l.trim().to_string()).filter(|l| !l.is_empty()).collect()
}

/// A tap on a word puts the caret at the character nearest that x: the first character inside the
/// word's left edge, and the boundary after it inside its right edge, on a left-to-right line, a
/// right-to-left one and one mixing Arabic with Latin words and digits.
#[test]
fn a_tap_puts_the_caret_at_the_nearest_character() {
    let s = MobileSession::new();
    let id = s.open(word_file("Alpha beta gamma\nDelta epsilon zeta", "Taps.docx"), None).unwrap().id;
    for (word, first, after) in [("Alpha", 0u32, 5u32), ("gamma", 11, 16)] {
        let hit = s.find_in_page(id, 0, word.into(), false, false).unwrap();
        let r = &hit[0].rects;
        let y = (r[1] + r[3]) / 2.0;
        let at_left = s.word_paragraph_at(id, 0, r[0] + 0.5, y).unwrap().unwrap().offset;
        let at_right = s.word_paragraph_at(id, 0, r[2] - 0.5, y).unwrap().unwrap().offset;
        assert_eq!(at_left, first, "the left edge of {word}");
        assert_eq!(at_right, after, "the right edge of {word}");
    }
}

/// The same on a right-to-left line: the visual left edge of a word is the end of the word in the
/// text, so the offsets come out the other way round and must still be the nearest character.
#[test]
fn a_tap_on_an_rtl_line_follows_the_visual_order() {
    let s = MobileSession::new();
    let path = word_file_rtl("First paragraph here\nSecond paragraph here", "TapsRtl.docx");
    let id = s.open(path, None).unwrap().id;
    let hit = s.find_in_page(id, 0, "Second".into(), false, false).unwrap();
    let r = &hit[0].rects;
    let y = (r[1] + r[3]) / 2.0;
    let at_left = s.word_paragraph_at(id, 0, r[0] + 0.5, y).unwrap().unwrap().offset;
    let at_right = s.word_paragraph_at(id, 0, r[2] - 0.5, y).unwrap().unwrap().offset;
    // Latin words keep their own left-to-right order inside a right-to-left paragraph, only the
    // line as a whole is flush right: the word's left edge is its start and its right edge is its end
    assert_eq!(at_left, 0, "the left edge is the start of the word");
    assert_eq!(at_right, 6, "the right edge is the end of it");
}

/// A tap in a mixed line lands where it was put, not at the line's start: the offset has to be a
/// character count through Arabic, Latin words and digits alike.
#[test]
fn a_tap_on_a_mixed_line_lands_where_it_was_put() {
    let s = MobileSession::new();
    let path = word_file_rtl("سعر 2026 دولار\nصفحة أخرى", "TapsMixed.docx");
    let id = s.open(path, None).unwrap().id;
    let hit = s.find_in_page(id, 0, "2026".into(), false, false).unwrap();
    let r = &hit[0].rects;
    let y = (r[1] + r[3]) / 2.0;
    let mid = s.word_paragraph_at(id, 0, (r[0] + r[2]) / 2.0, y).unwrap().unwrap().offset;
    let para = s.word_paragraph_at(id, 0, r[0] + 0.5, y).unwrap().unwrap();
    assert!(mid > 0 && (mid as usize) < para.text.chars().count() + 1, "a tap in the digits is inside the paragraph: {mid} of {para:?}");
}

/// A tap in an Arabic word lands inside that word: the offset the app is given counts characters,
/// not the bytes WordCraft keeps them in (two bytes a letter in Arabic), so a tap in the middle of a line
/// does not come back about twice as far along it, where the text would then be typed.
#[test]
fn a_tap_inside_an_arabic_word_lands_inside_it() {
    let s = MobileSession::new();
    let path = word_file_rtl("سعر 2026 دولار للجرام\nصفحة أخرى", "TapArabic.docx");
    let id = s.open(path, None).unwrap().id;
    let para = tap_at_char(&s, id, 0);
    assert_eq!(para.text, "سعر 2026 دولار للجرام");
    for word in ["سعر", "دولار", "للجرام"] {
        let from = para.text.find(word).unwrap();
        let first = para.text.get(..from).map_or(0, |t| t.chars().count());
        let last = first + word.chars().count();
        for k in first..=last {
            let tap = tap_at_char(&s, id, k as u32);
            let got = tap.offset as usize;
            assert!((first..=last).contains(&got), "a tap at character {k} of {word} ({first}..={last}) gave {got}");
            assert_eq!(tap.text, para.text, "the paragraph the tap opened");
        }
    }
    // and the end of the line, which a right-to-left paragraph draws at its left edge
    let len = para.text.chars().count();
    assert_eq!(tap_at_char(&s, id, len as u32).offset as usize, len);
}

/// A tap between two words, and a tap at the end of a line, put the caret exactly there: not a
/// character before it or after it.
#[test]
fn a_tap_between_two_words_and_at_a_line_end_lands_exactly_there() {
    let s = MobileSession::new();
    let id = s.open(word_file("Alpha beta gamma\nDelta epsilon zeta", "Boundaries.docx"), None).unwrap().id;
    let para = tap_at_char(&s, id, 0);
    assert_eq!(para.text, "Alpha beta gamma");
    // the space between "Alpha" and "beta", and the one before "gamma"
    for at in [5u32, 10] {
        assert_eq!(tap_at_char(&s, id, at).offset, at, "a tap between two words");
    }
    // the end of the line
    let len = para.text.chars().count() as u32;
    assert_eq!(tap_at_char(&s, id, len).offset, len, "a tap at the end of the line");
}

/// Typing after a tap in an Arabic paragraph goes in at the character that was tapped: the offset
/// the app is given is the one it hands back with the text it types, in the same units.
#[test]
fn typing_after_a_tap_in_an_arabic_paragraph_goes_in_where_it_was_tapped() {
    let s = MobileSession::new();
    let path = word_file_rtl("سعر 2026 دولار للجرام\nصفحة أخرى", "TypedArabic.docx");
    let id = s.open(path, None).unwrap().id;
    let para = tap_at_char(&s, id, 0);
    // a tap two characters into "دولار"
    let word = para.text.find("دولار").unwrap();
    let at = para.text.get(..word).map_or(0, |t| t.chars().count()) + 2;
    let tap = tap_at_char(&s, id, at as u32);
    let off = tap.offset as usize;
    assert!((at..=at + 3).contains(&off), "the tap landed inside the word it was put in: {off} for {at}");
    // what the app does with it: the paragraph's text with the typed letter at that offset
    let mut chars: Vec<char> = para.text.chars().collect();
    chars.insert(off, 'X');
    let typed: String = chars.into_iter().collect();
    s.word_replace_paragraph(id, typed.clone()).unwrap();
    s.word_set_caret_offset(id, (off + 1) as u32).unwrap();
    // the DOCUMENT's own text, read back from a saved file: the page's text layer is a different
    // thing, it puts word spaces back from the gaps between glyphs, and in a line mixing a
    // right-to-left run with a Latin number a space can come back one run over without anything
    // being wrong with the text itself
    let saved = scratch().join("TypedArabic-saved.docx");
    s.save_office(id, saved.to_string_lossy().into_owned()).unwrap();
    let bytes = std::fs::read(&saved).unwrap();
    let region = wordcraft_engine::Region::from_locale_vars(|_| None, || None);
    let (doc, _) = wordcraft_engine::io::open_bytes_in("TypedArabic-saved.docx", &bytes, None, &region).unwrap();
    let para_text = doc.para_at(&wordcraft_engine::doc::Pos::body(0, 0)).map(|p| p.plain_text()).unwrap_or_default();
    assert_eq!(para_text, typed, "the letter went in at {off}, in the document itself");
    assert_eq!(s.word_caret_offset(id) as usize, off + 1, "the caret follows the typed letter");
}

/// The caret the document draws at character `at` of its FIRST paragraph: the page, and the point
/// a tap has to be put at to mean that character. The caret goes back to the document's start
/// first, because the offset is counted inside whatever paragraph the selection is already in, so
/// one tap that opens another paragraph would make every later measurement in this test wrong.
fn caret_at_char(s: &MobileSession, id: u64, at: u32) -> WordCaret {
    s.word_command(id, "caret.docStart".into(), "{}".into()).unwrap();
    s.word_set_caret_offset(id, at).unwrap();
    s.word_caret(id).unwrap()
}

/// A tap at the point the document draws character `at`'s caret at, as the app sends it: the page
/// point, through [`MobileSession::word_paragraph_at`].
fn tap_at_char(s: &MobileSession, id: u64, at: u32) -> WordParagraph {
    let c = caret_at_char(s, id, at);
    s.word_paragraph_at(id, c.page, c.x, c.top + c.height / 2.0).unwrap().unwrap()
}

/// Prints the tap table of an Arabic paragraph: for every character, the caret the layout draws and
/// what a tap at that very point opens. For a look while the caret mapping is being fixed, not a check.
#[test]
#[ignore = "prints the tap table of an Arabic paragraph, for a look"]
fn dump_arabic_taps() {
    let s = MobileSession::new();
    let path = word_file_rtl("سعر 2026 دولار للجرام\nصفحة أخرى", "TapDump.docx");
    let id = s.open(path, None).unwrap().id;
    let para = tap_at_char(&s, id, 0);
    eprintln!("first paragraph {:?} box {:?}", para.text, (para.x0, para.y0, para.x1, para.y1));
    let len = para.text.chars().count() as u32;
    for k in 0..=len {
        let c = caret_at_char(&s, id, k);
        let tap = s.word_paragraph_at(id, c.page, c.x, c.top + c.height / 2.0).unwrap();
        match tap {
            Some(t) => eprintln!(
                "char {k:2}: caret x {:7.2} top {:6.2} h {:5.2} -> {:?} off {} box {:?}",
                c.x,
                c.top,
                c.height,
                t.text,
                t.offset,
                (t.x0, t.y0, t.x1, t.y1)
            ),
            None => eprintln!("char {k:2}: caret x {:7.2} top {:6.2} h {:5.2} -> no paragraph", c.x, c.top, c.height),
        }
    }
}

/// Typing into an English paragraph through the engine: the paragraph keeps the page's left margin
/// and its own line height, and it stays one paragraph.
#[test]
fn typing_into_an_ltr_paragraph_keeps_its_margin_and_line_height() {
    let s = MobileSession::new();
    let id = s.open(word_file("Alpha line\nBeta line here\nGamma line", "Ltr.docx"), None).unwrap().id;
    let before = paragraph_holding(&s, id, "Beta");
    s.word_replace_paragraph(id, "Beta line here and more".into()).unwrap();
    let lines = lines_of(&s, id);
    assert_eq!(lines.len(), 3, "three paragraphs, not two: {lines:?}");
    assert!(lines[1].starts_with("Beta line here and more"), "{lines:?}");
    let after = s.word_paragraph_at(id, 0, before.x0 + 1.0, (before.y0 + before.y1) / 2.0).unwrap().unwrap();
    assert!((after.x0 - before.x0).abs() < 1.5, "the left margin moved: {} -> {}", before.x0, after.x0);

    // typing where he taps: the offset the tap landed on, the text spliced there, the caret after it
    let para = paragraph_holding(&s, id, "Gamma");
    // two characters in, as a tap in the middle of the word leaves it
    s.word_set_caret_offset(id, 2).unwrap();
    let mut chars: Vec<char> = para.text.chars().collect();
    chars.insert(2, 'Z');
    let typed: String = chars.into_iter().collect();
    s.word_replace_paragraph(id, typed.clone()).unwrap();
    s.word_set_caret_offset(id, 3).unwrap();
    let lines = lines_of(&s, id);
    assert_eq!(lines[2], typed, "the character went in where the caret was, not at the end: {lines:?}");
    assert_eq!(s.word_caret_offset(id), 3, "the caret follows the typed character");
    let line_h = before.y1 - before.y0;
    assert!(line_h > 0.0 && (after.y1 - after.y0) >= line_h - 0.5, "the line box shrank: {before:?} -> {after:?}");
}

/// The same in an Arabic, right-to-left, flush-right document: the right margin holds.
#[test]
fn typing_into_an_rtl_paragraph_keeps_its_right_margin() {
    let s = MobileSession::new();
    let path = word_file_rtl("First paragraph here\nSecond paragraph here\nThird paragraph here", "Rtl.docx");
    let id = s.open(path, None).unwrap().id;
    let before = paragraph_holding(&s, id, "Second");
    s.word_replace_paragraph(id, "Second paragraph here and a longer tail".into()).unwrap();
    let lines = lines_of(&s, id);
    assert_eq!(lines.len(), 3, "three paragraphs, not two: {lines:?}");
    assert!(lines[1].starts_with("Second paragraph here and a longer tail"), "{lines:?}");
    let after = s.word_paragraph_at(id, 0, before.x0 + 1.0, (before.y0 + before.y1) / 2.0).unwrap().unwrap();
    assert!((after.x1 - before.x1).abs() < 1.5, "the right margin moved: {} -> {}", before.x1, after.x1);
}

/// A right-to-left paragraph holding Latin words and digits: it keeps its margin and stays one
/// paragraph when it is typed into.
#[test]
fn typing_into_a_mixed_paragraph_keeps_its_margin() {
    let s = MobileSession::new();
    let path = word_file_rtl("صفحة أولى\nسعر 2026 دولار\nصفحة أخيرة", "Mixed.docx");
    let id = s.open(path, None).unwrap().id;
    let before = paragraph_holding(&s, id, "2026");
    s.word_replace_paragraph(id, "سعر 2026 دولار و 2027 أيضا".into()).unwrap();
    let lines = lines_of(&s, id);
    assert_eq!(lines.len(), 3, "three paragraphs, not two: {lines:?}");
    assert!(lines[1].contains("2027"), "{lines:?}");
    let after = s.word_paragraph_at(id, 0, before.x0 + 1.0, (before.y0 + before.y1) / 2.0).unwrap().unwrap();
    assert!((after.x1 - before.x1).abs() < 1.5, "the right margin moved: {} -> {}", before.x1, after.x1);
}

#[test]
fn a_word_document_is_typed_in_formatted_undone_and_saved() {
    let s = MobileSession::new();
    let path = word_file("Hello world", "Typing.docx");
    let id = s.open(path.clone(), None).unwrap().id;
    let before = s.document(id).unwrap().generation;
    // a tap at the end of the line puts the caret there; typing goes in where it is
    let hits = s.find_in_page(id, 0, "world".into(), false, false).unwrap();
    let r = &hits[0].rects;
    s.word_command(id, "caret.set".into(), format!(r#"{{"page":0,"x":{},"y":{}}}"#, r[2] + 1.0, (r[1] + r[3]) / 2.0)).unwrap();
    let caret = s.word_caret(id).unwrap();
    assert_eq!(caret.page, 0);
    assert!(caret.height > 4.0 && caret.selection.is_empty());
    s.word_command(id, "text.insert".into(), r#"{"text":", again"}"#.into()).unwrap();
    assert_eq!(s.page_plain_text(id, 0).unwrap().trim(), "Hello world, again");
    let info = s.document(id).unwrap();
    assert!(info.dirty && info.undo.is_some() && info.generation != before);
    // select all and make it bold: the selection has rectangles
    s.word_command(id, "select.all".into(), String::new()).unwrap();
    assert!(!s.word_caret(id).unwrap().selection.is_empty());
    s.word_command(id, "format.bold".into(), String::new()).unwrap();
    s.word_command(id, "edit.undo".into(), String::new()).unwrap();
    s.word_command(id, "edit.undo".into(), String::new()).unwrap();
    assert_eq!(s.page_plain_text(id, 0).unwrap().trim(), "Hello world");
    s.word_command(id, "edit.redo".into(), String::new()).unwrap();
    s.save_office(id, path.clone()).unwrap();
    assert!(!s.document(id).unwrap().dirty);
    let again = s.open(path, None).unwrap().id;
    assert_eq!(s.page_plain_text(again, 0).unwrap().trim(), "Hello world, again");
    assert!(s.word_command(id, "no.such.command".into(), String::new()).is_err());
}

#[test]
fn a_powerpoint_97_2003_file_opens_with_its_slides_text() {
    let s = MobileSession::new();
    let path = scratch().join("Old.ppt");
    std::fs::write(&path, crate::ppt::tests::sample_ppt()).unwrap();
    let info = s.open(path.to_string_lossy().into_owned(), None).unwrap();
    assert_eq!(info.kind, DocumentKind::Slides);
    assert_eq!(info.pages.len(), 2);
    assert_eq!(s.find_in_page(info.id, 1, "new markets".into(), false, false).unwrap().len(), 1);
    assert!(s.render_page(info.id, 0, 0.5, None).is_ok());
}

#[test]
fn a_word_paragraph_is_edited_in_place() {
    let s = MobileSession::new();
    let id = s.open(word_file("First line here\nSecond line", "Para.docx"), None).unwrap().id;
    let hit = s.find_in_page(id, 0, "First".into(), false, false).unwrap().remove(0);
    let p = s.word_paragraph_at(id, 0, hit.rects[0] + 2.0, (hit.rects[1] + hit.rects[3]) / 2.0).unwrap().unwrap();
    assert_eq!(p.text, "First line here");
    assert!(p.x1 > p.x0 && p.y1 > p.y0);
    s.word_command(id, "text.insert".into(), r#"{"text":"A new first line"}"#.into()).unwrap();
    let text = s.page_plain_text(id, 0).unwrap();
    assert!(text.contains("A new first line") && text.contains("Second line") && !text.contains("First line here"), "{text}");
}

#[test]
#[ignore = "prints what the workbook in ARTEFACT_SAMPLE holds, for a look"]
fn dump_sheet_sample() {
    let Ok(path) = std::env::var("ARTEFACT_SAMPLE") else { return };
    let bytes = std::fs::read(&path).unwrap();
    let (wb, warnings) = gridcraft_engine::io::open_bytes_with_password(&path, &bytes, None).unwrap();
    eprintln!("warnings {warnings:?}");
    for (i, s) in wb.sheets.iter().enumerate() {
        eprintln!(
            "sheet {i} {:?} used {:?} merges {} cf {} tables {} charts {} images {} shapes {} gridlines {} freeze {:?} zoom {} cols {} rows {}",
            s.name,
            s.used_range().map(|r| r.a1()),
            s.merges.len(),
            s.cond_formats.len(),
            s.tables.len(),
            s.charts.len(),
            s.images.len(),
            s.shapes.len(),
            s.show_gridlines,
            s.freeze,
            s.zoom,
            s.cols.len(),
            s.rows.len()
        );
        let Some(used) = s.used_range() else { continue };
        let mut fills = std::collections::BTreeMap::new();
        let mut borders = std::collections::BTreeMap::new();
        let mut fonts = std::collections::BTreeMap::new();
        let mut aligns = std::collections::BTreeMap::new();
        for row in 0..=used.end.row {
            for col in 0..=used.end.col {
                let st = wb.styles.get(s.style_id(gridcraft_engine::core::CellRef::new(row, col)));
                *fills
                    .entry(format!("{:?} {:?} {:?}", st.fill.pattern, st.fill.fg.resolve(&wb.theme), st.fill.bg.resolve(&wb.theme)))
                    .or_insert(0) += 1;
                for b in [&st.borders.left, &st.borders.top, &st.borders.right, &st.borders.bottom, &st.borders.diag_down, &st.borders.diag_up] {
                    *borders.entry(format!("{:?} {:?}", b.style, b.color)).or_insert(0) += 1;
                }
                *fonts
                    .entry(format!("{} {} b{} i{} {:?} {:?}", st.font.name, st.font.size, st.font.bold, st.font.italic, st.font.color, st.font.vert))
                    .or_insert(0) += 1;
                *aligns.entry(format!("{:?}", st.align)).or_insert(0) += 1;
            }
        }
        eprintln!("fills {fills:#?}\nborders {borders:#?}\nfonts {fonts:#?}\naligns {aligns:#?}");
    }
}

#[test]
fn a_deck_font_missing_on_a_phone_gets_a_stand_in_of_its_kind() {
    // a database that sees no installed fonts, as on a phone, given the faces Artefact bundles
    let db = deckcraft_fonts::FontDb::with_font_dirs(Vec::new());
    db.set_system_fallback(false);
    for bytes in wordcraft_fonts::bundled() {
        db.add_font(bytes.to_vec());
    }
    assert_eq!(db.document_face("Calibri", "Regular").family, "Source Sans 3");
    assert_eq!(db.document_face("Times New Roman", "Bold").family, "Source Serif 4");
    assert_eq!(db.document_face("Arial", "Regular").family, "Inter");
    assert_eq!(db.document_face("Consolas", "Regular").family, "JetBrains Mono");
    // a family nobody has heard of is drawn as Office draws it: in its default sans
    assert_eq!(db.document_face("Some Unknown Face", "Regular").family, "Source Sans 3");
    assert_ne!(db.document_face("Georgia", "Italic").family, deckcraft_fonts::LAST_RESORT_FAMILY);
}

#[test]
fn a_password_protected_presentation_asks_for_its_password() {
    let plain = std::fs::read(deck_file("Locked away", "Plain.pptx")).unwrap();
    let locked = gridcraft_xlsx::testing::encrypt_workbook(&plain, "s3cret");
    let path = scratch().join("Locked.pptx");
    std::fs::write(&path, locked).unwrap();
    let path = path.to_string_lossy().into_owned();
    let s = MobileSession::new();
    assert!(matches!(s.open(path.clone(), None), Err(MobileError::NeedsPassword)));
    assert!(matches!(s.open(path.clone(), Some("wrong".into())), Err(MobileError::WrongPassword)));
    let info = s.open(path, Some("s3cret".into())).unwrap();
    assert_eq!(info.kind, DocumentKind::Slides);
    assert!(info.encrypted);
    assert_eq!(s.find_in_page(info.id, 0, "locked".into(), false, false).unwrap().len(), 1);
}

#[test]
fn the_photo_editors_tools_are_settings_lightcraft_reads() {
    // the names the app writes for its Straighten, Whites, Blacks, Clarity, Sharpen and Vignette tools (snake case, as its settings are)
    let json = r#"{"geometry":{"rotate":4.5},"light":{"whites":20,"blacks":-10},"effects":{"clarity":30},"detail":{"sharpen_amount":60},"vignette":{"amount":-40}}"#;
    let s: lightcraft_develop::DevelopSettings = serde_json::from_str(json).unwrap();
    assert_eq!(s.geometry.rotate, 4.5);
    assert_eq!((s.light.whites, s.light.blacks), (20.0, -10.0));
    assert_eq!(s.effects.clarity, 30.0);
    assert_eq!(s.detail.sharpen_amount, 60.0);
    assert_eq!(s.vignette.amount, -40.0);
    // Crop: a box of the picture, as fractions of it
    let crop: lightcraft_develop::DevelopSettings =
        serde_json::from_str(r#"{"crop":{"geometry":{"rect":{"x0":0.125,"y0":0.0,"x1":0.875,"y1":1.0},"angle":0.0}}}"#).unwrap();
    assert_eq!((crop.crop.geometry.rect.x0, crop.crop.geometry.rect.x1), (0.125, 0.875));
}

/// A link in each kind of document the viewer opens, found where it is drawn.
#[test]
fn links_are_found_in_every_kind_of_document() {
    let s = MobileSession::new();
    let uri_of = |links: &[LinkInfo]| links.iter().filter_map(|l| l.uri.clone()).collect::<Vec<_>>();

    // Markdown, read by the Word engine
    let md = scratch().join("Links.md");
    std::fs::write(&md, "# Title\n\nSee [the site](https://example.com/md) and [mail](mailto:a@example.com).\n").unwrap();
    let info = s.open(md.to_string_lossy().into_owned(), None).unwrap();
    let found = uri_of(&s.links(info.id, 0).unwrap());
    assert!(found.contains(&"https://example.com/md".to_string()), "md: {found:?}");
    assert!(found.contains(&"mailto:a@example.com".to_string()), "md: {found:?}");

    // the same as a .docx (written by the Word engine)
    let docx = scratch().join("Links.docx");
    s.export_office(info.id, "docx".into(), docx.to_string_lossy().into_owned()).unwrap();
    let d = s.open(docx.to_string_lossy().into_owned(), None).unwrap();
    assert!(uri_of(&s.links(d.id, 0).unwrap()).contains(&"https://example.com/md".to_string()), "docx");

    // a presentation: a web link on text, and a shape that goes to the next slide
    let link = |action| deckcraft_model::text::Hyperlink {
        action,
        tooltip: String::new(),
        highlight_click: false,
        sound: None,
        stop_sound: false,
        zoom_return: None,
    };
    let mut p = deckcraft_model::defaults::new_presentation(None);
    let layout = p.slides[0].layout;
    let second = deckcraft_model::defaults::new_slide(&mut p, layout).unwrap();
    p.slides.push(std::sync::Arc::new(second));
    {
        let slide = std::sync::Arc::make_mut(p.slides.first_mut().unwrap());
        let shape = slide.shapes.iter_mut().find(|s| s.ph.is_some()).unwrap();
        let mut body = deckcraft_model::text::TextBody::from_text("Open the site");
        body.paragraphs[0].runs[0].props.link = Some(link(deckcraft_model::text::Action::Url { url: "https://example.com/deck".into() }));
        shape.text = Some(body);
        let other = slide.shapes.iter_mut().filter(|s| s.ph.is_some()).nth(1).unwrap();
        other.text = Some(deckcraft_model::text::TextBody::from_text("Next"));
        other.click = Some(link(deckcraft_model::text::Action::NextSlide));
    }
    let pptx = scratch().join("Links.pptx");
    std::fs::write(&pptx, deckcraft_pptx::export(&p).unwrap()).unwrap();
    let deck = s.open(pptx.to_string_lossy().into_owned(), None).unwrap();
    let links = s.links(deck.id, 0).unwrap();
    assert!(uri_of(&links).contains(&"https://example.com/deck".to_string()), "pptx: {links:?}");
    assert!(links.iter().any(|l| l.page == Some(1)), "pptx jump: {links:?}");

    // a workbook: a cell's hyperlink comes with the cell
    let (mut wb, _) = gridcraft_engine::io::open_bytes("t.csv", b"Site,Sheet\nhere,there\n").unwrap();
    std::sync::Arc::make_mut(&mut wb.sheets[0]).hyperlinks.insert(
        gridcraft_engine::core::CellRef::new(1, 0),
        gridcraft_engine::model::Hyperlink { target: "https://example.com/sheet".into(), tooltip: None, external: true },
    );
    let xlsx = scratch().join("Links.xlsx");
    std::fs::write(&xlsx, gridcraft_engine::io::save_bytes(&wb, "Links.xlsx").unwrap()).unwrap();
    let book = s.open(xlsx.to_string_lossy().into_owned(), None).unwrap();
    let cells = s.sheet_cells(book.id, 0, 0, 5, 0, 5).unwrap();
    let cell = cells.iter().find(|c| c.row == 1 && c.col == 0).unwrap();
    assert_eq!(cell.link.as_deref(), Some("https://example.com/sheet"));
}

/// Charts and pictures come with a workbook: an .xlsx's from GridCraft, an .xls's (which GridCraft
/// leaves out) from Artefact's own reader. Both files hold a column, a pie and a line chart of the
/// same cells, and one picture (made with LibreOffice from the .xlsx).
#[test]
fn charts_and_pictures_of_xlsx_and_xls_are_shown() {
    let s = MobileSession::new();
    for name in ["charts.xlsx", "charts.xls"] {
        let path = std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("tests/data").join(name);
        let book = s.open(path.to_string_lossy().into_owned(), None).unwrap();
        let charts = s.sheet_charts(book.id, 0).unwrap();
        assert_eq!(charts.len(), 3, "{name}: charts");
        for c in &charts {
            assert!(c.width > 50.0 && c.height > 50.0, "{name}: {} x {}", c.width, c.height);
            // a chart with words on it (its title, the months) and bars, wedges or lines
            assert!(c.prims.contains("\"Text\""), "{name}: no text");
            assert!(c.prims.contains("\"Rect\"") || c.prims.contains("\"Wedge\"") || c.prims.contains("\"Line\""), "{name}: nothing drawn");
        }
        assert!(charts.iter().any(|c| c.prims.contains("Jan")), "{name}: categories");
        assert!(charts.iter().any(|c| c.prims.contains("\"Wedge\"")), "{name}: the pie");
        let pictures = s.sheet_pictures(book.id, 0).unwrap();
        assert_eq!(pictures.len(), 1, "{name}: pictures");
        assert!(
            pictures[0].data.starts_with(&[0x89, b'P', b'N', b'G'])
                || pictures[0].data.starts_with(&[0xFF, 0xD8])
                || pictures[0].data.starts_with(b"BM"),
            "{name}: picture bytes"
        );
    }
}

/// An untouched picture comes out of the photo editor as it went in (no edit, no change of colour).
#[test]
fn an_untouched_picture_keeps_its_colours() {
    let w = 64u32;
    let h = 32u32;
    let mut px = Vec::with_capacity((w * h * 3) as usize);
    for y in 0..h {
        for x in 0..w {
            let c: [u8; 3] = if y < h / 2 {
                if x < w / 2 { [255, 194, 26] } else { [18, 24, 38] }
            } else if x < w / 2 {
                [10, 132, 255]
            } else {
                [128, 128, 128]
            };
            px.extend_from_slice(&c);
        }
    }
    let png = scratch().join("colours.png");
    image_png(&png, w, h, &px);
    let e = crate::photo::PhotoEditor::new();
    let out = e.render(png.to_string_lossy().into_owned(), String::new(), 64).unwrap();
    let at = |x: u32, y: u32| {
        let i = ((y * out.width + x) * 4) as usize;
        [out.rgba[i], out.rgba[i + 1], out.rgba[i + 2]]
    };
    for (x, y, want) in [(8, 4, [255u8, 194, 26]), (40, 4, [18, 24, 38]), (8, 24, [10, 132, 255]), (40, 24, [128, 128, 128])] {
        let got = at(x * out.width / w, y * out.height / h);
        let off = got.iter().zip(want).map(|(a, b)| (i32::from(*a) - i32::from(b)).abs()).max().unwrap();
        assert!(off <= 4, "{want:?} came out as {got:?}");
    }
}

fn image_png(path: &std::path::Path, w: u32, h: u32, rgb: &[u8]) {
    let mut data = Vec::new();
    {
        let mut enc = png::Encoder::new(&mut data, w, h);
        enc.set_color(png::ColorType::Rgb);
        enc.set_depth(png::BitDepth::Eight);
        enc.write_header().unwrap().write_image_data(rgb).unwrap();
    }
    std::fs::write(path, data).unwrap();
}

/// A selection's summary counts its filled cells and adds up its numbers, the way a spreadsheet's
/// status bar does; a whole column reads only the rows in use.
#[test]
fn a_selection_is_summed_and_counted() {
    let s = MobileSession::new();
    let csv = scratch().join("Stats.csv");
    std::fs::write(
        &csv,
        "Item,Price
Tea,3.5
Cake,4
Note,
Jam,2.5
",
    )
    .unwrap();
    let book = s.open(csv.to_string_lossy().into_owned(), None).unwrap();
    let col = s.sheet_stats(book.id, 0, CellSpan { row0: 0, col0: 1, row1: 1_048_575, col1: 1 }).unwrap();
    assert_eq!((col.filled, col.numbers), (4, 3));
    assert!((col.sum - 10.0).abs() < 1e-9 && col.min == 2.5 && col.max == 4.0, "{col:?}");
    let both = s.sheet_stats(book.id, 0, CellSpan { row0: 1, col0: 0, row1: 4, col1: 1 }).unwrap();
    assert_eq!((both.filled, both.numbers), (7, 3));
}

#[test]
fn export_highlights_from_external_and_artefact_markup() {
    // PyMuPDF wrote the multi-line highlight and rotated-page underline.
    // Evince then highlighted “Another selected phrase” and saved the file.
    let s = MobileSession::new();
    let source = concat!(env!("CARGO_MANIFEST_DIR"), "/tests/data/highlights-evince.pdf");
    let doc = s.open(source.into(), None).unwrap().id;
    let verify = |id, added| {
        for markdown in [false, true] {
            for notes in [false, true] {
                let heading = if markdown { "## " } else { "" };
                let mut expected = format!("{heading}Page 1\n- Memory improves after sleep.\n");
                if notes {
                    expected.push_str("  - Note: exam #1\n");
                }
                expected.push_str("- Another selected phrase\n");
                if added {
                    expected.push_str("- Another\n");
                    if notes {
                        expected.push_str("  - Note: Artefact note\n");
                    }
                }
                expected.push_str(&format!("\n{heading}Page 2\n- selected phrase\n"));
                assert_eq!(s.export_highlights(id, markdown, notes).unwrap(), expected);
            }
        }
    };
    verify(doc, false);
    // Use the selection rectangles just as AppViewModel.addMarkup does.
    let hit = s.find_in_page(doc, 0, "Another".into(), true, true).unwrap().remove(0);
    let quads: Vec<_> = hit.rects.as_chunks::<4>().0.iter().map(|&[l, t, r, b]| [l, t, r, t, l, b, r, b]).collect();
    s.execute("comment_add".into(), json!({"doc":doc,"page":1,"type":"underline","quads":quads,"contents":"Artefact note"}).to_string()).unwrap();
    let path = scratch().join("annotated.pdf");
    s.execute("doc_save".into(), json!({"doc":doc,"path":path}).to_string()).unwrap();
    let reopened = s.open(path.to_string_lossy().into_owned(), None).unwrap().id;
    verify(reopened, true);
}

#[test]
fn export_highlights_respects_copy_permissions_and_empty_documents() {
    let s = MobileSession::new();
    let doc = s.open(blank_pdf(1), None).unwrap().id;
    assert!(s.export_highlights(doc, true, true).unwrap().is_empty());
    s.execute("doc_protect".into(), json!({"doc":doc,"permissions_password":"owner","copy":false}).to_string()).unwrap();
    let path = scratch().join("restricted.pdf");
    s.execute("doc_save".into(), json!({"doc":doc,"path":path}).to_string()).unwrap();
    let restricted = s.open(path.to_string_lossy().into_owned(), None).unwrap().id;
    assert!(s.export_highlights(restricted, false, false).is_err());
}

/// A right-to-left paragraph set flush right stays flush right on every line, its short last line
/// and its heading included. The lines were mirrored to the paragraph's right edge after alignment
/// had shifted them, which put every short line at the left margin.
///
/// The text is Latin: what mirrors a line is the paragraph's direction (`<w:bidi/>`), not the
/// script, and a Latin face is always there to draw it (the bundled Source Sans 3), so the test
/// measures the same lines on a runner with no Arabic font.
#[test]
fn a_right_to_left_paragraph_set_flush_right_keeps_every_line_flush_right() {
    let mut doc = wordcraft_engine::doc::Document::from_text(
        "A heading of its own\n\
         This paragraph is set right to left and flush right, so it wraps over more than one line \
         and its last line is short, which is the line that used to fall to the left margin.\n\
         Short one.",
    );
    // The document the app opened: <w:bidi/> and <w:jc w:val="right"/> on every paragraph.
    for path in doc.para_paths(wordcraft_engine::doc::StoryRef::Body).iter() {
        let p = doc.para_mut(wordcraft_engine::doc::StoryRef::Body, path).unwrap();
        p.props.bidi = Some(true);
        p.props.align = Some(wordcraft_engine::doc::props::Align::Right);
    }
    let bytes = wordcraft_engine::io::save_bytes("rtl.docx", &doc).unwrap();
    let path = scratch().join("rtl-right.docx");
    std::fs::write(&path, bytes).unwrap();
    let s = MobileSession::new();
    let d = s.open(path.to_string_lossy().into_owned(), None).unwrap();
    let img = s.render_page(d.id, 0, 1.0, None).unwrap();
    let (w, h) = (img.width as usize, img.height as usize);
    // Each row of ink as (top, left, right), then rows grouped into lines by vertical gaps.
    let mut rows: Vec<(usize, usize, usize)> = Vec::new();
    for y in 0..h {
        let (mut lo, mut hi) = (usize::MAX, 0usize);
        for x in 0..w {
            let o = (y * w + x) * 4;
            if img.rgba[o] < 128 {
                lo = lo.min(x);
                hi = hi.max(x);
            }
        }
        if lo != usize::MAX {
            rows.push((y, lo, hi));
        }
    }
    let mut lines: Vec<(usize, usize, usize, usize)> = Vec::new();
    for (y, lo, hi) in rows {
        match lines.last_mut() {
            Some(l) if y <= l.1 + 4 => {
                l.1 = y;
                l.2 = l.2.min(lo);
                l.3 = l.3.max(hi);
            }
            _ => lines.push((y, y, lo, hi)),
        }
    }
    assert!(lines.len() >= 4, "expected several lines, got {}", lines.len());
    let right = lines.iter().map(|l| l.3).max().unwrap();
    assert!(w - right < w / 6, "text ends {}px short of the {w}px page's right edge", w - right);
    // Before the fix every line started at the left margin; now they all end at the right edge.
    let short_of_edge = lines.iter().filter(|l| right - l.3 > 3).count();
    assert_eq!(short_of_edge, 0, "{short_of_edge} of {} lines do not end flush right (right edge {right})", lines.len());
    let widest = lines.iter().map(|l| l.3 - l.2).max().unwrap();
    let shortest = lines.iter().map(|l| l.3 - l.2).min().unwrap();
    assert!(shortest * 2 < widest, "no short line ends flush right: shortest {shortest}px, widest {widest}px");
}

/// Photos to PDF: the picture is on the page, not a blank sheet that only says it holds one. Both
/// as the pictures come and with one page size chosen, since a page fitted onto a sheet has to
/// keep its picture.
#[test]
fn photos_combined_into_a_pdf_show_their_pictures() {
    let dir = scratch();
    let wide = dir.join("wide.png");
    image_png(&wide, 40, 20, &[120u8; 40 * 20 * 3]);
    let tall = dir.join("tall.png");
    image_png(&tall, 20, 60, &[60u8; 20 * 60 * 3]);
    let s = MobileSession::new();
    for size in [None, Some("A4"), Some("A5"), Some("Letter")] {
        let out = dir.join(format!("photos-{}.pdf", size.unwrap_or("as-they-come"))).to_string_lossy().into_owned();
        let mut args = serde_json::json!({
            "paths": [wide.to_string_lossy(), tall.to_string_lossy()],
            "out": out,
            "open": true,
        });
        if let Some(size) = size {
            args["page_size"] = serde_json::json!(size);
        }
        let made: serde_json::Value = serde_json::from_str(&s.execute("doc_create_multiple".into(), args.to_string()).unwrap()).unwrap();
        let doc = made["document"]["doc"].as_u64().unwrap_or_else(|| panic!("no document opened at {size:?}: {made}"));
        for page in 0..2u32 {
            let img = s.render_page(doc, page, 1.0, None).unwrap();
            let painted = img.rgba.chunks(4).any(|p| p[..3] != [255, 255, 255]);
            assert!(painted, "page {} of the PDF made at {size:?} is blank: {}x{}", page + 1, img.width, img.height);
        }
    }
}

/// Typing into a line that mixes Arabic, English and digits puts the character at the logical place
/// the caret points at, in the document itself: at the start, between an Arabic and an English word,
/// and at the end. Nothing is reordered to make the line look right.
#[test]
fn typing_at_a_boundary_in_a_mixed_line_stays_where_it_was_put() {
    let s = MobileSession::new();
    let path = word_file_rtl("سعر 2026 دولار Hello world\nصفحة أخرى", "MixedTyping.docx");
    let id = s.open(path, None).unwrap().id;
    let original = "سعر 2026 دولار Hello world";
    for at in [0usize, 9, 14, original.chars().count()] {
        s.word_command(id, "caret.docStart".into(), "{}".into()).unwrap();
        s.word_set_caret_offset(id, 0).unwrap();
        // the tap at the caret of `at`, then the letter typed there
        let para = tap_at_char(&s, id, at as u32);
        let off = para.offset as usize;
        let mut chars: Vec<char> = original.chars().collect();
        chars.insert(off.min(chars.len()), 'X');
        let typed: String = chars.into_iter().collect();
        s.word_replace_paragraph(id, typed.clone()).unwrap();
        s.word_set_caret_offset(id, (off + 1) as u32).unwrap();
        let saved = scratch().join("MixedTyping-saved.docx");
        s.save_office(id, saved.to_string_lossy().into_owned()).unwrap();
        let bytes = std::fs::read(&saved).unwrap();
        let region = wordcraft_engine::Region::from_locale_vars(|_| None, || None);
        let (doc, _) = wordcraft_engine::io::open_bytes_in("MixedTyping-saved.docx", &bytes, None, &region).unwrap();
        let got = doc.para_at(&wordcraft_engine::doc::Pos::body(0, 0)).map(|p| p.plain_text()).unwrap_or_default();
        assert_eq!(got, typed, "a tap at character {at} put the letter at {off}");
        // and put it back, so the next case starts from the same line
        s.word_replace_paragraph(id, original.into()).unwrap();
    }
}

/// Trim and Crop move the page box, and the saved file keeps it. The reported bug was that
/// Save on those screens did nothing, so the engine path is proven end to end here.
#[test]
fn trim_and_crop_move_the_page_box_and_the_saved_file_keeps_it() {
    let s = MobileSession::new();
    let doc = s.open(text_pdf("Hello brave world\nSecond line here"), None).unwrap().id;
    let (w0, h0) = {
        let p = &s.document(doc).unwrap().pages[0];
        (p.width, p.height)
    };
    // Trim measures first, then applies; the box shrinks to the text plus the level's margin.
    let preview = s.execute("page_trim".into(), format!(r#"{{"doc": {doc}, "pages": [1], "level": "medium", "apply": false}}"#)).unwrap();
    assert!(!preview.contains("\"applied\""), "a preview applied the trim: {preview}");
    assert!(preview.contains("rects"), "a preview reported no rects: {preview}");
    let out = s.execute("page_trim".into(), format!(r#"{{"doc": {doc}, "pages": [1], "level": "medium"}}"#)).unwrap();
    assert!(out.contains("\"applied\":true"), "trim did not apply: {out}");
    let (w1, h1) = {
        let p = &s.document(doc).unwrap().pages[0];
        (p.width, p.height)
    };
    assert!(w1 < w0 - 1.0 && h1 < h0 - 1.0, "the page box did not shrink: {w0}x{h0} -> {w1}x{h1}");
    // Save, reopen, and the saved page is the trimmed one.
    let saved = scratch().join("trimmed.pdf");
    s.execute("doc_save".into(), format!(r#"{{"doc": {doc}, "path": "{}"}}"#, saved.to_string_lossy())).unwrap();
    let again = MobileSession::new();
    let id2 = again.open(saved.to_string_lossy().into_owned(), None).unwrap().id;
    let (w2, h2) = {
        let p = &again.document(id2).unwrap().pages[0];
        (p.width, p.height)
    };
    assert!((w2 - w1).abs() < 0.5 && (h2 - h1).abs() < 0.5, "the saved file lost the trim: {w1}x{h1} -> {w2}x{h2}");
    // Crop: the same tool the Crop screen's Save calls.
    let src2 = text_pdf("Crop me");
    let d2 = again.open(src2, None).unwrap().id;
    let (cw, ch) = {
        let p = &again.document(d2).unwrap().pages[0];
        (p.width, p.height)
    };
    again.execute("page_set_box".into(), format!(r#"{{"doc": {d2}, "pages": [1], "rect_fractions": [0.1, 0.1, 0.9, 0.9]}}"#)).unwrap();
    let (cw2, ch2) = {
        let p = &again.document(d2).unwrap().pages[0];
        (p.width, p.height)
    };
    assert!((cw2 - cw * 0.8).abs() < 1.0 && (ch2 - ch * 0.8).abs() < 1.0, "the crop box is wrong: {cw}x{ch} -> {cw2}x{ch2}");
    let cropped = scratch().join("cropped.pdf");
    again.execute("doc_save".into(), format!(r#"{{"doc": {d2}, "path": "{}"}}"#, cropped.to_string_lossy())).unwrap();
    let third = MobileSession::new();
    let id3 = third.open(cropped.to_string_lossy().into_owned(), None).unwrap().id;
    let (cw3, ch3) = {
        let p = &third.document(id3).unwrap().pages[0];
        (p.width, p.height)
    };
    assert!((cw3 - cw2).abs() < 0.5 && (ch3 - ch2).abs() < 0.5, "the saved file lost the crop: {cw2}x{ch2} -> {cw3}x{ch3}");
}

/// The review asked for every tool opened, run on a real file and its output read. This runs the
/// engine tool behind each screen of the app's Tools list on a real document and fails with one
/// line per tool that did not do its job, so a green run is the checklist.
#[test]
fn every_tool_the_app_offers_runs_on_a_real_document() {
    fn run(s: &MobileSession, src: &str, name: &str, extra: &str, want: Option<&str>) -> Result<String, String> {
        let doc = s.open(src.to_string(), None).map_err(|e| format!("{name}: open failed: {e:?}"))?.id;
        let args = format!("{{{}\"doc\": {doc}}}", extra);
        let out = s.execute(name.to_string(), args).map_err(|e| format!("{name}: {e:?}"))?;
        if let Some(w) = want
            && !out.contains(w)
        {
            return Err(format!("{name}: output has no {w}: {}", out.chars().take(240).collect::<String>()));
        }
        Ok(out)
    }
    let s = MobileSession::new();
    let src = text_pdf("Hello brave world\nSecond line here");
    let mut failures: Vec<String> = Vec::new();
    let mut check = |name: &str, extra: &str, want: Option<&str>| {
        if let Err(e) = run(&s, &src, name, extra, want) {
            failures.push(e);
        }
    };
    let out_dir = scratch();
    let png = out_dir.join("dot.png");
    image_png(&png, 8, 8, &[200u8, 30, 30].repeat(64));
    check("page_trim", r#""pages": [1], "level": "medium", "#, Some("\"applied\":true"));
    check("page_set_box", r#""pages": [1], "rect_fractions": [0.1, 0.1, 0.9, 0.9], "#, Some("\"page_sizes\""));
    check("page_resize", r#""page_size": "A4", "orientation": "landscape", "#, None);
    check(
        "doc_watermark",
        r##""text": "DRAFT", "opacity": 0.25, "rotation": 45.0, "behind": true, "replace": true, "font_size": 48.0, "color": "#888888", "##,
        None,
    );
    check("doc_header_footer", r#""footer_center": "<<1>>", "replace": true, "#, None);
    check("page_add_text", r##""page": 1, "text": "Added text", "at": [72.0, 72.0], "width": 200.0, "size": 12.0, "font": "helvetica", "##, None);
    let image_args = format!(r#""page": 1, "path": "{}", "rect": [100.0, 100.0, 300.0, 300.0], "#, png.to_string_lossy());
    check("page_add_image", &image_args, None);
    // the three that write a file: the output is the file, so it is checked on disk
    let compressed = out_dir.join("compressed.pdf");
    let images = r#""downsample": true, "ppi": 150, "above_ppi": 225, "compression": "jpeg", "quality": 60"#;
    let args = format!(
        r#""path": "{}", "color": {{{images}}}, "gray": {{{images}}}, "discard_thumbnails": true, "remove_unreferenced_dests": true, "#,
        compressed.to_string_lossy()
    );
    check("doc_optimize", &args, None);
    let sheets = out_dir.join("sheets.pdf");
    let args = format!(
        r#""layout": "multiple", "per_sheet": 2, "order": "horizontal", "border": true, "auto_rotate": false, "paper": "A4", "orientation": "auto", "path": "{}", "#,
        sheets.to_string_lossy()
    );
    check("doc_print", &args, None);
    let parts = out_dir.join("parts");
    std::fs::create_dir_all(&parts).unwrap();
    let args = format!(r#""out_dir": "{}", "every": 1, "#, parts.to_string_lossy());
    check("doc_split", &args, Some("\"files\""));
    for (what, path) in [("doc_optimize", &compressed), ("doc_print", &sheets)] {
        match std::fs::metadata(path) {
            Ok(m) if m.len() > 100 => {}
            Ok(m) => failures.push(format!("{what}: wrote {} bytes", m.len())),
            Err(e) => failures.push(format!("{what}: wrote no file: {e}")),
        }
    }
    let made = std::fs::read_dir(&parts).map(|d| d.count()).unwrap_or(0);
    if made == 0 {
        failures.push("doc_split: wrote no parts".into());
    }
    // a save that reopens is the only proof a save worked
    let saved = out_dir.join("saved.pdf");
    if let Err(e) = run(&s, &src, "doc_save", &format!(r#""path": "{}", "full": true, "#, saved.to_string_lossy()), None) {
        failures.push(e);
    } else {
        match MobileSession::new().open(saved.to_string_lossy().into_owned(), None) {
            Ok(info) if info.pages.len() == 1 => {}
            Ok(info) => failures.push(format!("doc_save: reopened with {} pages", info.pages.len())),
            Err(e) => failures.push(format!("doc_save: did not reopen: {e:?}")),
        }
    }
    // protect writes an encrypted copy that opens with its password and not without
    let locked = out_dir.join("locked.pdf");
    let protect = (|| -> Result<(), String> {
        let doc = s.open(src.clone(), None).map_err(|e| format!("doc_protect: open failed: {e:?}"))?.id;
        s.execute("doc_protect".into(), format!(r#"{{"doc": {doc}, "open_password": "secret123"}}"#)).map_err(|e| format!("doc_protect: {e:?}"))?;
        s.execute("doc_save".into(), format!(r#"{{"doc": {doc}, "path": "{}", "full": true}}"#, locked.to_string_lossy()))
            .map_err(|e| format!("doc_protect: save failed: {e:?}"))?;
        let probe = MobileSession::new();
        if probe.open(locked.to_string_lossy().into_owned(), Some("secret123".into())).is_err() {
            return Err("doc_protect: the copy does not open with its password".into());
        }
        if probe.open(locked.to_string_lossy().into_owned(), None).is_ok() {
            return Err("doc_protect: the copy opens without its password".into());
        }
        Ok(())
    })();
    if let Err(e) = protect {
        failures.push(e);
    }
    // compare reports the differences between two documents
    let compare = (|| -> Result<(), String> {
        let a = s.open(src.clone(), None).map_err(|e| format!("doc_compare: {e:?}"))?.id;
        let b = s.open(text_pdf("Hello brave world\nSecond line here"), None).map_err(|e| format!("doc_compare: {e:?}"))?.id;
        s.execute("doc_compare".into(), format!(r#"{{"doc": {a}, "other": {b}}}"#)).map_err(|e| format!("doc_compare: {e:?}"))?;
        Ok(())
    })();
    if let Err(e) = compare {
        failures.push(e);
    }
    assert!(failures.is_empty(), "tools that did not do their job:\n{}", failures.join("\n"));
}

/// A page turned on its side still holds the same words, so the text comparison calls the two
/// files identical. The visual comparison is what stops the app telling him two files that look
/// different are the same.
#[test]
fn a_turned_page_reads_the_same_but_looks_different() {
    let s = MobileSession::new();
    let a = s.open(text_pdf("Hello brave world\nSecond line here"), None).unwrap().id;
    let b = s.open(text_pdf("Hello brave world\nSecond line here"), None).unwrap().id;
    let plain = s.execute("doc_compare".into(), format!(r#"{{"doc": {a}, "other": {b}}}"#)).unwrap();
    assert!(plain.contains("\"identical\":true"), "the same words should compare identical: {plain}");
    assert!(plain.contains("\"visual\":[]"), "a comparison nobody asked to see should not rasterise: {plain}");
    s.execute("page_rotate".into(), format!(r#"{{"doc": {b}, "degrees": 90}}"#)).unwrap();
    let text_only = s.execute("doc_compare".into(), format!(r#"{{"doc": {a}, "other": {b}}}"#)).unwrap();
    assert!(text_only.contains("\"identical\":true"), "a turned page still has the same words: {text_only}");
    let seen = s.execute("doc_compare".into(), format!(r#"{{"doc": {a}, "other": {b}, "visual": true}}"#)).unwrap();
    let v: serde_json::Value = serde_json::from_str(&seen).unwrap();
    let regions = v["visual"].as_array().map_or(0, |r| r.len());
    assert!(regions > 0, "the visual comparison found nothing on a page that was turned: {seen}");
}

/// Extract pages: the pages he picks become their own PDF, and that file opens with just those
/// pages. The app's Extract tool is this command behind the page grid.
#[test]
fn extracting_pages_writes_a_new_pdf_with_just_those_pages() {
    let s = MobileSession::new();
    let doc = s.open(blank_pdf(3), None).unwrap().id;
    let out = scratch().join("picked.pdf");
    s.execute("page_extract".into(), format!(r#"{{"doc": {doc}, "pages": [2, 3], "out": "{}"}}"#, out.to_string_lossy())).unwrap();
    assert!(out.exists(), "extract wrote no file");
    let again = MobileSession::new();
    let info = again.open(out.to_string_lossy().into_owned(), None).unwrap();
    assert_eq!(info.pages.len(), 2, "the picked pages did not come out as their own two-page PDF");
}

/// Pages per sheet as the app now offers it: stacked or side by side, with the space between the
/// pages and the margins he sets. The app's preview and its written file both come from these same
/// options, so a check here covers both.
#[test]
fn pages_per_sheet_follows_the_arrangement_the_spacing_and_the_margins() {
    let s = MobileSession::new();
    let doc = s.open(blank_pdf(2), None).unwrap().id;
    let sheet = |name: &str, orientation: &str, gap: f64, margin: f64| {
        let out = scratch().join(name);
        s.execute(
            "doc_print".into(),
            format!(
                r#"{{"doc": {doc}, "layout": "multiple", "per_sheet": 2, "order": "horizontal", "border": true, "auto_rotate": false, "paper": "A4", "orientation": "{orientation}", "gap": {gap}, "margin": {margin}, "path": "{}"}}"#,
                out.to_string_lossy()
            ),
        )
        .unwrap();
        out
    };
    let stacked = sheet("stacked.pdf", "portrait", 6.0, 18.0);
    let side = sheet("side.pdf", "landscape", 6.0, 18.0);
    let probe = MobileSession::new();
    let a = probe.open(stacked.to_string_lossy().into_owned(), None).unwrap();
    let b = probe.open(side.to_string_lossy().into_owned(), None).unwrap();
    assert!(
        a.pages[0].height > a.pages[0].width,
        "stacked pages should come out on a portrait sheet, not {}x{}",
        a.pages[0].width,
        a.pages[0].height
    );
    assert!(
        b.pages[0].width > b.pages[0].height,
        "pages side by side should come out on a landscape sheet, not {}x{}",
        b.pages[0].width,
        b.pages[0].height
    );
    // the spacing and the margins change the sheet itself, not just a number in a message
    let tight = sheet("tight.pdf", "portrait", 0.0, 0.0);
    let roomy = sheet("roomy.pdf", "portrait", 40.0, 54.0);
    let t = probe.open(tight.to_string_lossy().into_owned(), None).unwrap();
    let r = probe.open(roomy.to_string_lossy().into_owned(), None).unwrap();
    let tight_page = probe.render_page(t.id, 0, 0.5, None).unwrap();
    let roomy_page = probe.render_page(r.id, 0, 0.5, None).unwrap();
    assert!(tight_page.rgba != roomy_page.rgba, "the spacing and margins did not change the sheet");
}

/// Clear drawings and notes: one call takes every annotation on the pages, and one undo brings
/// them all back. This is the tool behind the app's "Clear drawings and notes".
#[test]
fn clearing_takes_every_drawing_and_note_at_once() {
    let s = MobileSession::new();
    let doc = s.open(text_pdf("Hello brave world\nSecond line here"), None).unwrap().id;
    for (kind, at) in [("note", "[100.0, 100.0]"), ("note", "[200.0, 200.0]")] {
        s.execute(
            "comment_add".into(),
            format!(r#"{{"doc": {doc}, "page": 1, "type": "{kind}", "contents": "a note", "author": "test", "at": {at}}}"#),
        )
        .unwrap();
    }
    assert_eq!(s.comments(doc).unwrap().len(), 2, "the notes were not added");
    let out = s.execute("comment_clear".into(), format!(r#"{{"doc": {doc}}}"#)).unwrap();
    assert!(out.contains("\"pages\""), "clear reported no pages: {out}");
    assert!(s.comments(doc).unwrap().is_empty(), "clearing left annotations behind");
    // one step, and every mark is back
    s.execute("edit_undo".into(), format!(r#"{{"doc": {doc}}}"#)).unwrap();
    assert_eq!(s.comments(doc).unwrap().len(), 2, "one undo did not bring both notes back");
}
