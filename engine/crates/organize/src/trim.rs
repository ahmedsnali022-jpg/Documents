//! Trimming the white margin off a page: how much of the margin to keep, and how little a page may
//! ever be cut to.
//!
//! The measurement itself is the renderer's (`pdfcraft_render::ink::ink_bounds`); this turns a
//! page's size and its ink into the rectangle to keep, in view space (points from the displayed
//! page's top-left, y down), or `None` when the page is to be left alone.

/// How much margin to keep around the ink.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum TrimLevel {
    /// Generous: the page still reads like a page.
    Light,
    /// The default.
    Medium,
    /// Tight.
    Strong,
    /// A hair of margin: the ink and the safety pad, nothing else.
    Content,
}

/// Kept around the ink at every level, even `Content`: an anti-aliased edge, faint ink and a
/// hairline reach a little past where a measure can see them, and a cut hairline is a lost line.
pub const SAFETY_PAD: f32 = 3.0;

/// No trim leaves a page smaller than this, in points…
const MIN_SIDE: f32 = 24.0;
/// …nor smaller than this share of its own side: a page cropped to a speck is a page lost.
const MIN_SHARE: f32 = 0.08;

/// A page whose ink already fills this much of it is tight, and is left as it is.
const ALREADY_TIGHT: f32 = 0.985;

impl TrimLevel {
    pub fn from_name(s: &str) -> Option<Self> {
        let s = s.trim().to_ascii_lowercase().replace(['_', '-'], " ");
        match s.split_whitespace().collect::<Vec<_>>().join(" ").as_str() {
            "light" => Some(Self::Light),
            "medium" | "normal" => Some(Self::Medium),
            "strong" => Some(Self::Strong),
            "content" | "content only" | "tight" => Some(Self::Content),
            _ => None,
        }
    }

    pub fn name(self) -> &'static str {
        match self {
            Self::Light => "light",
            Self::Medium => "medium",
            Self::Strong => "strong",
            Self::Content => "content",
        }
    }

    /// Every level, in the order an interface offers them.
    pub fn all() -> [Self; 4] {
        [Self::Light, Self::Medium, Self::Strong, Self::Content]
    }

    /// The margin this level keeps around the ink on a page whose shorter side is `side` points:
    /// a share of the page, kept within a range that suits both a poster and a business card.
    pub fn pad(self, side: f32) -> f32 {
        let side = side.max(1.0);
        let (share, low, high) = match self {
            Self::Light => (0.06, 12.0, 60.0),
            Self::Medium => (0.03, 7.0, 32.0),
            Self::Strong => (0.015, 4.0, 16.0),
            Self::Content => (0.0, 0.0, 0.0),
        };
        (side * share).clamp(low, high)
    }
}

