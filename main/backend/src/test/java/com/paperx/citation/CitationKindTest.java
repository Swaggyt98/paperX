package com.paperx.citation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CitationKindTest {

    @Test
    void enumHasFourValues() {
        assertThat(CitationKind.values())
                .extracting(Enum::name)
                .containsExactly("PARAGRAPH", "TABLE", "FIGURE", "FORMULA");
    }

    @Test
    void defaultIsParagraph() {
        assertThat(CitationKind.DEFAULT).isEqualTo(CitationKind.PARAGRAPH);
    }

    @Test
    void parseAcceptsUppercaseNames() {
        assertThat(CitationKind.parse("TABLE")).isEqualTo(CitationKind.TABLE);
        assertThat(CitationKind.parse("FIGURE")).isEqualTo(CitationKind.FIGURE);
        assertThat(CitationKind.parse("FORMULA")).isEqualTo(CitationKind.FORMULA);
        assertThat(CitationKind.parse("paragraph")).isEqualTo(CitationKind.PARAGRAPH);
    }

    @Test
    void parseFallsBackToDefaultOnUnknown() {
        assertThat(CitationKind.parse(null)).isEqualTo(CitationKind.PARAGRAPH);
        assertThat(CitationKind.parse("")).isEqualTo(CitationKind.PARAGRAPH);
        assertThat(CitationKind.parse("   ")).isEqualTo(CitationKind.PARAGRAPH);
        assertThat(CitationKind.parse("not-a-kind")).isEqualTo(CitationKind.PARAGRAPH);
    }
}
