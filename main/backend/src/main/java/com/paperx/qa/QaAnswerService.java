package com.paperx.qa;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.dao.DataAccessException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class QaAnswerService {
    private static final Logger logger = LoggerFactory.getLogger(QaAnswerService.class);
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
        String stage = "agent_call";
        try {
            AiAgentResponse ai = agentClient.answer(new AiAgentRequest(
                    sessionId, session.knowledgeBaseId(), request.question(), request.answerMode()));
            stage = "response_validation";
            responseValidator.validate(ai);
            stage = "session_revalidation";
            session = sessionService.requireOwned(username, sessionId);
            stage = "retrieval_source_validation";
            repository.validateRetrievalSources(session, ai.retrieval().hits());
            if (ai.isRefused()) {
                stage = "persistence";
                return repository.saveRefusal(session, userMessageId, request, ai);
            }
            stage = "citation_source_validation";
            repository.validateCitationSources(session, ai);
            stage = "persistence";
            return repository.saveAnswered(session, userMessageId, request, ai);
        } catch (QaModelFailedException exception) {
            logFailure(session, stage, "QA_MODEL_FAILED", exception);
            repository.saveFailure(session, request, "QA_MODEL_FAILED");
            throw exception;
        } catch (QaResponseInvalidException exception) {
            logFailure(session, stage, "QA_RESPONSE_INVALID", exception);
            repository.saveFailure(session, request, "QA_RESPONSE_INVALID");
            throw exception;
        } catch (DataAccessException exception) {
            logFailure(session, stage, "QA_RESPONSE_INVALID", exception);
            repository.saveFailure(session, request, "QA_RESPONSE_INVALID");
            throw new QaResponseInvalidException();
        }
    }

    private void logFailure(QaSessionAccess session, String stage, String code, Exception exception) {
        logger.warn(
                "qa_backend_failed session_id={} knowledge_base_id={} stage={} code={} error_type={}",
                session.sessionId(), session.knowledgeBaseId(), stage, code, exception.getClass().getSimpleName());
    }
    public static final class ResponseValidator {
        private static final List<String> HEADINGS = List.of(
                "## 结论", "## 依据", "## 引用来源", "## 建议补充阅读", "## 未找到证据的部分");
        private static final Pattern CITATION_MARKER = Pattern.compile("\\[C(\\d+)]");
        private static final Pattern TOP_LEVEL_HEADING = Pattern.compile("(?m)^## .*$");

        public void validate(AiAgentResponse response) {
            if (response == null || response.retrieval() == null
                    || response.retrieval().chunkIds() == null
                    || response.retrieval().hits() == null
                    || !Integer.valueOf(8).equals(response.retrieval().topK())
                    || !Boolean.FALSE.equals(response.retrieval().fallbackUsed())
                    || blank(response.answer())
                    || blank(response.uncertainty())
                    || response.uncertainty().length() > 2000
                    || response.citations() == null
                    || response.retrievedPapers() == null
                    || response.missingEvidence() == null
                    || response.suggestedPaperDirections() == null
                    || response.reviewBuckets() == null) {
                throw new QaResponseInvalidException();
            }
            Map<String, AiAgentResponse.RetrievalHit> hits = validateRetrieval(response.retrieval());
            validateRetrievedPapers(response.retrievedPapers(), hits.values());
            validateReviewBuckets(response.reviewBuckets(), hits);
            if (response.isRefused()) {
                validateRefusal(response);
                return;
            }
            if (!"ANSWERED".equals(response.status())) {
                throw new QaResponseInvalidException();
            }
            validateAnswer(response, hits);
        }

        private void validateRefusal(AiAgentResponse response) {
            if (!"QA_EVIDENCE_NOT_FOUND".equals(response.errorCode())
                    || response.evidenceLevel() != null
                    || !response.citations().isEmpty()
                    || !response.reviewBuckets().isEmpty()
                    || CITATION_MARKER.matcher(response.answer()).find()
                    || response.missingEvidence().isEmpty()
                    || response.suggestedPaperDirections().isEmpty()
                    || containsBlank(response.missingEvidence())
                    || containsBlank(response.suggestedPaperDirections())) {
                throw new QaResponseInvalidException();
            }
        }

        private void validateAnswer(
                AiAgentResponse response,
                Map<String, AiAgentResponse.RetrievalHit> hits
        ) {
            if (response.citations().isEmpty()
                    || response.evidenceLevel() == null
                    || !Set.of("HIGH", "MEDIUM", "LOW").contains(response.evidenceLevel())
                    || response.errorCode() != null
                    || !response.missingEvidence().isEmpty()
                    || !response.suggestedPaperDirections().isEmpty()) {
                throw new QaResponseInvalidException();
            }
            validateHeadings(response.answer());
            List<String> labels = new ArrayList<>();
            Set<String> chunkIds = new HashSet<>();
            for (int index = 0; index < response.citations().size(); index++) {
                AiAgentResponse.Citation citation = response.citations().get(index);
                String expectedLabel = "C" + (index + 1);
                if (citation == null || citation.label() == null || citation.label().isBlank()
                        || citation.label().length() > 20
                        || !expectedLabel.equals(citation.label())
                        || citation.chunkId() == null || citation.chunkId().isBlank()
                        || citation.paperId() == null || citation.paperId() <= 0
                        || citation.paragraphId() == null || citation.paragraphId() <= 0
                        || citation.supportClaim() == null || citation.supportClaim().isBlank()
                        || citation.supportClaim().getBytes(StandardCharsets.UTF_8).length > 65535
                        || !chunkIds.add(citation.chunkId())) {
                    throw new QaResponseInvalidException();
                }
                AiAgentResponse.RetrievalHit hit = hits.get(citation.chunkId());
                if (hit == null || !citation.paperId().equals(hit.paperId())
                        || !hit.paragraphIds().contains(citation.paragraphId())) {
                    throw new QaResponseInvalidException();
                }
                labels.add(citation.label());
            }
            String conclusion = conclusion(response.answer());
            Set<String> answerMarkers = markers(response.answer());
            if (!answerMarkers.equals(new LinkedHashSet<>(labels))
                    || labels.stream().anyMatch(label -> !response.answer().contains("[" + label + "]"))
                    || markers(conclusion).isEmpty()) {
                throw new QaResponseInvalidException();
            }
        }

        private String conclusion(String answer) {
            int contentStart = answer.indexOf('\n', HEADINGS.getFirst().length());
            if (contentStart < 0) {
                throw new QaResponseInvalidException();
            }
            int end = answer.indexOf("\n## ", contentStart + 1);
            return answer.substring(contentStart + 1, end < 0 ? answer.length() : end);
        }

        private Map<String, AiAgentResponse.RetrievalHit> validateRetrieval(AiAgentResponse.Retrieval retrieval) {
            if (retrieval.chunkIds().size() > 8 || retrieval.hits().size() > 8
                    || retrieval.chunkIds().size() != retrieval.hits().size()) {
                throw new QaResponseInvalidException();
            }
            Map<String, AiAgentResponse.RetrievalHit> hits = new LinkedHashMap<>();
            List<String> mappedIds = new ArrayList<>();
            for (AiAgentResponse.RetrievalHit hit : retrieval.hits()) {
                if (hit == null || blank(hit.chunkId()) || hit.paperId() == null || hit.paperId() <= 0
                        || hit.paragraphIds() == null || hit.paragraphIds().isEmpty()
                        || hit.paragraphIds().stream().anyMatch(id -> id == null || id <= 0)
                        || new HashSet<>(hit.paragraphIds()).size() != hit.paragraphIds().size()
                        || hits.putIfAbsent(hit.chunkId(), hit) != null) {
                    throw new QaResponseInvalidException();
                }
                mappedIds.add(hit.chunkId());
            }
            if (!retrieval.chunkIds().equals(mappedIds)
                    || retrieval.chunkIds().stream().anyMatch(ResponseValidator::blank)
                    || new HashSet<>(retrieval.chunkIds()).size() != retrieval.chunkIds().size()) {
                throw new QaResponseInvalidException();
            }
            return hits;
        }

        private void validateRetrievedPapers(
                List<AiAgentResponse.RetrievedPaper> papers,
                java.util.Collection<AiAgentResponse.RetrievalHit> hits
        ) {
            if (papers.size() > 5) {
                throw new QaResponseInvalidException();
            }
            Set<Long> paperIds = new LinkedHashSet<>();
            for (AiAgentResponse.RetrievedPaper paper : papers) {
                if (paper == null || paper.paperId() == null || paper.paperId() <= 0 || paper.score() == null
                        || !Double.isFinite(paper.score()) || !paperIds.add(paper.paperId())) {
                    throw new QaResponseInvalidException();
                }
            }
            Set<Long> mappedPaperIds = new LinkedHashSet<>();
            hits.forEach(hit -> mappedPaperIds.add(hit.paperId()));
            if (!mappedPaperIds.containsAll(paperIds)
                    || (mappedPaperIds.size() <= 5 && !paperIds.equals(mappedPaperIds))
                    || (mappedPaperIds.size() > 5 && paperIds.size() != 5)) {
                throw new QaResponseInvalidException();
            }
        }

        private void validateReviewBuckets(
                List<AiAgentResponse.ReviewBucket> buckets,
                Map<String, AiAgentResponse.RetrievalHit> hits
        ) {
            for (AiAgentResponse.ReviewBucket bucket : buckets) {
                if (bucket == null
                        || blank(bucket.bucketType())
                        || blank(bucket.label())
                        || blank(bucket.summary())
                        || bucket.chunkIds() == null
                        || bucket.chunkIds().isEmpty()
                        || bucket.paperIds() == null
                        || bucket.paperIds().isEmpty()) {
                    throw new QaResponseInvalidException();
                }
                Set<String> chunkIds = new LinkedHashSet<>(bucket.chunkIds());
                if (chunkIds.size() != bucket.chunkIds().size()) {
                    throw new QaResponseInvalidException();
                }
                Set<Long> paperIds = new LinkedHashSet<>();
                for (String chunkId : chunkIds) {
                    AiAgentResponse.RetrievalHit hit = hits.get(chunkId);
                    if (hit == null) {
                        throw new QaResponseInvalidException();
                    }
                    paperIds.add(hit.paperId());
                }
                if (!paperIds.equals(new LinkedHashSet<>(bucket.paperIds()))) {
                    throw new QaResponseInvalidException();
                }
            }
        }

        private void validateHeadings(String answer) {
            Matcher matcher = TOP_LEVEL_HEADING.matcher(answer);
            List<String> headings = new ArrayList<>();
            List<Integer> starts = new ArrayList<>();
            List<Integer> ends = new ArrayList<>();
            while (matcher.find()) {
                headings.add(matcher.group());
                starts.add(matcher.start());
                ends.add(matcher.end());
            }
            if (headings.size() != HEADINGS.size() || starts.getFirst() != 0) {
                throw new QaResponseInvalidException();
            }
            for (int index = 0; index < HEADINGS.size(); index++) {
                if (!HEADINGS.get(index).equals(headings.get(index))) {
                    throw new QaResponseInvalidException();
                }
                int bodyStart = ends.get(index);
                int bodyEnd = index + 1 < headings.size() ? starts.get(index + 1) : answer.length();
                if (answer.substring(bodyStart, bodyEnd).isBlank()) {
                    throw new QaResponseInvalidException();
                }
            }
        }

        private Set<String> markers(String text) {
            Set<String> markers = new LinkedHashSet<>();
            Matcher matcher = CITATION_MARKER.matcher(text);
            while (matcher.find()) {
                markers.add("C" + matcher.group(1));
            }
            return markers;
        }

        private static boolean blank(String value) {
            return value == null || value.isBlank();
        }

        private boolean containsBlank(List<String> values) {
            return values.stream().anyMatch(ResponseValidator::blank);
        }
    }
}
