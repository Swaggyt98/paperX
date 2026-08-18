package com.paperx.paper;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Callback DTOs that mirror the Python {@code DocumentParseResult} shape produced
 * by the Docling main path. {@link PaperParseResultDto} extends the legacy
 * {@code PaperParseCallbackRequest} envelope with optional artefact lists and the
 * Docling-emitted provenance fields (parserUsed, parserQualityWarnings,
 * tablesConfidence, formulaExtractionRate, fileEtag). {@code @JsonIgnoreProperties}
 * keeps the callback forward-compatible — older AI worker builds that only send
 * the legacy {@code pages + paragraphs} payload are still parseable.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public final class PaperParseCallbackDtos {
    private PaperParseCallbackDtos() {
    }

    /**
     * Full parse result. {@code parserUsed} defaults to {@code DOCLING} when the
     * AI worker omits it (matches the v2 main-path contract); the other artefact
     * fields default to {@code null} so legacy callers do not break.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PaperParseResultDto(
            int pageCount,
            int paragraphCount,
            List<?> pages,
            List<?> paragraphs,
            String parseQuality,
            List<ParsedTableDto> tables,
            List<ParsedFormulaDto> formulas,
            List<ParsedFigureDto> figures,
            String parserUsed,
            List<String> parserQualityWarnings,
            Double tablesConfidence,
            Double formulaExtractionRate,
            String fileEtag
    ) {
        public PaperParseResultDto {
            if (parserUsed == null) {
                parserUsed = "DOCLING";
            }
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ParsedTableDto(
            int tableNo,
            String caption,
            int pageNo,
            List<Double> bbox,
            List<List<String>> rows
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ParsedFormulaDto(
            int formulaNo,
            int pageNo,
            List<Double> bbox,
            String latex,
            String displayMode
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ParsedFigureDto(
            int figureNo,
            String caption,
            int pageNo,
            List<Double> bbox
    ) {
    }
}
