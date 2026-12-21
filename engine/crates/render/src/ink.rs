//! Where a page's content actually is: the union of every mark the renderer paints — glyphs,
//! images, vector drawing and annotations — found from one low-detail render of the page.
//!
//! Trimming a page's white margin reads this and moves the page's box, so the page's text stays
//! text and nothing is rasterised. Paper is not content: a page whose ink stops an inch from the
//! edge measures an inch in.

use crate::{PageRenderer, RenderRequest};

/// A pixel is paper when every channel is at least this: white, and the near-white a rasteriser
/// leaves along an anti-aliased edge or a scan's own ringing.
const PAPER: u8 = 246;

/// A pixel fainter than this is not painted at all (a transparent page's untouched area).
const CLEAR: u8 = 8;

/// Device pixels per point the measurement renders at. Ink is found to a point and a trim keeps a
/// safety pad wider than that, so a finer render only costs time.
pub const MEASURE_SCALE: f32 = 1.0;

/// A page's ink in points from its top-left as displayed (`[left, top, right, bottom]`, y down),
/// or `None` when nothing is painted on it. `Err` only when the page could not be rendered.
pub fn ink_bounds(renderer: &mut PageRenderer, page: usize) -> Result<Option<[f32; 4]>, String> {
    let shot = renderer.render(RenderRequest { page, scale: MEASURE_SCALE, ..Default::default() });
    if let Some(error) = shot.error {
        return Err(error);
    }
    if shot.width == 0 || shot.height == 0 {
        return Ok(None);
    }
    let (mut left, mut top, mut right, mut bottom) = (shot.width, shot.height, 0u32, 0u32);
    for (i, px) in shot.rgba.as_chunks::<4>().0.iter().enumerate() {
        if px[3] < CLEAR || (px[0] >= PAPER && px[1] >= PAPER && px[2] >= PAPER) {
            continue;
        }
        let (x, y) = (i as u32 % shot.width, i as u32 / shot.width);
        left = left.min(x);
        top = top.min(y);
        right = right.max(x + 1);
        bottom = bottom.max(y + 1);
    }
    if right <= left || bottom <= top {
        return Ok(None);
    }
    let s = MEASURE_SCALE;
    Ok(Some([left as f32 / s, top as f32 / s, right as f32 / s, bottom as f32 / s]))
}
