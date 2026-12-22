//! One size for every page. Each page's own content is scaled to fit inside the margins, its aspect
//! ratio kept, and centred on a sheet of the chosen size; the rest of the sheet is white. The page's
//! `/MediaBox` becomes that size, so a viewer, a printer and the app all show every page equal — what
//! images-to-PDF and combine need so a mixed set of pictures and documents comes out one size.

use pdfcraft_cos::{Dict, Document, Object, Stream};

use crate::{OrganizeError, pages};

/// The page sizes the app offers, in points (portrait).
pub fn size_points(name: &str) -> Option<(f64, f64)> {
    match name.trim().to_ascii_uppercase().as_str() {
        "A4" => Some((595.276, 841.890)),
        "A5" => Some((419.528, 595.276)),
        "A3" => Some((841.890, 1190.551)),
        "LETTER" => Some((612.0, 792.0)),
        "LEGAL" => Some((612.0, 1008.0)),
        _ => None,
    }
}

/// Set every page of `doc` on a `width × height` sheet, `margin` points in from each edge.
pub fn fit_pages(doc: &mut Document, width: f64, height: f64, margin: f64) -> Result<(), OrganizeError> {
    let count = pages(doc)?.len();
    fit_selected(doc, &(0..count).collect::<Vec<_>>(), width, height, margin)
}

/// The same for the pages at `targets` (0-based indexes in page order): what Resize Pages needs,
/// so a document can be given one size page by page, or only the pages that are the wrong size.
pub fn fit_selected(doc: &mut Document, targets: &[usize], width: f64, height: f64, margin: f64) -> Result<(), OrganizeError> {
    if !(width.is_finite() && height.is_finite()) || width <= 0.0 || height <= 0.0 {
        return Err(OrganizeError::NoSuchPage(0));
    }
    let margin = margin.max(0.0).min(width / 4.0).min(height / 4.0);
    // A page's crop box is the page as its reader shows it, so a page trimmed of its white margin
    // fits by what is left of it: trimming and then choosing one page size keeps the trim.
    let boxes = crate::boxes::page_boxes(doc)?;
    let all = pages(doc)?;
    for &at in targets {
        let page = all.get(at).cloned().ok_or(OrganizeError::NoSuchPage(at))?;
        let object = doc.get(page.obj);
        let Some(dict) = doc.dict(&object) else { continue };
        let (x0, y0, pw, ph) = match boxes.get(at).map(|b| b[1]) {
            Some([cx0, cy0, cx1, cy1]) if cx1 > cx0 && cy1 > cy0 => (cx0, cy0, cx1 - cx0, cy1 - cy0),
            _ => (0.0, 0.0, 612.0, 792.0),
        };
        // fit inside the margins, never stretched, never cropped
        let scale = ((width - 2.0 * margin) / pw).min((height - 2.0 * margin) / ph);
        let scale = if scale.is_finite() && scale > 0.0 { scale } else { 1.0 };
        let tx = (width - pw * scale) / 2.0 - x0 * scale;
        let ty = (height - ph * scale) / 2.0 - y0 * scale;
        let before = format!("q\n{scale:.6} 0 0 {scale:.6} {tx:.6} {ty:.6} cm\n").into_bytes();
        let after = b"\nQ".to_vec();
        let open = doc.add(Object::Stream(Stream::flate(Dict::new(), &before)));
        let close = doc.add(Object::Stream(Stream::flate(Dict::new(), &after)));
        // The page's own content, taken as it is stored: a page keeps its content in a stream the
        // page points at, and resolving that reference here would hand back the stream itself,
        // which cannot be put back in the page's `/Contents` — the page would be left with the
        // wrapper alone and draw nothing (a fitted photo came out a blank sheet).
        let old = dict.get(b"Contents").cloned();
        let mut contents: Vec<Object> = vec![Object::Ref(open)];
        match old {
            Some(Object::Array(items)) => contents.extend(items),
            Some(r @ Object::Ref(_)) => contents.push(r),
            _ => {}
        }
        contents.push(Object::Ref(close));
        let sheet = Object::Array(vec![0.into(), 0.into(), Object::Real(width), Object::Real(height)]);
        doc.update_dict(page.obj, |d| {
            d.set(b"Contents".to_vec(), Object::Array(contents));
            d.set(b"MediaBox".to_vec(), sheet.clone());
            // a CropBox narrower than the new sheet would cut the fitted page
            d.set(b"CropBox".to_vec(), sheet);
        })?;
    }
    Ok(())
}
