use pdfcraft_automation::{Automation, Content};
use pdfcraft_render::PageInfo;
use serde_json::{Value, json};
use std::path::{Path, PathBuf};

/// A one-page PDF `width` × `height` points: `content` as its content stream, `resources` added to
/// the page's, `extra` objects appended after it (6 0 R, 7 0 R, …).
fn page_pdf(width: f64, height: f64, attributes: &str, resources: &str, content: &str, extra: &[String]) -> Vec<u8> {
    let mut objs: Vec<Vec<u8>> = vec![
        b"<< /Type /Catalog /Pages 2 0 R >>".to_vec(),
        format!("<< /Type /Pages /Kids [4 0 R] /Count 1 /MediaBox [0 0 {width} {height}] >>").into_bytes(),
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>".to_vec(),
        format!("<< /Type /Page /Parent 2 0 R /Contents 5 0 R /Resources << /Font << /F1 3 0 R >> {resources} >> {attributes} >>")
            .into_bytes(),
        format!("<< /Length {} >>\nstream\n{content}\nendstream", content.len()).into_bytes(),
    ];
    objs.extend(extra.iter().map(|e| e.clone().into_bytes()));
    let mut out = b"%PDF-1.7\n".to_vec();
    let mut offsets = Vec::new();
    for (i, o) in objs.iter().enumerate() {
        offsets.push(out.len());
        out.extend_from_slice(format!("{} 0 obj\n", i + 1).as_bytes());
        out.extend_from_slice(o);
        out.extend_from_slice(b"\nendobj\n");
    }
    let xref = out.len();
    out.extend_from_slice(format!("xref\n0 {}\n0000000000 65535 f \n", objs.len() + 1).as_bytes());
    for o in offsets {
        out.extend_from_slice(format!("{o:010} 00000 n \n").as_bytes());
    }
    out.extend_from_slice(format!("trailer\n<< /Size {} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF\n", objs.len() + 1).as_bytes());
    out
}

#[track_caller]
fn workdir(test: &str) -> PathBuf {
    let caller = std::panic::Location::caller();
    let dir = std::env::temp_dir().join(format!("pdfcraft-trim-{test}-{}-{}-{}", std::process::id(), caller.line(), caller.column()));
    let _ = std::fs::remove_dir_all(&dir);
    std::fs::create_dir_all(&dir).unwrap();
    dir
}

fn auto(dir: &Path) -> Automation {
    Automation::new().with_root(dir).unwrap().with_clock(|| 1_700_000_000)
}

fn ok(a: &mut Automation, tool: &str, args: Value) -> Value {
    match a.call(tool, &args) {
        Ok(mut c) => match c.remove(0) {
            Content::Json(v) => v,
            other => panic!("{tool}: expected JSON, got {other:?}"),
        },
        Err(e) => panic!("{tool} {args}: {e}"),
    }
}

fn page_text(a: &mut Automation, doc: u64) -> Vec<String> {
    let v = ok(a, "text_extract", json!({ "doc": doc }));
    v["pages"].as_array().map(|p| p.iter().map(|t| t["text"].as_str().unwrap_or("").trim().to_string()).collect()).unwrap_or_default()
}

/// The page's crop box after saving and reopening, in user space: the page as a reader gets it.
fn saved_crop(dir: &Path, a: &mut Automation, doc: u64, name: &str) -> [f64; 4] {
    ok(a, "doc_save", json!({ "doc": doc, "path": name }));
    let bytes = std::sync::Arc::new(std::fs::read(dir.join(name)).unwrap());
    let saved = pdfcraft_cos::Document::open(bytes).unwrap();
    pdfcraft_model::pages(&saved)[0].crop(&saved)
}

/// The ink a page held before trimming, in user space, from the tool's own measurement.
fn ink_in_user_space(size: (f32, f32), rotation: u16, ink: [f32; 4]) -> [f64; 4] {
    let info = PageInfo { width: size.0, height: size.1, label: "1".into(), crop: [0.0, 0.0, size.0, size.1], rotation };
    info.view_rect_to_user(ink).map(f64::from)
}

fn contains(outer: [f64; 4], inner: [f64; 4]) -> bool {
    let slack = 0.05;
    outer[0] <= inner[0] + slack && outer[1] <= inner[1] + slack && outer[2] >= inner[2] - slack && outer[3] >= inner[3] - slack
}

