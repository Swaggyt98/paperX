package com.paperx.paper;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Persists the Docling-extracted artefacts that arrive on the parse callback.
 *
 * <p>The repository is the only writer of {@code paper_figures},
 * {@code paper_tables} and {@code paper_formulas}. It replaces the row set
 * atomically per paper so re-parse callbacks overwrite cleanly. {@code
 * paper_paragraphs.parsed_by} is touched last and only when the callback
 * supplies a non-null {@code parserUsed}, so callers that pass
 * {@code parserUsed = null} (e.g. legacy fallback workers) preserve the
 * previously recorded parser.
 */
@Repository
public class PaperParsedArtifactsRepository {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public PaperParsedArtifactsRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * Replace all artefacts for a paper and stamp the parser on the paragraphs.
     *
     * @param paperId the paper that owns the artefacts
     * @param dto     parsed result DTO; null list members mean "no artefacts"
     */
    @Transactional
    public void replaceForPaper(long paperId, PaperParseCallbackDtos.PaperParseResultDto dto) {
        jdbcTemplate.update("delete from paper_figures where paper_id = ?", paperId);
        jdbcTemplate.update("delete from paper_tables where paper_id = ?", paperId);
        jdbcTemplate.update("delete from paper_formulas where paper_id = ?", paperId);

        if (dto.figures() != null) {
            for (PaperParseCallbackDtos.ParsedFigureDto f : dto.figures()) {
                jdbcTemplate.update(
                        """
                                insert into paper_figures
                                (paper_id, figure_no, caption, page_no, bbox_json)
                                values (?, ?, ?, ?, cast(? as json))
                                """,
                        paperId,
                        f.figureNo(),
                        f.caption(),
                        f.pageNo(),
                        writeBboxJson(f.bbox())
                );
            }
        }

        if (dto.tables() != null) {
            for (PaperParseCallbackDtos.ParsedTableDto t : dto.tables()) {
                jdbcTemplate.update(
                        """
                                insert into paper_tables
                                (paper_id, table_no, caption, page_no, bbox_json, rows_json)
                                values (?, ?, ?, ?, cast(? as json), ?)
                                """,
                        paperId,
                        t.tableNo(),
                        t.caption(),
                        t.pageNo(),
                        writeBboxJson(t.bbox()),
                        writeRowsJson(t.rows())
                );
            }
        }

        if (dto.formulas() != null) {
            for (PaperParseCallbackDtos.ParsedFormulaDto f : dto.formulas()) {
                jdbcTemplate.update(
                        """
                                insert into paper_formulas
                                (paper_id, formula_no, page_no, bbox_json, latex, display_mode)
                                values (?, ?, ?, cast(? as json), ?, ?)
                                """,
                        paperId,
                        f.formulaNo(),
                        f.pageNo(),
                        writeBboxJson(f.bbox()),
                        f.latex(),
                        normalizeDisplayMode(f.displayMode())
                );
            }
        }

        if (dto.parserUsed() != null) {
            jdbcTemplate.update(
                    """
                            update paper_paragraphs
                            set parsed_by = coalesce(?, parsed_by)
                            where paper_id = ?
                            """,
                    dto.parserUsed(),
                    paperId
            );
        }
    }

    private String writeBboxJson(List<Double> bbox) {
        if (bbox == null) {
            return "[]";
        }
        try {
            return objectMapper.writeValueAsString(bbox);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialise bbox.", ex);
        }
    }

    private String writeRowsJson(List<List<String>> rows) {
        if (rows == null) {
            return "[]";
        }
        try {
            return objectMapper.writeValueAsString(rows);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialise table rows.", ex);
        }
    }

    private static String normalizeDisplayMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return "display";
        }
        String trimmed = mode.trim();
        return "display".equals(trimmed) || "inline".equals(trimmed) ? trimmed : "display";
    }
}
