//! A document's text as Markdown: headings where the page's own type size says so, list items
//! where the page's own bullets say so, paragraphs where the text breaks.
//!
//! Nothing is invented. A document set in one size comes out as plain paragraphs; a line is a
//! heading only when it is set larger than the document's own body text, and a line is a list item
//! only when it starts with a bullet or a number. Bold, italic and links are left out: a line's
//! weight is not the same as a run's, and guessing runs would put markup around the wrong words.

/// One line of text on a page, in reading order.
pub(crate) struct Line {
    pub text: String,
    /// The size it is set in, in points.
    pub size: f32,
    /// Its top and bottom edges in view points, y down.
    pub top: f32,
    pub bottom: f32,
}

/// A line is a heading when it is set at least this much larger than the body text…
const HEADING_RATIO: f32 = 1.15;
/// …and no larger than this many characters: a whole paragraph set large is still a paragraph.
const HEADING_MAX_CHARS: usize = 120;
/// The gaps between sizes that separate the heading levels.
const H1_RATIO: f32 = 1.6;
const H2_RATIO: f32 = 1.3;

/// The size that draws the most characters: the document's body text.
fn body_size(pages: &[Vec<Line>]) -> f32 {
    let mut by_size: Vec<(u32, usize)> = Vec::new();
    for line in pages.iter().flatten() {
        if line.text.trim().is_empty() || !line.size.is_finite() || line.size <= 0.0 {
            continue;
        }
        // a tenth of a point is as fine as a body size needs to be
        let key = (line.size * 10.0).round() as u32;
        let chars = line.text.trim().chars().count();
        match by_size.iter_mut().find(|(k, _)| *k == key) {
            Some((_, n)) => *n += chars,
            None => by_size.push((key, chars)),
        }
    }
    by_size.iter().max_by_key(|(_, n)| *n).map(|(k, _)| *k as f32 / 10.0).unwrap_or(0.0)
}

/// What a line starts with, if it starts a list item.
fn bullet_prefix(text: &str) -> Option<usize> {
    let t = text.trim_start();
    let mut chars = t.char_indices();
    if let Some((_, c)) = chars.next()
        && matches!(c, '•' | '·' | '‣' | '▪' | '◦' | '–' | '-' | '*')
    {
        let rest = &t[c.len_utf8()..];
        if rest.starts_with(' ') || rest.starts_with('\t') {
            return Some(text.len() - t.len() + c.len_utf8());
        }
    }
    // 1. 2) 3. — a number, then a full stop or a bracket, then a space
    let digits = t.chars().take_while(char::is_ascii_digit).count();
    if (1..=3).contains(&digits) {
        let after = &t[digits..];
        if (after.starts_with(". ") || after.starts_with(") ")) && !after[1..].trim().is_empty() {
            return Some(text.len() - t.len() + digits + 1);
        }
    }
    None
}

/// Whether a line ends a sentence, so the next line starts a new paragraph.
fn ends_sentence(text: &str) -> bool {
    let t = text.trim_end();
    t.ends_with('.') || t.ends_with('!') || t.ends_with('?') || t.ends_with('؟') || t.ends_with('。')
}

/// Escape what would otherwise be read as Markdown at the start of a paragraph.
fn escaped(text: &str) -> String {
    let t = text.trim();
    if t.starts_with('#') || t.starts_with('>') || t.starts_with('|') {
        format!("\\{t}")
    } else {
        t.to_string()
    }
}