/// Every mark on the page is still inside the page after trimming.
fn assert_nothing_clipped(dir: &Path, a: &mut Automation, doc: u64, name: &str, size: (f32, f32), rotation: u16, ink: [f32; 4]) {
    let crop = saved_crop(dir, a, doc, name);
    let ink = ink_in_user_space(size, rotation, ink);
    assert!(contains(crop, ink), "{name}: the crop {crop:?} cut into the page's ink {ink:?}");
}

/// One page opened and ready: the fixture written as `name`.
fn open(dir: &Path, name: &str, bytes: Vec<u8>) -> (Automation, u64) {
    std::fs::write(dir.join(name), bytes).unwrap();
    let mut a = auto(dir);
    let id = ok(&mut a, "doc_open", json!({ "path": name }))["doc"].as_u64().unwrap();
    (a, id)
}

#[test]
fn a_page_number_near_the_edge_survives_the_trim() {
    let dir = workdir("trim-page-number");
    // "1" six points from the bottom-left corner of a 300 × 400 page.
    let (mut a, doc) = open(&dir, "number.pdf", page_pdf(300.0, 400.0, "", "", "BT /F1 8 Tf 6 6 Td (1) Tj ET", &[]));
    let measured = ok(&mut a, "page_trim", json!({ "doc": doc, "level": "medium", "apply": false }));
    let ink = measured["ink"][0].as_array().unwrap().iter().map(|v| v.as_f64().unwrap() as f32).collect::<Vec<_>>();
    assert_eq!(ink.len(), 4);
    let ink = [ink[0], ink[1], ink[2], ink[3]];
    assert!(ink[0] < 12.0 && ink[3] > 388.0, "the number is at the page's corner: {ink:?}");
    let trimmed = ok(&mut a, "page_trim", json!({ "doc": doc, "level": "medium" }));
    assert_eq!(trimmed["applied"], true);
    let size = trimmed["page_sizes"][0].as_array().unwrap();
    let (w, h) = (size[0].as_f64().unwrap(), size[1].as_f64().unwrap());
    assert!(w < 60.0 && h < 60.0, "a number in a corner trims to a corner: {w} × {h}");
    assert_eq!(page_text(&mut a, doc), ["1"], "the number is still text");
    assert_nothing_clipped(&dir, &mut a, doc, "number-trimmed.pdf", (300.0, 400.0), 0, ink);
    std::fs::remove_dir_all(dir).unwrap();
}

#[test]
fn a_table_border_on_the_margin_is_never_cut() {
    let dir = workdir("trim-table-border");
    // A table whose border runs along the page's own edge.
    let content = "0 0 0 RG 1 w 0.5 0.5 299 399 re S 0.5 0.5 m 299.5 399.5 l S";
    let (mut a, doc) = open(&dir, "table.pdf", page_pdf(300.0, 400.0, "", "", content, &[]));
    let trimmed = ok(&mut a, "page_trim", json!({ "doc": doc, "level": "strong" }));
    assert_eq!(trimmed["trimmed"], 0, "a page full of content is left alone: {trimmed}");
    assert_eq!(trimmed["skipped"], json!([1]));
    assert_eq!(trimmed["page_sizes"][0], json!([300.0, 400.0]));
    assert_eq!(trimmed["applied"], false);
    std::fs::remove_dir_all(dir).unwrap();
}

