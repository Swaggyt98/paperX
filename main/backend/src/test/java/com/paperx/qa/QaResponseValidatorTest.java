package com.paperx.qa;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QaResponseValidatorTest {
    private final QaAnswerService.ResponseValidator validator = new QaAnswerService.ResponseValidator();

    @Test
    void rejectsInvalidAnsweredStructureLabelsMarkersAndBoundedFields() {
        AiAgentResponse valid = answered();
        List<AiAgentResponse> invalid = List.of(
                copy(valid, " ", valid.citations(), valid.retrievedPapers(), valid.uncertainty(), valid.retrieval()),
                copy(valid, valid.answer(), valid.citations(), valid.retrievedPapers(), " ", valid.retrieval()),
                copy(valid, "## 结论\nClaim [C1]", valid.citations(), valid.retrievedPapers(), valid.uncertainty(), valid.retrieval()),
                copy(valid, valid.answer().replaceFirst("## 依据", "## 建议补充阅读"), valid.citations(),
                        valid.retrievedPapers(), valid.uncertainty(), valid.retrieval()),
                copy(valid, valid.answer().replace("[C1]", "[C2]"),
                        List.of(citation("C2", "chunk-1", 4001L, 7001L)), valid.retrievedPapers(),
                        valid.uncertainty(), valid.retrieval()),
                copy(valid, valid.answer().replace("[C1]", ""), valid.citations(), valid.retrievedPapers(),
                        valid.uncertainty(), valid.retrieval()),
                copy(valid, valid.answer() + " [C2]", valid.citations(), valid.retrievedPapers(),
                        valid.uncertainty(), valid.retrieval()),
                copy(valid, valid.answer(), List.of(citation("C".repeat(21), "chunk-1", 4001L, 7001L)),
                        valid.retrievedPapers(), valid.uncertainty(), valid.retrieval()),
                copy(valid, valid.answer(), valid.citations(), valid.retrievedPapers(), "u".repeat(2001), valid.retrieval())
        );
        invalid.forEach(response -> assertThatThrownBy(() -> validator.validate(response))
                .isInstanceOf(QaResponseInvalidException.class));
    }

    @Test
    void rejectsInvalidRetrievedPapersAndRetrievalMappings() {
        AiAgentResponse valid = answered();
        List<AiAgentResponse.RetrievedPaper> sixPapers = new ArrayList<>();
        for (long id = 1; id <= 6; id++) {
            sixPapers.add(new AiAgentResponse.RetrievedPaper(id, 0.5));
        }
        List<AiAgentResponse> invalid = List.of(
                copy(valid, valid.answer(), valid.citations(),
                        List.of(new AiAgentResponse.RetrievedPaper(4001L, 0.8), new AiAgentResponse.RetrievedPaper(4001L, 0.7)),
                        valid.uncertainty(), valid.retrieval()),
                copy(valid, valid.answer(), valid.citations(), sixPapers, valid.uncertainty(), valid.retrieval()),
                copy(valid, valid.answer(), valid.citations(),
                        List.of(new AiAgentResponse.RetrievedPaper(4001L, Double.NaN)), valid.uncertainty(), valid.retrieval()),
                copy(valid, valid.answer(), valid.citations(), valid.retrievedPapers(), valid.uncertainty(),
                        new AiAgentResponse.Retrieval(List.of("chunk-1"), List.of(), 8, false)),
                copy(valid, valid.answer(), valid.citations(), valid.retrievedPapers(), valid.uncertainty(),
                        new AiAgentResponse.Retrieval(List.of("chunk-1"), List.of(
                                hit("other", 4001L, 7001L)), 8, false)),
                copy(valid, valid.answer(), valid.citations(), valid.retrievedPapers(), valid.uncertainty(),
                        new AiAgentResponse.Retrieval(List.of("chunk-1", "chunk-1"), List.of(
                                hit("chunk-1", 4001L, 7001L), hit("chunk-1", 4001L, 7001L)), 8, false)),
                copy(valid, valid.answer(), valid.citations(), valid.retrievedPapers(), valid.uncertainty(),
                        new AiAgentResponse.Retrieval(List.of("chunk-1"), List.of(
                                new AiAgentResponse.RetrievalHit("chunk-1", 4001L, List.of())), 8, false))
        );
        invalid.forEach(response -> assertThatThrownBy(() -> validator.validate(response))
                .isInstanceOf(QaResponseInvalidException.class));
    }

    @Test
    void rejectsCitationWhosePaperOrParagraphIsNotInItsChunkMapping() {
        AiAgentResponse valid = answered();
        AiAgentResponse wrongPaper = copy(valid, valid.answer(),
                List.of(citation("C1", "chunk-1", 4002L, 7001L)), valid.retrievedPapers(),
                valid.uncertainty(), valid.retrieval());
        AiAgentResponse wrongParagraph = copy(valid, valid.answer(),
                List.of(citation("C1", "chunk-1", 4001L, 7003L)), valid.retrievedPapers(),
                valid.uncertainty(), valid.retrieval());
        assertThatThrownBy(() -> validator.validate(wrongPaper)).isInstanceOf(QaResponseInvalidException.class);
        assertThatThrownBy(() -> validator.validate(wrongParagraph)).isInstanceOf(QaResponseInvalidException.class);
    }

    @Test
    void rejectsIncompleteRefusalContract() {
        AiAgentResponse valid = refused();
        AiAgentResponse noMissing = new AiAgentResponse(valid.status(), valid.answer(), valid.citations(), null,
                valid.retrievedPapers(), valid.uncertainty(), valid.errorCode(), List.of(),
                valid.suggestedPaperDirections(), valid.retrieval());
        AiAgentResponse blankDirection = new AiAgentResponse(valid.status(), valid.answer(), valid.citations(), null,
                valid.retrievedPapers(), valid.uncertainty(), valid.errorCode(), valid.missingEvidence(),
                List.of(" "), valid.retrieval());
        assertThatThrownBy(() -> validator.validate(noMissing)).isInstanceOf(QaResponseInvalidException.class);
        assertThatThrownBy(() -> validator.validate(blankDirection)).isInstanceOf(QaResponseInvalidException.class);
    }

    @Test
    void rejectsExtraTopLevelHeadingAndDuplicateCitedChunk() {
        AiAgentResponse valid = answered();
        AiAgentResponse extraHeading = copy(valid, valid.answer() + "\n\n## Extra\nUnexpected",
                valid.citations(), valid.retrievedPapers(), valid.uncertainty(), valid.retrieval());
        String twoMarkerAnswer = valid.answer().replace("Evidence [C1]", "Evidence [C1] [C2]");
        AiAgentResponse duplicateChunk = copy(valid, twoMarkerAnswer, List.of(
                        citation("C1", "chunk-1", 4001L, 7001L),
                        citation("C2", "chunk-1", 4001L, 7001L)),
                valid.retrievedPapers(), valid.uncertainty(), valid.retrieval());

        assertThatThrownBy(() -> validator.validate(extraHeading)).isInstanceOf(QaResponseInvalidException.class);
        assertThatThrownBy(() -> validator.validate(duplicateChunk)).isInstanceOf(QaResponseInvalidException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"## 结论", "## 依据", "## 引用来源", "## 建议补充阅读", "## 未找到证据的部分"})
    void rejectsEmptyRequiredSection(String heading) {
        AiAgentResponse valid = answered();
        AiAgentResponse emptySection = copy(valid, blankSection(valid.answer(), heading), valid.citations(),
                valid.retrievedPapers(), valid.uncertainty(), valid.retrieval());

        assertThatThrownBy(() -> validator.validate(emptySection)).isInstanceOf(QaResponseInvalidException.class);
    }

    @Test
    void rejectsRefusalContainingCitationMarker() {
        AiAgentResponse valid = refused();
        AiAgentResponse marked = new AiAgentResponse(valid.status(), valid.answer() + " [C1]", valid.citations(), null,
                valid.retrievedPapers(), valid.uncertainty(), valid.errorCode(), valid.missingEvidence(),
                valid.suggestedPaperDirections(), valid.retrieval());

        assertThatThrownBy(() -> validator.validate(marked)).isInstanceOf(QaResponseInvalidException.class);
    }

    private AiAgentResponse answered() {
        return new AiAgentResponse("ANSWERED", answer("C1"), List.of(citation("C1", "chunk-1", 4001L, 7001L)),
                "HIGH", List.of(new AiAgentResponse.RetrievedPaper(4001L, 0.82)), "Limited.", null,
                List.of(), List.of(), new AiAgentResponse.Retrieval(List.of("chunk-1"),
                List.of(hit("chunk-1", 4001L, 7001L)), 8, false));
    }

    private AiAgentResponse refused() {
        return new AiAgentResponse("REFUSED", "No direct evidence.", List.of(), null,
                List.of(new AiAgentResponse.RetrievedPaper(4001L, 0.82)), "Unsupported.",
                "QA_EVIDENCE_NOT_FOUND", List.of("Direct evidence"), List.of("Add papers"),
                new AiAgentResponse.Retrieval(List.of("chunk-1"),
                        List.of(hit("chunk-1", 4001L, 7001L)), 8, false));
    }

    private AiAgentResponse copy(AiAgentResponse source, String answer, List<AiAgentResponse.Citation> citations,
                                 List<AiAgentResponse.RetrievedPaper> papers, String uncertainty,
                                 AiAgentResponse.Retrieval retrieval) {
        return new AiAgentResponse(source.status(), answer, citations, source.evidenceLevel(), papers, uncertainty,
                source.errorCode(), source.missingEvidence(), source.suggestedPaperDirections(), retrieval);
    }

    private AiAgentResponse.Citation citation(String label, String chunk, long paper, long paragraph) {
        return new AiAgentResponse.Citation(label, chunk, paper, paragraph, 3, "ignored", "Claim");
    }

    private AiAgentResponse.RetrievalHit hit(String chunk, long paper, Long... paragraphs) {
        return new AiAgentResponse.RetrievalHit(chunk, paper, List.of(paragraphs));
    }

    private String answer(String label) {
        return "## 结论\nClaim [" + label + "]\n\n## 依据\nEvidence [" + label + "]\n\n"
                + "## 引用来源\n- [" + label + "]\n\n## 建议补充阅读\n- More\n\n## 未找到证据的部分\n- None";
    }

    private String blankSection(String answer, String heading) {
        int bodyStart = answer.indexOf('\n', answer.indexOf(heading)) + 1;
        int nextHeading = answer.indexOf("\n## ", bodyStart);
        return answer.substring(0, bodyStart) + " \n" + (nextHeading < 0 ? "" : answer.substring(nextHeading + 1));
    }
}
