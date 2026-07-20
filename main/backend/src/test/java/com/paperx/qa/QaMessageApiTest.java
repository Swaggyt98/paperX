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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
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
        insertParagraph(7001L, 4001L, 3, "Trusted paragraph.", "[72.1,130.4,520.0,168.2]", "chunk-1");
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
        assertThat(jdbcTemplate.queryForMap("select paper_id,paragraph_id,page_no,quote_text,bbox_json from qa_citations where message_id=?", messageId))
                .containsEntry("paper_id", 4001L).containsEntry("paragraph_id", 7001L)
                .containsEntry("page_no", 3).containsEntry("quote_text", "Trusted paragraph.");
        assertThat(jdbcTemplate.queryForMap("select top_k,fallback_used from retrieval_records where message_id=?", messageId))
                .containsEntry("top_k", 8).containsEntry("fallback_used", false);

        mockMvc.perform(get("/api/v1/qa/sessions/{sessionId}", 6101L).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[1].citations[0].citationId").isNumber())
                .andExpect(jsonPath("$.messages[1].citations[0].quoteText").value("Trusted paragraph."));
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
        mockMvc.perform(get("/api/v1/qa/sessions/{sessionId}", 6101L).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[1].status").value("REFUSED"))
                .andExpect(jsonPath("$.messages[1].errorCode").value("QA_EVIDENCE_NOT_FOUND"))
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
    void citeUnit001RejectsAnswerWithoutCitationAndUnknownChunkId() {
        QaAnswerService.ResponseValidator validator = new QaAnswerService.ResponseValidator();
        assertThatThrownBy(() -> validator.validate(answeredWithoutCitations()))
                .isInstanceOf(QaResponseInvalidException.class);
        assertThatThrownBy(() -> validator.validate(answered(4001L, 7001L, "unknown-chunk")))
                .isInstanceOf(QaResponseInvalidException.class);
        AiAgentResponse missingEvidenceLevel = new AiAgentResponse(
                "ANSWERED", "## Conclusion\nDataset A [C1]", answered(4001L, 7001L, "chunk-1").citations(),
                null, List.of(), "Limited.", null, List.of(), List.of(),
                new AiAgentResponse.Retrieval(List.of("chunk-1"), 8, false));
        assertThatThrownBy(() -> validator.validate(missingEvidenceLevel))
                .isInstanceOf(QaResponseInvalidException.class);
        AiAgentResponse uncitedConclusion = new AiAgentResponse(
                "ANSWERED", "## Conclusion\nUnsupported\n\n## Evidence\nSupported [C1]",
                answered(4001L, 7001L, "chunk-1").citations(), "HIGH", List.of(), "Limited.", null,
                List.of(), List.of(), new AiAgentResponse.Retrieval(List.of("chunk-1"), 8, false));
        assertThatThrownBy(() -> validator.validate(uncitedConclusion))
                .isInstanceOf(QaResponseInvalidException.class);
    }

    private void assertFailed(String code) {
        assertThat(jdbcTemplate.queryForMap("select role,status,error_code from qa_messages where role='ASSISTANT'"))
                .containsEntry("role", "ASSISTANT").containsEntry("status", "FAILED").containsEntry("error_code", code);
        assertThat(jdbcTemplate.queryForObject("select count(*) from qa_messages where role='USER'", Integer.class)).isEqualTo(1);
    }

    private AiAgentResponse answered(long paperId, long paragraphId, String chunkId) {
        return new AiAgentResponse("ANSWERED", "## Conclusion\nDataset A [C1]",
                List.of(new AiAgentResponse.Citation("C1", chunkId, paperId, paragraphId, 99, "untrusted", "Dataset A")),
                "HIGH", List.of(new AiAgentResponse.RetrievedPaper(paperId, 0.82)), "Limited.", null,
                List.of(), List.of(), new AiAgentResponse.Retrieval(List.of("chunk-1", "chunk-other"), 8, false));
    }

    private AiAgentResponse answeredWithoutCitations() {
        return new AiAgentResponse("ANSWERED", "## Conclusion\nUnsupported", List.of(), "LOW", List.of(), "Limited.", null,
                List.of(), List.of(), new AiAgentResponse.Retrieval(List.of("chunk-1"), 8, false));
    }

    private AiAgentResponse refused() {
        return new AiAgentResponse("REFUSED", "No direct evidence.", List.of(), null, List.of(), "Unsupported.",
                "QA_EVIDENCE_NOT_FOUND", List.of("Direct evidence"), List.of("Add evaluation papers"),
                new AiAgentResponse.Retrieval(List.of(), 8, false));
    }

    private void insertUser(long id, String username) {
        jdbcTemplate.update("insert into users (id,username,password_hash,status,paid_enabled,created_at) values (?,?,?,?,?,current_timestamp)",
                id, username, new BCryptPasswordEncoder().encode("password123"), "ENABLED", true);
    }
    private void insertKnowledgeBase(long id, long owner) {
        jdbcTemplate.update("insert into knowledge_bases (id,owner_id,name,research_area,description,tags_json,visibility,domain,created_at,updated_at) values (?,?,?,'NLP','QA','[]','PRIVATE','cs',current_timestamp,current_timestamp)", id, owner, "KB" + id);
    }
    private void insertSession(long id, long kb, long user) {
        jdbcTemplate.update("insert into qa_sessions (id,knowledge_base_id,user_id,title) values (?,?,?,'Session')", id, kb, user);
    }
    private void insertPaper(long id, long kb, long owner, String filename) {
        jdbcTemplate.update("insert into papers (id,knowledge_base_id,owner_id,original_filename,object_key,content_type,file_size,status) values (?,?,?,?,?,'application/pdf',100,'READY')", id, kb, owner, filename, "papers/" + id);
    }
    private void insertParagraph(long id, long paper, int page, String text, String bbox, String chunk) {
        jdbcTemplate.update("insert into paper_paragraphs (id,paper_id,page_no,paragraph_index,text,bbox_json,chunk_id) values (?,?,?,0,?,cast(? as json),?)", id, paper, page, text, bbox, chunk);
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
        jdbcTemplate.update("delete from knowledge_bases");
        jdbcTemplate.update("delete from user_roles");
        jdbcTemplate.update("delete from login_sessions");
        jdbcTemplate.update("delete from roles");
        jdbcTemplate.update("delete from users");
    }
}
