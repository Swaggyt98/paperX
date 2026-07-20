package com.paperx.qa;

import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class QaAnswerService {
    private final QaSessionService sessionService;
    private final QaRepository repository;
    private final AiAgentClient agentClient;
    private final ResponseValidator responseValidator;

    public QaAnswerService(QaSessionService sessionService, QaRepository repository, AiAgentClient agentClient) {
        this.sessionService = sessionService;
        this.repository = repository;
        this.agentClient = agentClient;
        this.responseValidator = new ResponseValidator();
    }

    public QaAnswerResponse answer(String username, Long sessionId, SubmitQuestionRequest request) {
        QaSessionAccess session = sessionService.requireOwned(username, sessionId);
        Long userMessageId = repository.insertUserMessage(sessionId, request.question());
        try {
            AiAgentResponse ai = agentClient.answer(new AiAgentRequest(
                    sessionId, session.knowledgeBaseId(), request.question(), request.answerMode()));
            responseValidator.validate(ai);
            if (ai.isRefused()) {
                return repository.saveRefusal(session, userMessageId, request, ai);
            }
            List<ValidatedCitation> citations = repository.validateCitationSources(
                    session.knowledgeBaseId(), ai.citations());
            return repository.saveAnswered(session, userMessageId, request, ai, citations);
        } catch (QaModelFailedException exception) {
            repository.saveFailure(session, request, "QA_MODEL_FAILED");
            throw exception;
        } catch (QaResponseInvalidException exception) {
            repository.saveFailure(session, request, "QA_RESPONSE_INVALID");
            throw exception;
        }
    }

    public static final class ResponseValidator {
        public void validate(AiAgentResponse response) {
            if (response == null || response.retrieval() == null
                    || response.retrieval().chunkIds() == null
                    || !Integer.valueOf(8).equals(response.retrieval().topK())
                    || !Boolean.FALSE.equals(response.retrieval().fallbackUsed())
                    || response.answer() == null
                    || response.uncertainty() == null
                    || response.citations() == null
                    || response.retrievedPapers() == null
                    || response.missingEvidence() == null
                    || response.suggestedPaperDirections() == null) {
                throw new QaResponseInvalidException();
            }
            if (response.isRefused()) {
                validateRefusal(response);
                return;
            }
            if (!"ANSWERED".equals(response.status())) {
                throw new QaResponseInvalidException();
            }
            validateAnswer(response);
        }

        private void validateRefusal(AiAgentResponse response) {
            if (!"QA_EVIDENCE_NOT_FOUND".equals(response.errorCode())
                    || response.evidenceLevel() != null
                    || !response.citations().isEmpty()) {
                throw new QaResponseInvalidException();
            }
            validateRetrievedPapers(response.retrievedPapers());
        }

        private void validateAnswer(AiAgentResponse response) {
            if (response.citations().isEmpty()
                    || response.evidenceLevel() == null
                    || !Set.of("HIGH", "MEDIUM", "LOW").contains(response.evidenceLevel())
                    || response.errorCode() != null) {
                throw new QaResponseInvalidException();
            }
            Set<String> labels = new HashSet<>();
            for (AiAgentResponse.Citation citation : response.citations()) {
                if (citation == null || citation.label() == null || citation.label().isBlank()
                        || citation.chunkId() == null || citation.chunkId().isBlank()
                        || citation.paperId() == null || citation.paperId() <= 0
                        || citation.paragraphId() == null || citation.paragraphId() <= 0
                        || citation.supportClaim() == null || citation.supportClaim().isBlank()
                        || !labels.add(citation.label())
                        || !response.retrieval().chunkIds().contains(citation.chunkId())) {
                    throw new QaResponseInvalidException();
                }
            }
            String conclusion = conclusion(response.answer());
            if (labels.stream().noneMatch(label -> conclusion.contains("[" + label + "]"))) {
                throw new QaResponseInvalidException();
            }
            validateRetrievedPapers(response.retrievedPapers());
        }

        private String conclusion(String answer) {
            int start = answer.indexOf("## 结论");
            if (start < 0) {
                start = answer.indexOf("## Conclusion");
            }
            int contentStart = start < 0 ? -1 : answer.indexOf('\n', start);
            if (contentStart < 0) {
                throw new QaResponseInvalidException();
            }
            int end = answer.indexOf("\n## ", contentStart + 1);
            return answer.substring(contentStart + 1, end < 0 ? answer.length() : end);
        }

        private void validateRetrievedPapers(List<AiAgentResponse.RetrievedPaper> papers) {
            if (papers.stream().anyMatch(paper -> paper == null || paper.paperId() == null
                    || paper.paperId() <= 0 || paper.score() == null)) {
                throw new QaResponseInvalidException();
            }
        }
    }
}
