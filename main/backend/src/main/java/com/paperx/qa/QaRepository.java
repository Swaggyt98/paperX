package com.paperx.qa;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Repository
public class QaRepository {
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public QaRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public Optional<Long> findKnowledgeBaseOwnerId(Long knowledgeBaseId) {
        return jdbcTemplate.query(
                "select owner_id from knowledge_bases where id = ?",
                (rs, rowNum) -> rs.getLong("owner_id"),
                knowledgeBaseId
        ).stream().findFirst();
    }

    public Long createSession(Long knowledgeBaseId, Long userId, String title) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    """
                            insert into qa_sessions
                            (knowledge_base_id, user_id, title, created_at, updated_at)
                            values (?, ?, ?, current_timestamp, current_timestamp)
                            """,
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, knowledgeBaseId);
            statement.setLong(2, userId);
            statement.setString(3, title);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("QA session id was not generated.");
        }
        return key.longValue();
    }

    public List<QaSessionResponse> findSessions(Long knowledgeBaseId, Long userId) {
        return jdbcTemplate.query(
                """
                        select id, knowledge_base_id, title, created_at, updated_at
                        from qa_sessions
                        where knowledge_base_id = ? and user_id = ?
                        order by updated_at desc, id desc
                        """,
                (rs, rowNum) -> new QaSessionResponse(
                        rs.getLong("id"),
                        rs.getLong("knowledge_base_id"),
                        rs.getString("title"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("updated_at").toInstant()
                ),
                knowledgeBaseId,
                userId
        );
    }

    public Optional<QaSessionAccess> findSessionAccess(Long sessionId) {
        return jdbcTemplate.query(
                """
                        select id, knowledge_base_id, user_id
                        from qa_sessions
                        where id = ?
                        """,
                (rs, rowNum) -> new QaSessionAccess(
                        rs.getLong("id"),
                        rs.getLong("knowledge_base_id"),
                        rs.getLong("user_id")
                ),
                sessionId
        ).stream().findFirst();
    }

    public Optional<QaSessionResponse> findSession(Long sessionId) {
        return jdbcTemplate.query(
                """
                        select id, knowledge_base_id, title, created_at, updated_at
                        from qa_sessions
                        where id = ?
                        """,
                (rs, rowNum) -> new QaSessionResponse(
                        rs.getLong("id"),
                        rs.getLong("knowledge_base_id"),
                        rs.getString("title"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("updated_at").toInstant()
                ),
                sessionId
        ).stream().findFirst();
    }

    public List<QaMessageHistoryResponse> findMessages(Long sessionId) {
        List<QaMessageHistoryResponse> messages = jdbcTemplate.query(
                """
                        select id, role, content, answer_mode, evidence_level, status,
                               error_code, uncertainty, missing_evidence_json,
                               suggested_paper_directions_json, created_at
                        from qa_messages
                        where session_id = ?
                        order by created_at, id
                        """,
                (rs, rowNum) -> new QaMessageHistoryResponse(
                        rs.getLong("id"),
                        rs.getString("role"),
                        rs.getString("content"),
                        rs.getString("answer_mode"),
                        rs.getString("evidence_level"),
                        rs.getString("status"),
                        rs.getString("error_code"),
                        rs.getString("uncertainty"),
                        parseJsonList(rs.getString("missing_evidence_json")),
                        parseJsonList(rs.getString("suggested_paper_directions_json")),
                        rs.getTimestamp("created_at").toInstant(),
                        List.of()
                ),
                sessionId
        );
        return messages.stream()
                .map(message -> new QaMessageHistoryResponse(
                        message.messageId(), message.role(), message.content(), message.answerMode(),
                        message.evidenceLevel(), message.status(), message.errorCode(), message.uncertainty(),
                        message.missingEvidence(), message.suggestedPaperDirections(),
                        message.createdAt(), findCitationsForMessage(message.messageId())))
                .toList();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Long insertUserMessage(Long sessionId, String question) {
        return insertMessage(sessionId, "USER", question, null, null, "SUCCEEDED", null, null);
    }

    public void validateRetrievalSources(
            QaSessionAccess session,
            List<AiAgentResponse.RetrievalHit> hits
    ) {
        for (AiAgentResponse.RetrievalHit hit : hits) {
            for (Long paragraphId : hit.paragraphIds()) {
                Integer count = jdbcTemplate.queryForObject(
                        """
                                select count(*)
                                from paper_paragraphs pp
                                join papers p on p.id = pp.paper_id
                                join knowledge_bases kb on kb.id = p.knowledge_base_id
                                where pp.id = ? and p.id = ? and kb.id = ?
                                  and p.owner_id = ? and kb.owner_id = ?
                                """,
                        Integer.class, paragraphId, hit.paperId(), session.knowledgeBaseId(),
                        session.userId(), session.userId());
                if (count == null || count != 1) {
                    throw new QaResponseInvalidException();
                }
            }
        }
    }

    public List<ValidatedCitation> validateCitationSources(
            QaSessionAccess session,
            AiAgentResponse ai
    ) {
        Map<String, AiAgentResponse.RetrievalHit> hits = new LinkedHashMap<>();
        for (AiAgentResponse.RetrievalHit hit : ai.retrieval().hits()) {
            hits.put(hit.chunkId(), hit);
        }
        List<ValidatedCitation> validated = new ArrayList<>();
        for (AiAgentResponse.Citation citation : ai.citations()) {
            AiAgentResponse.RetrievalHit hit = hits.get(citation.chunkId());
            if (hit == null || !citation.paperId().equals(hit.paperId())
                    || !hit.paragraphIds().contains(citation.paragraphId())) {
                throw new QaResponseInvalidException();
            }
            ParagraphCandidate selected = selectCitationParagraph(
                    findCitationCandidates(session, citation, hit), citation);
            ValidatedCitation source = new ValidatedCitation(
                    citation.label(), selected.paperId(), selected.paperTitle(),
                    selected.paragraphId(), selected.pageNo(), selected.text(), selected.locationJson(),
                    citation.supportClaim());
            validated.add(source);
        }
        return validated;
    }

    private List<ParagraphCandidate> findCitationCandidates(
            QaSessionAccess session,
            AiAgentResponse.Citation citation,
            AiAgentResponse.RetrievalHit hit
    ) {
        if (hit.paragraphIds().isEmpty()) {
            throw new QaResponseInvalidException();
        }
        String placeholders = hit.paragraphIds().stream().map(id -> "?").collect(Collectors.joining(","));
        List<Object> args = new ArrayList<>(hit.paragraphIds());
        args.add(citation.paperId());
        args.add(session.knowledgeBaseId());
        args.add(session.userId());
        args.add(session.userId());
        Map<Long, ParagraphCandidate> candidatesById = jdbcTemplate.query(
                """
                        select pp.id as paragraph_id, pp.page_no, pp.text, pp.location_json,
                               p.id as paper_id, p.original_filename
                        from paper_paragraphs pp
                        join papers p on p.id = pp.paper_id
                        join knowledge_bases kb on kb.id = p.knowledge_base_id
                        where pp.id in (%s) and p.id = ? and kb.id = ?
                          and p.owner_id = ? and kb.owner_id = ?
                        """.formatted(placeholders),
                (rs, rowNum) -> new ParagraphCandidate(
                        rs.getLong("paper_id"), rs.getString("original_filename"),
                        rs.getLong("paragraph_id"), rs.getInt("page_no"),
                        rs.getString("text"), rs.getString("location_json")),
                args.toArray()
        ).stream().collect(Collectors.toMap(
                ParagraphCandidate::paragraphId,
                candidate -> candidate,
                (left, right) -> left,
                LinkedHashMap::new));
        List<ParagraphCandidate> candidates = new ArrayList<>();
        for (Long paragraphId : hit.paragraphIds()) {
            ParagraphCandidate candidate = candidatesById.get(paragraphId);
            if (candidate == null) {
                throw new QaResponseInvalidException();
            }
            candidates.add(candidate);
        }
        return candidates;
    }

    private ParagraphCandidate selectCitationParagraph(
            List<ParagraphCandidate> candidates,
            AiAgentResponse.Citation citation
    ) {
        ParagraphCandidate best = null;
        int bestScore = Integer.MIN_VALUE;
        int bestPreferred = Integer.MIN_VALUE;
        for (ParagraphCandidate candidate : candidates) {
            int score = scoreParagraph(candidate.text(), citation.quoteText(), citation.supportClaim());
            int preferred = candidate.paragraphId().equals(citation.paragraphId()) ? 1 : 0;
            if (best == null || score > bestScore || (score == bestScore && preferred > bestPreferred)) {
                best = candidate;
                bestScore = score;
                bestPreferred = preferred;
            }
        }
        if (best == null) {
            throw new QaResponseInvalidException();
        }
        return best;
    }

    private int scoreParagraph(String paragraph, String quote, String supportClaim) {
        String text = normalize(paragraph);
        String normalizedQuote = normalize(quote);
        int score = 0;
        if (!normalizedQuote.isBlank()) {
            if (text.equals(normalizedQuote)) {
                score += 1000;
            } else if (text.contains(normalizedQuote) || normalizedQuote.contains(text)) {
                score += 500;
            }
        }
        String query = normalize((quote == null ? "" : quote) + " " + (supportClaim == null ? "" : supportClaim));
        Set<String> tokens = new LinkedHashSet<>(List.of(query.split("[^\\p{L}\\p{N}]+")));
        tokens.removeIf(token -> token.length() < 2);
        for (String token : tokens) {
            if (text.contains(token)) {
                score++;
            }
        }
        return score;
    }

    private String normalize(String value) {
        return value == null ? "" : value.toLowerCase();
    }

    @Transactional
    public QaAnswerResponse saveAnswered(
            QaSessionAccess session,
            Long userMessageId,
            SubmitQuestionRequest request,
            AiAgentResponse ai
    ) {
        assertSessionOwned(session);
        validateRetrievalSources(session, ai.retrieval().hits());
        List<ValidatedCitation> currentCitations = validateCitationSources(session, ai);
        Long messageId = insertMessage(session.sessionId(), "ASSISTANT", ai.answer(), request.answerMode().value(),
                ai.evidenceLevel(), "SUCCEEDED", null, ai.uncertainty());
        List<QaAnswerResponse.Citation> savedCitations = currentCitations.stream()
                .map(citation -> insertCitation(messageId, citation))
                .toList();
        List<QaAnswerResponse.RetrievedPaper> papers = validateRetrievedPapers(session, ai.retrievedPapers());
        insertRetrievalRecord(messageId, request.question(), ai);
        touchSession(session.sessionId());
        return new QaAnswerResponse(messageId, "ANSWERED", ai.answer(), savedCitations, ai.evidenceLevel(), papers,
                ai.uncertainty(), null, List.of(), List.of(), validateReviewBuckets(ai));
    }

    @Transactional
    public boolean deleteSession(Long sessionId) {
        int deleted = jdbcTemplate.update("delete from qa_sessions where id = ?", sessionId);
        return deleted > 0;
    }

    @Transactional
    public boolean deleteMessage(Long messageId) {
        int deleted = jdbcTemplate.update("delete from qa_messages where id = ?", messageId);
        return deleted > 0;
    }

    public Optional<Long> findMessageSessionUserId(Long messageId) {
        return jdbcTemplate.query(
                "select s.user_id from qa_messages m join qa_sessions s on s.id = m.session_id where m.id = ?",
                (rs, rowNum) -> rs.getLong("user_id"),
                messageId
        ).stream().findFirst();
    }

    @Transactional
    public QaAnswerResponse saveRefusal(
            QaSessionAccess session,
            Long userMessageId,
            SubmitQuestionRequest request,
            AiAgentResponse ai
    ) {
        assertSessionOwned(session);
        validateRetrievalSources(session, ai.retrieval().hits());
        List<QaAnswerResponse.RetrievedPaper> papers = validateRetrievedPapers(session, ai.retrievedPapers());
        Long messageId = insertMessage(session.sessionId(), "ASSISTANT", ai.answer(), request.answerMode().value(),
                null, "REFUSED", "QA_EVIDENCE_NOT_FOUND", ai.uncertainty());
        jdbcTemplate.update(
                """
                        update qa_messages
                        set missing_evidence_json = cast(? as json),
                            suggested_paper_directions_json = cast(? as json)
                        where id = ?
                        """,
                json(ai.missingEvidence()), json(ai.suggestedPaperDirections()), messageId);
        insertRetrievalRecord(messageId, request.question(), ai);
        touchSession(session.sessionId());
        return new QaAnswerResponse(messageId, "REFUSED", ai.answer(), List.of(), null, papers, ai.uncertainty(),
                "QA_EVIDENCE_NOT_FOUND", ai.missingEvidence(), ai.suggestedPaperDirections(), List.of());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveFailure(QaSessionAccess session, SubmitQuestionRequest request, String errorCode) {
        insertMessage(session.sessionId(), "ASSISTANT", "", request.answerMode().value(), null,
                "FAILED", errorCode, null);
        touchSession(session.sessionId());
    }

    private Long insertMessage(
            Long sessionId,
            String role,
            String content,
            String answerMode,
            String evidenceLevel,
            String status,
            String errorCode,
            String uncertainty
    ) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    """
                            insert into qa_messages
                            (session_id, role, content, answer_mode, evidence_level, status, error_code, uncertainty, created_at)
                            values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                            """,
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, sessionId);
            statement.setString(2, role);
            statement.setString(3, content);
            setNullable(statement, 4, answerMode);
            setNullable(statement, 5, evidenceLevel);
            statement.setString(6, status);
            setNullable(statement, 7, errorCode);
            setNullable(statement, 8, uncertainty);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("QA message id was not generated.");
        }
        return key.longValue();
    }

    private QaAnswerResponse.Citation insertCitation(Long messageId, ValidatedCitation citation) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    """
                            insert into qa_citations
                            (message_id, paper_id, paragraph_id, page_no, quote_text, location_json, support_claim, citation_label)
                            values (?, ?, ?, ?, ?, cast(? as json), ?, ?)
                            """,
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, messageId);
            statement.setLong(2, citation.paperId());
            statement.setLong(3, citation.paragraphId());
            statement.setInt(4, citation.pageNo());
            statement.setString(5, citation.quoteText());
            setNullable(statement, 6, citation.locationJson());
            statement.setString(7, citation.supportClaim());
            statement.setString(8, citation.label());
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Citation id was not generated.");
        }
        return new QaAnswerResponse.Citation(key.longValue(), citation.label(), citation.paperId(),
                citation.paperTitle(), citation.paragraphId(), citation.pageNo(), citation.quoteText(),
                citation.supportClaim());
    }

    private void insertRetrievalRecord(
            Long messageId,
            String question,
            AiAgentResponse ai
    ) {
        Set<Long> paperIds = new LinkedHashSet<>();
        Set<Long> paragraphIds = new LinkedHashSet<>();
        for (AiAgentResponse.RetrievalHit hit : ai.retrieval().hits()) {
            paperIds.add(hit.paperId());
            paragraphIds.addAll(hit.paragraphIds());
        }
        jdbcTemplate.update(
                """
                        insert into retrieval_records
                        (message_id, query, top_k, retrieved_paper_ids, retrieved_paragraph_ids, fallback_used, created_at)
                        values (?, ?, ?, cast(? as json), cast(? as json), false, current_timestamp)
                        """,
                messageId, question, ai.retrieval().topK(), json(paperIds), json(paragraphIds));
    }

    private List<QaAnswerResponse.RetrievedPaper> validateRetrievedPapers(
            QaSessionAccess session,
            List<AiAgentResponse.RetrievedPaper> papers
    ) {
        List<QaAnswerResponse.RetrievedPaper> result = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (AiAgentResponse.RetrievedPaper paper : papers) {
            if (!seen.add(paper.paperId())) {
                continue;
            }
            String title = jdbcTemplate.query(
                    """
                            select p.original_filename
                            from papers p
                            join knowledge_bases kb on kb.id = p.knowledge_base_id
                            where p.id = ? and p.knowledge_base_id = ?
                              and p.owner_id = ? and kb.owner_id = ?
                            """,
                    (rs, rowNum) -> rs.getString("original_filename"), paper.paperId(),
                    session.knowledgeBaseId(), session.userId(), session.userId())
                    .stream().findFirst().orElseThrow(QaResponseInvalidException::new);
            result.add(new QaAnswerResponse.RetrievedPaper(paper.paperId(), title, paper.score()));
        }
        return result;
    }

    private List<QaAnswerResponse.ReviewBucket> validateReviewBuckets(AiAgentResponse ai) {
        if (ai.reviewBuckets() == null || ai.reviewBuckets().isEmpty()) {
            return List.of();
        }
        Map<String, AiAgentResponse.RetrievalHit> hitsByChunk = ai.retrieval().hits().stream()
                .collect(Collectors.toMap(
                        AiAgentResponse.RetrievalHit::chunkId,
                        hit -> hit,
                        (left, right) -> left,
                        LinkedHashMap::new));
        List<QaAnswerResponse.ReviewBucket> result = new ArrayList<>();
        for (AiAgentResponse.ReviewBucket bucket : ai.reviewBuckets()) {
            if (bucket == null || bucket.bucketType() == null || bucket.bucketType().isBlank()
                    || bucket.label() == null || bucket.label().isBlank()
                    || bucket.summary() == null || bucket.summary().isBlank()
                    || bucket.chunkIds() == null || bucket.chunkIds().isEmpty()
                    || bucket.paperIds() == null || bucket.paperIds().isEmpty()) {
                throw new QaResponseInvalidException();
            }
            Set<Long> paperIds = new LinkedHashSet<>();
            for (String chunkId : bucket.chunkIds()) {
                AiAgentResponse.RetrievalHit hit = hitsByChunk.get(chunkId);
                if (hit == null) {
                    throw new QaResponseInvalidException();
                }
                paperIds.add(hit.paperId());
            }
            if (!paperIds.equals(new LinkedHashSet<>(bucket.paperIds()))) {
                throw new QaResponseInvalidException();
            }
            result.add(new QaAnswerResponse.ReviewBucket(
                    bucket.bucketType(), bucket.label(), bucket.summary(),
                    List.copyOf(bucket.chunkIds()), List.copyOf(bucket.paperIds())));
        }
        return result;
    }

    private List<QaAnswerResponse.Citation> findCitationsForMessage(Long messageId) {
        return jdbcTemplate.query(
                """
                        select c.id, c.citation_label, c.paper_id, p.original_filename, c.paragraph_id,
                               c.page_no, c.quote_text, c.support_claim
                        from qa_citations c
                        join papers p on p.id = c.paper_id
                        where c.message_id = ?
                        order by c.id
                        """,
                (rs, rowNum) -> new QaAnswerResponse.Citation(
                        rs.getLong("id"), rs.getString("citation_label"), rs.getLong("paper_id"),
                        rs.getString("original_filename"), rs.getObject("paragraph_id", Long.class), rs.getInt("page_no"),
                        rs.getString("quote_text"), rs.getString("support_claim")),
                messageId);
    }

    private void touchSession(Long sessionId) {
        jdbcTemplate.update("update qa_sessions set updated_at = current_timestamp where id = ?", sessionId);
    }

    private void assertSessionOwned(QaSessionAccess session) {
        Integer count = jdbcTemplate.queryForObject(
                """
                        select count(*)
                        from qa_sessions s
                        join knowledge_bases kb on kb.id = s.knowledge_base_id
                        where s.id = ? and s.knowledge_base_id = ? and s.user_id = ? and kb.owner_id = ?
                        """,
                Integer.class, session.sessionId(), session.knowledgeBaseId(), session.userId(), session.userId());
        if (count == null || count != 1) {
            throw new QaAccessDeniedException();
        }
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize retrieval record.", exception);
        }
    }

    private List<String> parseJsonList(String value) {
        if (value == null) {
            return List.of();
        }
        try {
            return objectMapper.readValue(value, new TypeReference<>() { });
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored QA history JSON is invalid.", exception);
        }
    }

    private void setNullable(PreparedStatement statement, int index, String value) throws java.sql.SQLException {
        if (value == null) {
            statement.setNull(index, Types.VARCHAR);
        } else {
            statement.setString(index, value);
        }
    }
}

record ValidatedCitation(
        String label,
        Long paperId,
        String paperTitle,
        Long paragraphId,
        Integer pageNo,
        String quoteText,
        String locationJson,
        String supportClaim
) {
}

record ParagraphCandidate(
        Long paperId,
        String paperTitle,
        Long paragraphId,
        Integer pageNo,
        String text,
        String locationJson
) {
}