/// The rectangle to keep on a page `size` = (width, height) points whose ink is `ink`, or `None`
/// to leave the page as it is: nothing painted on it, ink already filling it, or a size or a
/// measurement that cannot be trusted.
pub fn trimmed(level: TrimLevel, size: (f32, f32), ink: Option<[f32; 4]>) -> Option<[f32; 4]> {
    let (w, h) = size;
    if !(w.is_finite() && h.is_finite()) || w <= 1.0 || h <= 1.0 {
        return None;
    }
    let ink = ink?;
    if !ink.iter().all(|v| v.is_finite()) {
        return None;
    }
    let pad = level.pad(w.min(h)) + SAFETY_PAD;
    let mut r = [(ink[0] - pad).max(0.0), (ink[1] - pad).max(0.0), (ink[2] + pad).min(w), (ink[3] + pad).min(h)];
    // Never to nothing: a page grows about the ink's middle until it is worth keeping.
    for (at, side) in [(0usize, w), (1, h)] {
        let min = (side * MIN_SHARE).max(MIN_SIDE).min(side);
        if r[at + 2] - r[at] < min {
            let mid = (r[at] + r[at + 2]) / 2.0;
            r[at] = (mid - min / 2.0).clamp(0.0, side - min);
            r[at + 2] = r[at] + min;
        }
    }
    if !(r[2] > r[0] && r[3] > r[1]) {
        return None;
    }
    if (r[2] - r[0]) * (r[3] - r[1]) >= ALREADY_TIGHT * w * h {
        return None;
    }
    Some(r)
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A 200 × 300 page with a line of text across the middle.
    const PAGE: (f32, f32) = (200.0, 300.0);
    const INK: [f32; 4] = [40.0, 140.0, 160.0, 155.0];

    #[test]
    fn levels_keep_less_margin_as_they_get_stronger() {
        let pads: Vec<f32> = TrimLevel::all().iter().map(|l| l.pad(200.0)).collect();
        assert!(pads[0] > pads[1] && pads[1] > pads[2] && pads[2] > pads[3], "{pads:?}");
        assert_eq!(pads[3], 0.0, "content only keeps the safety pad alone");
        assert_eq!(TrimLevel::from_name("Content only"), Some(TrimLevel::Content));
        assert_eq!(TrimLevel::from_name("strong"), Some(TrimLevel::Strong));
        assert_eq!(TrimLevel::from_name("softer"), None);
    }

    #[test]
    fn a_line_across_the_middle_trims_to_itself_and_its_pad() {
        let r = trimmed(TrimLevel::Medium, PAGE, Some(INK)).expect("a line in the middle trims");
        let pad = TrimLevel::Medium.pad(200.0) + SAFETY_PAD;
        assert!((r[0] - (INK[0] - pad)).abs() < 0.01, "{r:?}");
        assert!((r[3] - (INK[3] + pad)).abs() < 0.01, "{r:?}");
        // the kept rectangle contains the ink, always
        assert!(r[0] <= INK[0] && r[1] <= INK[1] && r[2] >= INK[2] && r[3] >= INK[3], "{r:?}");
    }

    #[test]
    fn a_page_with_no_ink_is_left_alone() {
        assert_eq!(trimmed(TrimLevel::Medium, PAGE, None), None);
    }

    #[test]
    fn a_page_whose_ink_fills_it_is_left_alone() {
        assert_eq!(trimmed(TrimLevel::Medium, PAGE, Some([0.0, 0.0, 200.0, 300.0])), None);
        // and one a hair short of filling it
        assert_eq!(trimmed(TrimLevel::Light, PAGE, Some([0.2, 0.2, 199.8, 299.8])), None);
    }

    #[test]
    fn a_speck_in_the_middle_keeps_a_page_worth_keeping() {
        let r = trimmed(TrimLevel::Content, (1000.0, 1000.0), Some([500.0, 500.0, 502.0, 502.0])).expect("trims");
        assert!(r[2] - r[0] >= 24.0 && r[3] - r[1] >= 24.0, "never a speck: {r:?}");
        assert!(r[2] - r[0] <= 1000.0 * 0.08 + 0.01 && r[3] - r[1] <= 1000.0 * 0.08 + 0.01, "{r:?}");
        // and it is centred on the ink
        assert!(((r[0] + r[2]) / 2.0 - 501.0).abs() < 0.01, "{r:?}");
    }

    #[test]
    fn the_kept_rectangle_never_leaves_the_page() {
        for ink in [[-20.0, -20.0, 220.0, 320.0], [0.0, 290.0, 5.0, 300.0], [195.0, 0.0, 200.0, 6.0]] {
            if let Some(r) = trimmed(TrimLevel::Light, PAGE, Some(ink)) {
                assert!(r[0] >= 0.0 && r[1] >= 0.0 && r[2] <= PAGE.0 && r[3] <= PAGE.1, "{ink:?} → {r:?}");
                assert!(r[2] > r[0] && r[3] > r[1], "{ink:?} → {r:?}");
            }
        }
    }

    #[test]
    fn a_size_that_cannot_be_trusted_is_left_alone() {
        assert_eq!(trimmed(TrimLevel::Medium, (0.0, 300.0), Some(INK)), None);
        assert_eq!(trimmed(TrimLevel::Medium, (f32::NAN, 300.0), Some(INK)), None);
        assert_eq!(trimmed(TrimLevel::Medium, PAGE, Some([f32::NAN, 0.0, 1.0, 1.0])), None);
    }
}
