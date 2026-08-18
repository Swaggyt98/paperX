package com.paperx.qa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class QaMessageApiTest {
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;
    @MockitoBean AiAgentClient agentClient;
    @MockitoSpyBean QaRepository repository;

    String token;

    @BeforeEach
    void setUp() throws Exception {
        clearData();
        insertUser(1001L, "demo");
        insertUser(1002L, "other");
        jdbcTemplate.update("insert into roles (id, code, name) values (2001, 'USER', 'User')");
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (1001, 2001), (1002, 2001)");
        insertKnowledgeBase(3001L, 1001L);
        insertKnowledgeBase(3002L, 1002L);
        insertSession(6101L, 3001L, 1001L);
        insertSession(6102L, 3002L, 1002L);
        insertPaper(4001L, 3001L, 1001L, "attention.pdf");
        insertPaper(4002L, 3002L, 1002L, "other.pdf");
        insertParagraph(7001L, 4001L, 3, "Trusted paragraph.", location(72.0), "chunk-1");
        insertParagraph(7003L, 4001L, 4, "Unrelated same-KB paragraph.", null, "chunk-unrelated");
        insertParagraph(7002L, 4002L, 5, "Other paragraph.", null, "chunk-other");
        token = login("demo");
    }

    @AfterEach
    void tearDown() {
        clearData();
    }

    @Test
    void qaApi002PersistsAnsweredMessageCitationAndRetrieval() throws Exception {
        when(agentClient.answer(any())).thenReturn(answered(4001L, 7001L, "chunk-1"));

        String body = mockMvc.perform(post("/api/v1/qa/sessions/{sessionId}/messages", 6101L)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What dataset?\",\"answerMode\":\"table_compare\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.citations[0].label").value("C1"))
                .andExpect(jsonPath("$.citations[0].paperTitle").value("attention.pdf"))
                .andExpect(jsonPath("$.citations[0].quoteText").value("Trusted paragraph."))
                .andReturn().getResponse().getContentAsString();

        long messageId = objectMapper.readTree(body).get("messageId").asLong();
        assertThat(jdbcTemplate.queryForObject("select count(*) from qa_messages where session_id=6101", Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForMap("select role,status,answer_mode from qa_messages where id=?", messageId))
                .containsEntry("role", "ASSISTANT").containsEntry("status", "SUCCEEDED").containsEntry("answer_mode", "table_compare");
        assertThat(jdbcTemplate.queryForMap("select paper_id,paragraph_id,page_no,quote_text,location_json from qa_citations where message_id=?", messageId))
                .containsEntry("paper_id", 4001L).containsEntry("paragraph_id", 7001L)
                .containsEntry("page_no", 3).containsEntry("quote_text", "Trusted paragraph.");
        assertThat(objectMapper.readTree(jdbcTemplate.queryForObject(
                "select location_json from qa_citations where message_id=?", String.class, messageId)))
                .isEqualTo(objectMapper.readTree(location(72.0)));
        assertThat(jdbcTemplate.queryForMap("select top_k,fallback_used from retrieval_records where message_id=?", messageId))
                .containsEntry("top_k", 8).containsEntry("fallback_used", false);
        assertThat(objectMapper.readTree(jdbcTemplate.queryForObject(
                "select retrieved_paragraph_ids from retrieval_records where message_id=?", String.class, messageId)))
                .isEqualTo(objectMapper.readTree("[7001]"));

        mockMvc.perform(get("/api/v1/qa/sessions/{sessionId}", 6101L).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[1].citations[0].citationId").isNumber())
                .andExpect(jsonPath("$.messages[1].citations[0].quoteText").value("Trusted paragraph."));
    }

    @Test
    void mergedChunkCitationPersistsBestMatchingParagraphInsteadOfFirstParagraph() throws Exception {
        insertParagraph(7004L, 4001L, 6, "Later paragraph states Dataset B supports the claim.", null, "merged-chunk");
        AiAgentResponse.Retrieval retrieval = new AiAgentResponse.Retrieval(
                List.of("merged-chunk"),
                List.of(new AiAgentResponse.RetrievalHit("merged-chunk", 4001L, List.of(7001L, 7004L))),
                8, false);
        when(agentClient.answer(any())).thenReturn(new AiAgentResponse(
                "ANSWERED", answer("C1"),
                List.of(new AiAgentResponse.Citation("C1", "merged-chunk", 4001L, 7001L, 3,
                        "Later paragraph states Dataset B supports the claim.", "Dataset B supports claim")),
                "HIGH", List.of(new AiAgentResponse.RetrievedPaper(4001L, 0.82)), "Limited.", null,
                List.of(), List.of(), retrieval));

        String body = submitQuestion().andExpect(status().isOk())
                .andExpect(jsonPath("$.citations[0].paragraphId").value(7004))
                .andExpect(jsonPath("$.citations[0].pageNo").value(6))
                .andExpect(jsonPath("$.citations[0].quoteText").value("Later paragraph states Dataset B supports the claim."))
                .andReturn().getResponse().getContentAsString();

        long messageId = objectMapper.readTree(body).get("messageId").asLong();
        assertThat(jdbcTemplate.queryForMap("select paragraph_id,page_no,quote_text from qa_citations where message_id=?", messageId))
                .containsEntry("paragraph_id", 7004L)
                .containsEntry("page_no", 6)
                .containsEntry("quote_text", "Later paragraph states Dataset B supports the claim.");
    }

    @Test
    void answeredCitationKeepsLocationSnapshotWhenParagraphIsReparsed() throws Exception {
        when(agentClient.answer(any())).thenReturn(answered(4001L, 7001L, "chunk-1"));

        long messageId = objectMapper.readTree(submitQuestion().andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("messageId").asLong();
        long citationId = jdbcTemplate.queryForObject(
                "select id from qa_citations where message_id=?", Long.class, messageId);
        jdbcTemplate.update("update paper_paragraphs set location_json=cast(? as json) where id=7001", location(144.0));

        assertThat(objectMapper.readTree(jdbcTemplate.queryForObject(
                "select location_json from qa_citations where message_id=?", String.class, messageId)))
                .isEqualTo(objectMapper.readTree(location(72.0)));
        mockMvc.perform(get("/api/v1/citations/{citationId}", citationId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.location.lineRects[0][0]").value(72.0));
    }

    @Test
    void qaApi003PersistsRefusalAndRetrievalWithoutCitation() throws Exception {
        when(agentClient.answer(any())).thenReturn(refused());

        mockMvc.perform(post("/api/v1/qa/sessions/{sessionId}/messages", 6101L)
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Unknown?\",\"answerMode\":\"concise\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUSED"))
                .andExpect(jsonPath("$.errorCode").value("QA_EVIDENCE_NOT_FOUND"))
                .andExpect(jsonPath("$.citations.length()").value(0))
                .andExpect(jsonPath("$.missingEvidence[0]").value("Direct evidence"));

        assertThat(jdbcTemplate.queryForMap("select status,error_code from qa_messages where role='ASSISTANT'"))
                .containsEntry("status", "REFUSED").containsEntry("error_code", "QA_EVIDENCE_NOT_FOUND");
        assertThat(jdbcTemplate.queryForObject("select count(*) from qa_citations", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("select fallback_used from retrieval_records", Boolean.class)).isFalse();
        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "select retrieved_paper_ids,retrieved_paragraph_ids from retrieval_records");
        assertThat(objectMapper.readTree((String) audit.get("retrieved_paper_ids")))
                .isEqualTo(objectMapper.readTree("[4001]"));
        assertThat(objectMapper.readTree((String) audit.get("retrieved_paragraph_ids")))
                .isEqualTo(objectMapper.readTree("[7001,7003]"));
        mockMvc.perform(get("/api/v1/qa/sessions/{sessionId}", 6101L).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[1].status").value("REFUSED"))
                .andExpect(jsonPath("$.messages[1].errorCode").value("QA_EVIDENCE_NOT_FOUND"))
                .andExpect(jsonPath("$.messages[1].missingEvidence[0]").value("Direct evidence"))
                .andExpect(jsonPath("$.messages[1].suggestedPaperDirections[0]").value("Add evaluation papers"))
                .andExpect(jsonPath("$.messages[1].citations.length()").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"concise", "detailed", "academic", "table_compare", "review", "experiment_design", "evidence_only"})
    void qaApi004AcceptsEveryModeAndForwardsExactValue(String mode) throws Exception {
        when(agentClient.answer(any())).thenReturn(refused());

        mockMvc.perform(post("/api/v1/qa/sessions/{sessionId}/messages", 6101L)
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("question", "Question " + mode, "answerMode", mode))))
                .andExpect(status().isOk());

        ArgumentCaptor<AiAgentRequest> captor = ArgumentCaptor.forClass(AiAgentRequest.class);
        verify(agentClient).answer(captor.capture());
        assertThat(captor.getValue().answerMode().value()).isEqualTo(mode);
    }

    @Test
    void reviewModeExposesValidatedReviewBuckets() throws Exception {
        insertPaper(4003L, 3001L, 1001L, "moco.pdf");
        insertParagraph(7004L, 4003L, 2, "Method paragraph.", null, "chunk-method");
        AiAgentResponse.Retrieval retrieval = new AiAgentResponse.Retrieval(
                List.of("chunk-1", "chunk-method"),
                List.of(
                        new AiAgentResponse.RetrievalHit("chunk-1", 4001L, List.of(7001L)),
                        new AiAgentResponse.RetrievalHit("chunk-method", 4003L, List.of(7004L))),
                8, false);
        when(agentClient.answer(any())).thenReturn(new AiAgentResponse(
                "ANSWERED", answer("C1"),
                List.of(new AiAgentResponse.Citation("C1", "chunk-1", 4001L, 7001L, 3,
                        "Trusted paragraph.", "Dataset A")),
                "HIGH", List.of(
                        new AiAgentResponse.RetrievedPaper(4001L, 0.82),
                        new AiAgentResponse.RetrievedPaper(4003L, 0.75)),
                "Limited.", null, List.of(), List.of(), retrieval,
                List.of(new AiAgentResponse.ReviewBucket("method", "contrastive route",
                        "Grouped by cited method evidence.", List.of("chunk-1", "chunk-method"),
                        List.of(4001L, 4003L)))));

        mockMvc.perform(post("/api/v1/qa/sessions/{sessionId}/messages", 6101L)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Review these papers\",\"answerMode\":\"review\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewBuckets[0].bucketType").value("method"))
                .andExpect(jsonPath("$.reviewBuckets[0].chunkIds[1]").value("chunk-method"))
                .andExpect(jsonPath("$.reviewBuckets[0].paperIds[1]").value(4003));
    }

    @Test
    void otherUsersSessionIsForbiddenBeforeCallingAgent() throws Exception {
        mockMvc.perform(post("/api/v1/qa/sessions/{sessionId}/messages", 6102L)
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Question\",\"answerMode\":\"concise\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("QA_FORBIDDEN"));
        verify(agentClient, never()).answer(any());
    }

    @Test
    void modelFailurePersistsStableFailedMessageAndReturns502() throws Exception {
        when(agentClient.answer(any())).thenThrow(new QaModelFailedException());

        mockMvc.perform(post("/api/v1/qa/sessions/{sessionId}/messages", 6101L)
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Question\",\"answerMode\":\"concise\"}"))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("QA_MODEL_FAILED"))
                .andExpect(jsonPath("$.message").value("The AI model could not complete the answer."));

        assertFailed("QA_MODEL_FAILED");
        mockMvc.perform(get("/api/v1/qa/sessions/{sessionId}", 6101L).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[1].status").value("FAILED"))
                .andExpect(jsonPath("$.messages[1].errorCode").value("QA_MODEL_FAILED"));
    }

    @Test
    void unknownParagraphPersistsInvalidFailureWithoutPartialRecords() throws Exception {
        when(agentClient.answer(any())).thenReturn(answered(4001L, 7999L, "chunk-1"));

        mockMvc.perform(post("/api/v1/qa/sessions/{sessionId}/messages", 6101L)
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Question\",\"answerMode\":\"concise\"}"))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("QA_RESPONSE_INVALID"));

        assertFailed("QA_RESPONSE_INVALID");
        assertThat(jdbcTemplate.queryForObject("select count(*) from qa_citations", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("select count(*) from retrieval_records", Integer.class)).isZero();
    }

    @Test
    void crossKnowledgeBaseParagraphPersistsInvalidFailure() throws Exception {
        when(agentClient.answer(any())).thenReturn(answered(4002L, 7002L, "chunk-other"));

        mockMvc.perform(post("/api/v1/qa/sessions/{sessionId}/messages", 6101L)
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Question\",\"answerMode\":\"concise\"}"))
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("QA_RESPONSE_INVALID"));
        assertFailed("QA_RESPONSE_INVALID");
    }

    @Test
    void rejectsSameKnowledgeBaseParagraphThatIsNotInTheCitedChunk() throws Exception {
        AiAgentResponse response = answered(4001L, 7001L, "chunk-1");
        when(agentClient.answer(any())).thenReturn(new AiAgentResponse(
                response.status(), response.answer(),
                List.of(new AiAgentResponse.Citation("C1", "chunk-1", 4001L, 7003L, 4, "ignored", "Claim")),
                response.evidenceLevel(), response.retrievedPapers(), response.uncertainty(), response.errorCode(),
                response.missingEvidence(), response.suggestedPaperDirections(), response.retrieval()));

        submitQuestion().andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("QA_RESPONSE_INVALID"));
        assertFailed("QA_RESPONSE_INVALID");
        assertNoTerminalAuditRows();
    }

    @Test
    void persistsFullDeduplicatedRetrievalAuditIncludingUncitedParagraphs() throws Exception {
        AiAgentResponse response = answered(4001L, 7001L, "chunk-1");
        AiAgentResponse.Retrieval retrieval = new AiAgentResponse.Retrieval(
                List.of("chunk-1", "chunk-2"),
                List.of(
                        new AiAgentResponse.RetrievalHit("chunk-1", 4001L, List.of(7001L, 7003L)),
                        new AiAgentResponse.RetrievalHit("chunk-2", 4001L, List.of(7003L, 7001L))),
                8, false);
        when(agentClient.answer(any())).thenReturn(new AiAgentResponse(
                response.status(), response.answer(), response.citations(), response.evidenceLevel(),
                response.retrievedPapers(), response.uncertainty(), null, List.of(), List.of(), retrieval));

        submitQuestion().andExpect(status().isOk());

        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "select retrieved_paper_ids,retrieved_paragraph_ids from retrieval_records");
        assertThat(objectMapper.readTree((String) audit.get("retrieved_paper_ids")))
                .isEqualTo(objectMapper.readTree("[4001]"));
        assertThat(objectMapper.readTree((String) audit.get("retrieved_paragraph_ids")))
                .isEqualTo(objectMapper.readTree("[7001,7003]"));
    }

    @Test
    void oversizedAgentFieldsPersistOneStableInvalidFailure() throws Exception {
        AiAgentResponse response = answered(4001L, 7001L, "chunk-1");
        String oversizedLabel = "C".repeat(21);
        when(agentClient.answer(any()))
                .thenReturn(new AiAgentResponse(response.status(), answer(oversizedLabel),
                        List.of(new AiAgentResponse.Citation(oversizedLabel, "chunk-1", 4001L, 7001L, 3,
                                "ignored", "Claim")), response.evidenceLevel(), response.retrievedPapers(),
                        response.uncertainty(), null, List.of(), List.of(), response.retrieval()))
                .thenReturn(new AiAgentResponse(response.status(), response.answer(), response.citations(),
                        response.evidenceLevel(), response.retrievedPapers(), "u".repeat(2001), null,
                        List.of(), List.of(), response.retrieval()));

        submitQuestion().andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("QA_RESPONSE_INVALID"));
        submitQuestion().andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("QA_RESPONSE_INVALID"));
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from qa_messages where role='ASSISTANT' and status='FAILED' and error_code='QA_RESPONSE_INVALID'",
                Integer.class)).isEqualTo(2);
        assertNoTerminalAuditRows();
    }

    @Test
    void terminalDataAccessFailureAttemptsStableFailurePersistence() throws Exception {
        when(agentClient.answer(any())).thenReturn(answered(4001L, 7001L, "chunk-1"));
        doThrow(new DataIntegrityViolationException("forced terminal failure"))
                .when(repository).saveAnswered(any(), any(), any(), any());

        submitQuestion().andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("QA_RESPONSE_INVALID"));

        assertFailed("QA_RESPONSE_INVALID");
        assertNoTerminalAuditRows();
    }

    @Test
    void rechecksSessionOwnershipAfterAgentCall() throws Exception {
        when(agentClient.answer(any())).thenAnswer(invocation -> {
            jdbcTemplate.update("update knowledge_bases set owner_id=1002 where id=3001");
            return answered(4001L, 7001L, "chunk-1");
        });

        submitQuestion().andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("QA_FORBIDDEN"));

        assertThat(jdbcTemplate.queryForObject("select count(*) from qa_messages where role='USER'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("select count(*) from qa_messages where role='ASSISTANT'", Integer.class))
                .isZero();
    }

    @Test
    void answeredTerminalTransactionRevalidatesSourcesAfterPrevalidation() throws Exception {
        insertPaper(4003L, 3001L, 1001L, "replacement.pdf");
        when(agentClient.answer(any())).thenReturn(answered(4001L, 7001L, "chunk-1"));
        doAnswer(invocation -> {
            Object validated = invocation.callRealMethod();
            jdbcTemplate.update("update paper_paragraphs set paper_id=4003 where id=7001");
            return validated;
        }).when(repository).validateCitationSources(any(), any());

        submitQuestion().andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("QA_RESPONSE_INVALID"));

        assertFailed("QA_RESPONSE_INVALID");
        assertNoTerminalAuditRows();
    }

    @Test
    void refusedTerminalTransactionRevalidatesHitsAfterPrevalidation() throws Exception {
        insertPaper(4003L, 3001L, 1001L, "replacement.pdf");
        when(agentClient.answer(any())).thenReturn(refused());
        doAnswer(invocation -> {
            invocation.callRealMethod();
            jdbcTemplate.update("update paper_paragraphs set paper_id=4003 where id=7001");
            return null;
        }).when(repository).validateRetrievalSources(any(), any());

        submitQuestion().andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("QA_RESPONSE_INVALID"));

        assertFailed("QA_RESPONSE_INVALID");
        assertNoTerminalAuditRows();
    }

    @Test
    void citeUnit001RejectsAnswerWithoutCitationAndUnknownChunkId() {
        QaAnswerService.ResponseValidator validator = new QaAnswerService.ResponseValidator();
        assertThatThrownBy(() -> validator.validate(answeredWithoutCitations()))
                .isInstanceOf(QaResponseInvalidException.class);
        AiAgentResponse known = answered(4001L, 7001L, "chunk-1");
        AiAgentResponse unknownChunk = new AiAgentResponse(
                known.status(), known.answer(),
                List.of(new AiAgentResponse.Citation("C1", "unknown-chunk", 4001L, 7001L, 3,
                        "ignored", "Claim")),
                known.evidenceLevel(), known.retrievedPapers(), known.uncertainty(), null,
                List.of(), List.of(), known.retrieval());
        assertThatThrownBy(() -> validator.validate(unknownChunk))
                .isInstanceOf(QaResponseInvalidException.class);
        AiAgentResponse missingEvidenceLevel = new AiAgentResponse(
                "ANSWERED", "## Conclusion\nDataset A [C1]", answered(4001L, 7001L, "chunk-1").citations(),
                null, List.of(), "Limited.", null, List.of(), List.of(),
                retrieval("chunk-1", 4001L, List.of(7001L)));
        assertThatThrownBy(() -> validator.validate(missingEvidenceLevel))
                .isInstanceOf(QaResponseInvalidException.class);
        AiAgentResponse uncitedConclusion = new AiAgentResponse(
                "ANSWERED", "## Conclusion\nUnsupported\n\n## Evidence\nSupported [C1]",
                answered(4001L, 7001L, "chunk-1").citations(), "HIGH", List.of(), "Limited.", null,
                List.of(), List.of(), retrieval("chunk-1", 4001L, List.of(7001L)));
        assertThatThrownBy(() -> validator.validate(uncitedConclusion))
                .isInstanceOf(QaResponseInvalidException.class);
    }

    private void assertFailed(String code) {
        assertThat(jdbcTemplate.queryForMap("select role,status,error_code from qa_messages where role='ASSISTANT'"))
                .containsEntry("role", "ASSISTANT").containsEntry("status", "FAILED").containsEntry("error_code", code);
        assertThat(jdbcTemplate.queryForObject("select count(*) from qa_messages where role='USER'", Integer.class)).isEqualTo(1);
    }

    private AiAgentResponse answered(long paperId, long paragraphId, String chunkId) {
        return new AiAgentResponse("ANSWERED", answer("C1"),
                List.of(new AiAgentResponse.Citation("C1", chunkId, paperId, paragraphId, 99, "untrusted", "Dataset A")),
                "HIGH", List.of(new AiAgentResponse.RetrievedPaper(paperId, 0.82)), "Limited.", null,
                List.of(), List.of(), retrieval(chunkId, paperId, List.of(paragraphId)));
    }

    private AiAgentResponse answeredWithoutCitations() {
        return new AiAgentResponse("ANSWERED", "## Conclusion\nUnsupported", List.of(), "LOW", List.of(), "Limited.", null,
                List.of(), List.of(), retrieval("chunk-1", 4001L, List.of(7001L)));
    }

    private AiAgentResponse refused() {
        return new AiAgentResponse("REFUSED", "No direct evidence.", List.of(), null,
                List.of(new AiAgentResponse.RetrievedPaper(4001L, 0.82)), "Unsupported.",
                "QA_EVIDENCE_NOT_FOUND", List.of("Direct evidence"), List.of("Add evaluation papers"),
                new AiAgentResponse.Retrieval(List.of("chunk-1"),
                        List.of(new AiAgentResponse.RetrievalHit("chunk-1", 4001L, List.of(7001L, 7003L))),
                        8, false));
    }

    private AiAgentResponse.Retrieval retrieval(String chunkId, long paperId, List<Long> paragraphIds) {
        return new AiAgentResponse.Retrieval(List.of(chunkId),
                List.of(new AiAgentResponse.RetrievalHit(chunkId, paperId, paragraphIds)), 8, false);
    }

    private String answer(String label) {
        return "## 结论\nDataset A [" + label + "]\n\n## 依据\nEvidence [" + label + "]\n\n"
                + "## 引用来源\n- [" + label + "]\n\n## 建议补充阅读\n- More\n\n## 未找到证据的部分\n- None";
    }

    private org.springframework.test.web.servlet.ResultActions submitQuestion() throws Exception {
        return mockMvc.perform(post("/api/v1/qa/sessions/{sessionId}/messages", 6101L)
                .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"question\":\"Question\",\"answerMode\":\"concise\"}"));
    }

    private void assertNoTerminalAuditRows() {
        assertThat(jdbcTemplate.queryForObject("select count(*) from qa_citations", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("select count(*) from retrieval_records", Integer.class)).isZero();
    }

    private void insertUser(long id, String username) {
        jdbcTemplate.update("insert into users (id,username,password_hash,status,paid_enabled,whitelist_enabled,created_at) values (?,?,?,?,?,?,current_timestamp)",
                id, username, new BCryptPasswordEncoder().encode("password123"), "ENABLED", true, true);
    }
    private void insertKnowledgeBase(long id, long owner) {
        jdbcTemplate.update("insert into knowledge_bases (id,owner_id,name,research_area,description,tags_json,visibility,domain,created_at,updated_at) values (?,?,?,'NLP','QA','[]','PRIVATE','cs',current_timestamp,current_timestamp)", id, owner, "KB" + id);
    }
    private void insertSession(long id, long kb, long user) {
        jdbcTemplate.update("insert into qa_sessions (id,knowledge_base_id,user_id,title) values (?,?,?,'Session')", id, kb, user);
    }
    private void insertPaper(long id, long kb, long owner, String filename) {
        jdbcTemplate.update("insert into papers (id,knowledge_base_id,owner_id,original_filename,object_key,content_type,file_size,status,tags_json) values (?,?,?,?,?,'application/pdf',100,'READY','[]')", id, kb, owner, filename, "papers/" + id);
    }
    private void insertParagraph(long id, long paper, int page, String text, String location, String chunk) {
        jdbcTemplate.update("insert into paper_paragraphs (id,paper_id,page_no,paragraph_index,text,location_json,chunk_id) values (?,?,?,0,?,cast(? as json),?)", id, paper, page, text, location, chunk);
    }
    private String location(double x) {
        return "{\"pageNo\":3,\"pageWidth\":612.0,\"pageHeight\":792.0,\"sourceRotation\":0,\"lineRects\":[[" + x + ",650.0,518.0,665.0]]}";
    }
    private String login(String username) throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", "password123"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("accessToken").asText();
    }
    private void clearData() {
        jdbcTemplate.update("delete from retrieval_records");
        jdbcTemplate.update("delete from qa_citations");
        jdbcTemplate.update("delete from qa_messages");
        jdbcTemplate.update("delete from qa_sessions");
        jdbcTemplate.update("delete from paper_paragraphs");
        jdbcTemplate.update("delete from paper_parse_tasks");
        jdbcTemplate.update("delete from papers");
        jdbcTemplate.update("delete from graph_nodes");
        jdbcTemplate.update("delete from graph_edges");
        jdbcTemplate.update("delete from knowledge_bases");
        jdbcTemplate.update("delete from user_roles");
        jdbcTemplate.update("delete from login_sessions");
        jdbcTemplate.update("delete from roles");
        jdbcTemplate.update("delete from deletion_checks");
        jdbcTemplate.update("delete from deletion_jobs");
        jdbcTemplate.update("delete from users");
    }
}
