package com.paperx.citation;

/**
 * Citation target kinds. The enum is the canonical contract between the QA
 * pipeline, the citation persistence layer, and the frontend card renderer.
 *
 * <ul>
 *   <li>{@link #PARAGRAPH} is the default and only kind that may point at a
 *       {@code paper_paragraphs.id}.</li>
 *   <li>{@link #TABLE}, {@link #FIGURE}, {@link #FORMULA} reference rows in
 *       the matching Docling-extracted carrying table
 *       ({@code paper_tables / paper_figures / paper_formulas}) via
 *       {@code (paper_id, target_no)}.</li>
 * </ul>
 *
 * <p>Unknown / null inputs fall back to {@link #DEFAULT}.
 */
public enum CitationKind {
    PARAGRAPH,
    TABLE,
    FIGURE,
    FORMULA;

    public static final CitationKind DEFAULT = PARAGRAPH;

    public static CitationKind parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT;
        }
        try {
            return CitationKind.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return DEFAULT;
        }
    }
}
