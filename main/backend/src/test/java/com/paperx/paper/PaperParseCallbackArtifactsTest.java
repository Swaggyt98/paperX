package com.paperx.paper;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PaperParseCallbackArtifactsTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void parsesArtifactsPayload() throws Exception {
        String json = """
        {
          "pages": [], "paragraphs": [], "pageCount": 0, "paragraphCount": 0,
          "parseQuality": "OK", "parserUsed": "DOCLING",
          "tables": [{"tableNo": 1, "caption": "Table 1", "pageNo": 1,
                      "bbox": [0,0,100,80], "rows": [["a","b"]]}],
          "figures": [{"figureNo": 2, "caption": "Fig 2", "pageNo": 1, "bbox": [0,0,1,1]}],
          "formulas": [{"formulaNo": 3, "pageNo": 1, "bbox": [0,0,1,1], "latex": "x^2", "displayMode": "display"}],
          "tablesConfidence": 0.9,
          "formulaExtractionRate": 0.75,
          "parserQualityWarnings": ["warn-1"],
          "fileEtag": "abc"
        }
        """;
        PaperParseCallbackDtos.PaperParseResultDto dto =
                objectMapper.readValue(json, PaperParseCallbackDtos.PaperParseResultDto.class);
        assertThat(dto.parserUsed()).isEqualTo("DOCLING");
        assertThat(dto.fileEtag()).isEqualTo("abc");
        assertThat(dto.tables()).hasSize(1);
        assertThat(dto.tables().get(0).rows()).containsExactly(List.of("a", "b"));
        assertThat(dto.figures()).hasSize(1);
        assertThat(dto.figures().get(0).bbox()).containsExactly(0.0, 0.0, 1.0, 1.0);
        assertThat(dto.formulas()).hasSize(1);
        assertThat(dto.formulas().get(0).latex()).isEqualTo("x^2");
        assertThat(dto.tablesConfidence()).isEqualTo(0.9);
        assertThat(dto.formulaExtractionRate()).isEqualTo(0.75);
        assertThat(dto.parserQualityWarnings()).containsExactly("warn-1");
    }

    @Test
    void missingArtifactsAreOptional() throws Exception {
        String json = """
        {"pages": [], "paragraphs": [], "pageCount": 0, "paragraphCount": 0, "parseQuality": "OK"}
        """;
        PaperParseCallbackDtos.PaperParseResultDto dto =
                objectMapper.readValue(json, PaperParseCallbackDtos.PaperParseResultDto.class);
        assertThat(dto.tables()).isNull();
        assertThat(dto.figures()).isNull();
        assertThat(dto.formulas()).isNull();
        assertThat(dto.parserUsed()).isEqualTo("DOCLING");
        assertThat(dto.fileEtag()).isNull();
        assertThat(dto.tablesConfidence()).isNull();
        assertThat(dto.formulaExtractionRate()).isNull();
        assertThat(dto.parserQualityWarnings()).isNull();
    }
}
