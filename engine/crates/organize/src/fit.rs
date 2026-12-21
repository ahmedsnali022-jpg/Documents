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
    if !(width.is_finite() && height.is_finite()) || width <= 0.0 || height <= 0.0 {
        return Err(OrganizeError::NoSuchPage(0));
    }
    let margin = margin.max(0.0).min(width / 4.0).min(height / 4.0);
    for page in pages(doc)? {
        let object = doc.get(page.obj);
        let Some(dict) = doc.dict(&object) else { continue };
        let (x0, y0, pw, ph) = match dict.get(b"MediaBox").map(|o| doc.resolve(o)) {
            Some(boxed) => match &*boxed {
                Object::Array(a) if a.len() >= 4 => {
                    let at = |i: usize| doc.resolve(&a[i]).as_f64().unwrap_or(0.0);
                    let (x0, y0, x1, y1) = (at(0), at(1), at(2), at(3));
                    (x0.min(x1), y0.min(y1), (x1 - x0).abs().max(1.0), (y1 - y0).abs().max(1.0))
                }
                _ => (0.0, 0.0, 612.0, 792.0),
            },
            None => (0.0, 0.0, 612.0, 792.0),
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
        let old = dict.get(b"Contents").map(|o| doc.resolve(o));
        let mut contents: Vec<Object> = vec![Object::Ref(open)];
        match old.as_deref() {
            Some(Object::Array(items)) => contents.extend(items.iter().cloned()),
            Some(Object::Ref(r)) => contents.push(Object::Ref(*r)),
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