#[test]
fn a_scanned_picture_keeps_all_of_itself() {
    let dir = workdir("trim-scan");
    // An 8 × 8 dark picture placed 30 points in from the left and 40 from the bottom, 240 × 320.
    let image = format!(
        "<< /Type /XObject /Subtype /Image /Width 8 /Height 8 /ColorSpace /DeviceGray /BitsPerComponent 8 /Length 64 >>\nstream\n{}\nendstream",
        "\u{0}".repeat(64)
    );
    let content = "q 240 0 0 320 30 40 cm /Im1 Do Q";
    let (mut a, doc) = open(&dir, "scan.pdf", page_pdf(300.0, 400.0, "", "/XObject << /Im1 6 0 R >>", content, &[image]));
    let measured = ok(&mut a, "page_trim", json!({ "doc": doc, "level": "content", "apply": false }));
    let ink = measured["ink"][0].as_array().unwrap().iter().map(|v| v.as_f64().unwrap() as f32).collect::<Vec<_>>();
    let ink = [ink[0], ink[1], ink[2], ink[3]];
    // the picture, in view space: 30 in from the left, 40 down from the top, 270 × 360
    assert!((ink[0] - 30.0).abs() < 1.5 && (ink[1] - 40.0).abs() < 1.5, "the picture's top-left: {ink:?}");
    assert!((ink[2] - 270.0).abs() < 1.5 && (ink[3] - 360.0).abs() < 1.5, "the picture's bottom-right: {ink:?}");
    let trimmed = ok(&mut a, "page_trim", json!({ "doc": doc, "level": "content" }));
    assert_eq!(trimmed["trimmed"], 1);
    let size = trimmed["page_sizes"][0].as_array().unwrap();
    assert!(size[0].as_f64().unwrap() < 250.0 && size[1].as_f64().unwrap() < 330.0, "the white margin went: {size:?}");
    assert_nothing_clipped(&dir, &mut a, doc, "scan-trimmed.pdf", (300.0, 400.0), 0, ink);
    std::fs::remove_dir_all(dir).unwrap();
}

#[test]
fn arabic_right_to_left_text_is_kept_whole() {
    let dir = workdir("trim-arabic");
    // Arabic set right to left: four runs drawn from the right edge of the line back, the Arabic
    // itself in /ActualText as a reader and a copier see it (the repo's own Arabic fixtures).
    let logical = "سَلَام 123 (PDF)";
    let hex: String = logical.encode_utf16().map(|u| format!("{u:04X}")).collect();
    let content = format!(
        "/Span <</ActualText <FEFF{hex}>>> BDC BT /F1 18 Tf 250 200 Td (abc) Tj -40 0 Td (def) Tj -40 0 Td (ghi) Tj -40 0 Td (jkl) Tj ET EMC"
    );
    let (mut a, doc) = open(&dir, "arabic.pdf", page_pdf(300.0, 400.0, "", "", &content, &[]));
    let measured = ok(&mut a, "page_trim", json!({ "doc": doc, "level": "strong", "apply": false }));
    let ink = measured["ink"][0].as_array().unwrap().iter().map(|v| v.as_f64().unwrap() as f32).collect::<Vec<_>>();
    let ink = [ink[0], ink[1], ink[2], ink[3]];
    let trimmed = ok(&mut a, "page_trim", json!({ "doc": doc, "level": "strong" }));
    assert_eq!(trimmed["trimmed"], 1);
    assert_eq!(page_text(&mut a, doc), [logical], "the Arabic text is still the page's text");
    assert_nothing_clipped(&dir, &mut a, doc, "arabic-trimmed.pdf", (300.0, 400.0), 0, ink);
    std::fs::remove_dir_all(dir).unwrap();
}

#[test]
fn an_already_tight_page_is_left_alone() {
    let dir = workdir("trim-tight");
    // A full-page fill: there is no margin to take.
    let content = "0.2 0.2 0.2 rg 0 0 300 400 re f";
    let (mut a, doc) = open(&dir, "tight.pdf", page_pdf(300.0, 400.0, "", "", content, &[]));
    for level in ["light", "medium", "strong", "content"] {
        let trimmed = ok(&mut a, "page_trim", json!({ "doc": doc, "level": level }));
        assert_eq!(trimmed["trimmed"], 0, "level {level}: {trimmed}");
        assert_eq!(trimmed["page_sizes"][0], json!([300.0, 400.0]));
    }
    std::fs::remove_dir_all(dir).unwrap();
}