/// The document as Markdown: one string, paragraphs separated by a blank line, pages separated by
/// a blank line, headings as `#`, `##` or `###`, list items as `-`.
pub(crate) fn to_markdown(pages: &[Vec<Line>]) -> String {
    let body = body_size(pages);
    let mut out = String::new();
    let mut paragraph = String::new();
    let mut previous: Option<&Line> = None;

    // Close the paragraph being built, if any.
    fn flush(out: &mut String, paragraph: &mut String) {
        if !paragraph.trim().is_empty() {
            if !out.is_empty() {
                out.push_str("\n\n");
            }
            out.push_str(paragraph.trim_end());
        }
        paragraph.clear();
    }

    for page in pages {
        for line in page {
            let text = line.text.trim();
            if text.is_empty() {
                continue;
            }
            // a line set noticeably larger than the body, and short enough to be a title
            let heading = body > 0.0
                && line.size >= body * HEADING_RATIO
                && text.chars().count() <= HEADING_MAX_CHARS
                && !text.ends_with('.')
                && !text.ends_with('،');
            if heading {
                flush(&mut out, &mut paragraph);
                let level = if line.size >= body * H1_RATIO {
                    1
                } else if line.size >= body * H2_RATIO {
                    2
                } else {
                    3
                };
                if !out.is_empty() {
                    out.push_str("\n\n");
                }
                out.push_str(&"#".repeat(level));
                out.push(' ');
                out.push_str(text);
                previous = Some(line);
                continue;
            }
            if let Some(at) = bullet_prefix(text) {
                flush(&mut out, &mut paragraph);
                if !out.is_empty() {
                    out.push_str("\n\n");
                }
                out.push_str("- ");
                out.push_str(escaped(text[at..].trim()).trim_start());
                previous = Some(line);
                continue;
            }
            // a paragraph continues unless the text says otherwise or the page leaves a gap
            let new_paragraph = match previous {
                Some(prev) => ends_sentence(&prev.text) || (line.top - prev.bottom) > 0.9 * line.size.max(1.0),
                None => true,
            };
            if new_paragraph {
                flush(&mut out, &mut paragraph);
            }
            if !paragraph.is_empty() {
                // a hyphen at the end of a line is a word broken across lines
                if paragraph.ends_with('-') {
                    paragraph.pop();
                } else {
                    paragraph.push(' ');
                }
            } else {
                paragraph.push_str(&escaped(text));
                previous = Some(line);
                continue;
            }
            paragraph.push_str(text);
            previous = Some(line);
        }
        // a page break is a paragraph break
        flush(&mut out, &mut paragraph);
        previous = None;
    }
    flush(&mut out, &mut paragraph);
    if out.is_empty() {
        return String::new();
    }
    out.push('\n');
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    fn line(text: &str, size: f32, top: f32) -> Line {
        Line { text: text.into(), size, top, bottom: top + size * 1.2 }
    }

    #[test]
    fn one_size_comes_out_as_paragraphs_and_nothing_else() {
        let page = vec![line("The first sentence runs to the edge of", 10.0, 0.0), line("the line and stops.", 10.0, 12.0), line("A new paragraph follows here.", 10.0, 30.0)];
        assert_eq!(to_markdown(&[page]), "The first sentence runs to the edge of the line and stops.\n\nA new paragraph follows here.\n");
    }

    #[test]
    fn a_larger_line_is_a_heading_and_the_body_is_not() {
        let page = vec![
            line("Quarterly report", 20.0, 0.0),
            line("Overview", 13.0, 30.0),
            line("Body text in the document's own size.", 10.0, 50.0),
        ];
        let md = to_markdown(&[page]);
        assert!(md.starts_with("# Quarterly report"), "{md}");
        assert!(md.contains("## Overview"), "{md}");
        assert!(!md.contains("# Body text"), "{md}");
    }

    #[test]
    fn a_line_larger_but_ending_a_sentence_is_not_a_heading() {
        let page = vec![line("Body text in the document's own size.", 10.0, 0.0), line("This line is larger but ends.", 12.0, 30.0)];
        let md = to_markdown(&[page]);
        assert!(!md.contains('#'), "{md}");
    }

    #[test]
    fn bullets_and_numbers_become_list_items() {
        let page = vec![
            line("Body text in the document's own size.", 10.0, 0.0),
            line("• first point", 10.0, 30.0),
            line("2. second point", 10.0, 45.0),
            line("and its continuation", 10.0, 60.0),
        ];
        let md = to_markdown(&[page]);
        assert!(md.contains("- first point"), "{md}");
        assert!(md.contains("- second point"), "{md}");
        assert!(md.contains("and its continuation"), "{md}");
    }

    #[test]
    fn a_page_break_is_a_paragraph_break() {
        let a = vec![line("End of the first page.", 10.0, 0.0)];
        let b = vec![line("Start of the second.", 10.0, 0.0)];
        assert_eq!(to_markdown(&[a, b]), "End of the first page.\n\nStart of the second.\n");
    }

    #[test]
    fn a_word_broken_across_lines_is_joined() {
        let page = vec![line("The head-", 10.0, 0.0), line("line of the page.", 10.0, 12.0)];
        assert_eq!(to_markdown(&[page]), "The headline of the page.\n");
    }

    #[test]
    fn a_markdown_character_at_the_start_of_a_paragraph_is_escaped() {
        let page = vec![line("# not a heading", 10.0, 0.0)];
        assert_eq!(to_markdown(&[page]), "\\# not a heading\n");
    }

    #[test]
    fn an_empty_document_is_empty() {
        assert_eq!(to_markdown(&[]), "");
        assert_eq!(to_markdown(&[vec![]]), "");
    }

    #[test]
    fn arabic_text_is_kept_as_it_is() {
        let page = vec![line("تقرير ربع سنوي", 20.0, 0.0), line("نص عربي في حجم النص الأساسي.", 10.0, 30.0)];
        let md = to_markdown(&[page]);
        assert!(md.starts_with("# تقرير ربع سنوي"), "{md}");
        assert!(md.contains("نص عربي"), "{md}");
    }
}