#[test]
fn a_mostly_blank_page_trims_to_its_words_and_no_further() {
    let dir = workdir("trim-blank");
    // One short line across the middle of a big page.
    let content = "BT /F1 12 Tf 140 200 Td (Hi) Tj ET";
    let (mut a, doc) = open(&dir, "blank.pdf", page_pdf(400.0, 600.0, "", "", content, &[]));
    let measured = ok(&mut a, "page_trim", json!({ "doc": doc, "level": "medium", "apply": false }));
    let ink = measured["ink"][0].as_array().unwrap().iter().map(|v| v.as_f64().unwrap() as f32).collect::<Vec<_>>();
    let ink = [ink[0], ink[1], ink[2], ink[3]];
    let trimmed = ok(&mut a, "page_trim", json!({ "doc": doc, "level": "medium" }));
    assert_eq!(trimmed["trimmed"], 1);
    let size = trimmed["page_sizes"][0].as_array().unwrap();
    let (w, h) = (size[0].as_f64().unwrap(), size[1].as_f64().unwrap());
    assert!(w < 120.0 && h < 120.0, "a word in the middle trims to a small page: {w} × {h}");
    assert!(w >= 24.0 && h >= 24.0, "never a speck: {w} × {h}");
    assert_eq!(page_text(&mut a, doc), ["Hi"]);
    assert_nothing_clipped(&dir, &mut a, doc, "blank-trimmed.pdf", (400.0, 600.0), 0, ink);
    std::fs::remove_dir_all(dir).unwrap();
}

#[test]
fn the_levels_keep_more_and_less_margin_in_order() {
    let dir = workdir("trim-levels");
    let content = "BT /F1 14 Tf 100 150 Td (Some words here) Tj ET";
    std::fs::write(dir.join("levels.pdf"), page_pdf(400.0, 400.0, "", "", content, &[])).unwrap();
    let mut a = auto(&dir);
    let mut areas = Vec::new();
    for level in ["light", "medium", "strong", "content"] {
        let doc = ok(&mut a, "doc_open", json!({ "path": "levels.pdf" }))["doc"].as_u64().unwrap();
        let r = ok(&mut a, "page_trim", json!({ "doc": doc, "level": level }));
        let size = r["page_sizes"][0].as_array().unwrap();
        areas.push(size[0].as_f64().unwrap() * size[1].as_f64().unwrap());
        ok(&mut a, "doc_close", json!({ "doc": doc, "discard_changes": true }));
    }
    assert!(areas[0] > areas[1] && areas[1] > areas[2] && areas[2] > areas[3], "light keeps most, content least: {areas:?}");
    std::fs::remove_dir_all(dir).unwrap();
}

#[test]
fn a_turned_page_trims_on_the_side_its_content_is() {
    let dir = workdir("trim-turned");
    // A line near the left edge of the user space, on a page displayed turned a quarter: it reads
    // at the bottom of the displayed page.
    let content = "BT /F1 12 Tf 10 300 Td (sideways) Tj ET";
    let (mut a, doc) = open(&dir, "turned.pdf", page_pdf(300.0, 400.0, "/Rotate 90", "", content, &[]));
    let measured = ok(&mut a, "page_trim", json!({ "doc": doc, "level": "medium", "apply": false }));
    let ink = measured["ink"][0].as_array().unwrap().iter().map(|v| v.as_f64().unwrap() as f32).collect::<Vec<_>>();
    let ink = [ink[0], ink[1], ink[2], ink[3]];
    assert!(ink[3] > 380.0, "the line is at the bottom of the displayed page: {ink:?}");
    let trimmed = ok(&mut a, "page_trim", json!({ "doc": doc, "level": "medium" }));
    assert_eq!(trimmed["trimmed"], 1);
    assert_eq!(page_text(&mut a, doc), ["sideways"]);
    assert_nothing_clipped(&dir, &mut a, doc, "turned-trimmed.pdf", (400.0, 300.0), 90, ink);
    std::fs::remove_dir_all(dir).unwrap();
}

#[test]
fn trimming_twice_changes_nothing_the_second_time() {
    let dir = workdir("trim-twice");
    let content = "BT /F1 12 Tf 120 200 Td (Once) Tj ET";
    let (mut a, doc) = open(&dir, "once.pdf", page_pdf(400.0, 500.0, "", "", content, &[]));
    let first = ok(&mut a, "page_trim", json!({ "doc": doc, "level": "medium" }));
    assert_eq!(first["trimmed"], 1);
    let second = ok(&mut a, "page_trim", json!({ "doc": doc, "level": "medium" }));
    assert_eq!(second["trimmed"], 0, "the page is tight now: {second}");
    assert_eq!(second["page_sizes"], first["page_sizes"]);
    // and one undo puts the page back
    ok(&mut a, "edit_undo", json!({ "doc": doc }));
    assert_eq!(ok(&mut a, "doc_info", json!({ "doc": doc }))["pages"][0]["width"].as_f64().unwrap_or(0.0), 400.0);
    std::fs::remove_dir_all(dir).unwrap();
}
