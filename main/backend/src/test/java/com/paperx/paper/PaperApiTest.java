package com.paperx.paper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperApiTest {
    private static final byte[] PDF_BYTES = "%PDF-1.7 test!".getBytes(StandardCharsets.UTF_8);
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    MultipartProperties multipartProperties;

    @MockBean
    PaperObjectStorage paperObjectStorage;

    @MockBean
    RabbitTemplate rabbitTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from deletion_checks");
        jdbcTemplate.update("delete from deletion_jobs");
        jdbcTemplate.update("delete from retrieval_records");
        jdbcTemplate.update("delete from qa_citations");
        jdbcTemplate.update("delete from qa_messages");
        jdbcTemplate.update("delete from qa_sessions");
        jdbcTemplate.update("delete from paper_structured_cards");
        jdbcTemplate.update("delete from paper_paragraphs");
        jdbcTemplate.update("delete from paper_parse_tasks");
        jdbcTemplate.update("delete from graph_edges");
        jdbcTemplate.update("delete from graph_nodes");
        jdbcTemplate.update("delete from papers");
        jdbcTemplate.update("delete from knowledge_bases");
        jdbcTemplate.update("delete from user_roles");
        jdbcTemplate.update("delete from login_sessions");
        jdbcTemplate.update("delete from roles");
        jdbcTemplate.update("delete from users");

        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1001L,
                "demo",
                passwordEncoder.encode("password123"),
                "ENABLED",
                true,
                true
        );
        jdbcTemplate.update("insert into roles (id, code, name) values (?, ?, ?)", 2001L, "USER", "User");
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (?, ?)", 1001L, 2001L);
        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                        """,
                3001L,
                1001L,
                "LLM Papers",
                "NLP",
                "Owned by demo",
                "[\"llm\"]",
                "PRIVATE",
                "computer-science"
        );
    }

    @Test
    void multipartLimitAllowsProductUploadLimit() {
        assertThat(multipartProperties.getMaxFileSize().toBytes()).isEqualTo(200L * 1024L * 1024L);
        assertThat(multipartProperties.getMaxRequestSize().toBytes()).isGreaterThanOrEqualTo(200L * 1024L * 1024L);
    }

    @Test
    void uploadPdfStoresFileCreatesPaperAndSendsParseTask() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "attention.pdf",
                "application/pdf",
                "%PDF-1.7\npaper".getBytes()
        );

        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .file(file)
                        .param("copyrightConfirmed", "true")
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paperId").isNumber())
                .andExpect(jsonPath("$.parseTaskId").isNumber())
                .andExpect(jsonPath("$.status").value("PROCESSING"));

        Integer paperCount = jdbcTemplate.queryForObject("select count(*) from papers", Integer.class);
        Integer taskCount = jdbcTemplate.queryForObject("select count(*) from paper_parse_tasks", Integer.class);
        assertThat(paperCount).isEqualTo(1);
        assertThat(taskCount).isEqualTo(1);

        ArgumentCaptor<PaperParseMessage> messageCaptor = ArgumentCaptor.forClass(PaperParseMessage.class);
        verify(rabbitTemplate).convertAndSend(eq("paperx.paper.parse"), eq("paper.parse.requested"), messageCaptor.capture());
        assertThat(messageCaptor.getValue().paperId()).isNotNull();
        assertThat(messageCaptor.getValue().knowledgeBaseId()).isEqualTo(3001L);

        ArgumentCaptor<String> objectKeyCaptor = ArgumentCaptor.forClass(String.class);
        verify(paperObjectStorage).store(objectKeyCaptor.capture(), eq(file));
        assertThat(objectKeyCaptor.getValue()).endsWith("/attention.pdf");
    }

    @Test
    void uploadRequiresCopyrightConfirmation() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "attention.pdf",
                "application/pdf",
                "%PDF-1.7\npaper".getBytes()
        );

        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .file(file)
                        .param("copyrightConfirmed", "false")
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAPER_COPYRIGHT_REQUIRED"));
    }

    @Test
    void uploadRejectsNonPdfFile() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "notes.txt",
                "text/plain",
                "not a pdf".getBytes()
        );

        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .file(file)
                        .param("copyrightConfirmed", "true")
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAPER_TYPE_INVALID"));
    }

    @Test
    void listPapersReturnsKnowledgeBasePapers() throws Exception {
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                        """,
                4001L,
                3001L,
                1001L,
                "attention.pdf",
                "knowledge-bases/3001/papers/attention.pdf",
                "application/pdf",
                128L,
                "PROCESSING"
        );
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                        """,
                4002L,
                3001L,
                1001L,
                "rag.pdf",
                "knowledge-bases/3001/papers/rag.pdf",
                "application/pdf",
                256L,
                "PARSED"
        );

        mockMvc.perform(get("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.list[0].id").value(4002))
                .andExpect(jsonPath("$.list[0].originalFilename").value("rag.pdf"))
                .andExpect(jsonPath("$.list[0].status").value("PARSED"))
                .andExpect(jsonPath("$.list[1].id").value(4001))
                .andExpect(jsonPath("$.list[1].originalFilename").value("attention.pdf"))
                .andExpect(jsonPath("$.list[1].status").value("PROCESSING"));
    }

    @Test
    void listPapersRejectsOtherUserKnowledgeBase() throws Exception {
        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1002L,
                "other",
                passwordEncoder.encode("password123"),
                "ENABLED",
                true,
                true
        );
        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                        """,
                3002L,
                1002L,
                "Other Papers",
                "CV",
                "Owned by other",
                "[\"cv\"]",
                "PRIVATE",
                "computer-science"
        );

        mockMvc.perform(get("/api/v1/knowledge-bases/{kbId}/papers", 3002L)
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isForbidden());
    }

    @Test
    void getPaperDetailReturnsParagraphsForOwner() throws Exception {
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, page_count, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                        """,
                4001L,
                3001L,
                1001L,
                "attention.pdf",
                "knowledge-bases/3001/papers/attention.pdf",
                "application/pdf",
                128L,
                "PARSED",
                2
        );
        jdbcTemplate.update(
                """
                        insert into paper_paragraphs
                        (paper_id, page_no, paragraph_index, text, created_at)
                        values (?, ?, ?, ?, current_timestamp)
                        """,
                4001L,
                1,
                0,
                "First parsed paragraph."
        );
        jdbcTemplate.update(
                """
                        insert into paper_paragraphs
                        (paper_id, page_no, paragraph_index, text, created_at)
                        values (?, ?, ?, ?, current_timestamp)
                        """,
                4001L,
                2,
                0,
                "Second parsed paragraph."
        );

        mockMvc.perform(get("/api/v1/papers/{paperId}", 4001L)
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paper.id").value(4001))
                .andExpect(jsonPath("$.paper.originalFilename").value("attention.pdf"))
                .andExpect(jsonPath("$.paper.status").value("PARSED"))
                .andExpect(jsonPath("$.paper.pageCount").value(2))
                .andExpect(jsonPath("$.paragraphs.length()").value(2))
                .andExpect(jsonPath("$.paragraphs[0].pageNo").value(1))
                .andExpect(jsonPath("$.paragraphs[0].paragraphIndex").value(0))
                .andExpect(jsonPath("$.paragraphs[0].text").value("First parsed paragraph."));
    }


    /**
     * PAPER-INT-001: re-uploading the same PDF to the same knowledge base
     * must be rejected with PAPER_DUPLICATE, must NOT create a second paper
     * row, and must NOT create a new parse task or RabbitMQ message.
     */
    @Test
    void uploadDuplicatePdfReturnsPaperDuplicateConflict() throws Exception {
        byte[] pdfBytes = "%PDF-1.7\nduplicate-paper-payload".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile first = new MockMultipartFile("file", "dup.pdf", "application/pdf", pdfBytes);
        MockMultipartFile second = new MockMultipartFile("file", "dup.pdf", "application/pdf", pdfBytes);
        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .file(first)
                        .param("copyrightConfirmed", "true")
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isOk());
        Integer papersBefore = jdbcTemplate.queryForObject("select count(*) from papers", Integer.class);
        Integer tasksBefore = jdbcTemplate.queryForObject("select count(*) from paper_parse_tasks", Integer.class);
        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .file(second)
                        .param("copyrightConfirmed", "true")
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAPER_DUPLICATE"))
                .andExpect(jsonPath("$.paperId").isNumber())
                .andExpect(jsonPath("$.parseTaskId").isNumber())
                .andExpect(jsonPath("$.paperStatus").value("PROCESSING"));
        Integer papersAfter = jdbcTemplate.queryForObject("select count(*) from papers", Integer.class);
        Integer tasksAfter = jdbcTemplate.queryForObject("select count(*) from paper_parse_tasks", Integer.class);
        assertThat(papersAfter).isEqualTo(papersBefore);
        assertThat(tasksAfter).isEqualTo(tasksBefore);
    }
    @Test
    void streamPaperFileReturnsOwnedPdf() throws Exception {
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                        """,
                4001L,
                3001L,
                1001L,
                "attention.pdf",
                "knowledge-bases/3001/papers/attention.pdf",
                "application/pdf",
                (long) PDF_BYTES.length,
                "PARSED"
        );
        when(paperObjectStorage.open("knowledge-bases/3001/papers/attention.pdf"))
                .thenReturn(new ByteArrayInputStream(PDF_BYTES));

        mockMvc.perform(get("/api/v1/papers/{paperId}/file", 4001L)
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("Accept-Ranges", "bytes"))
                .andExpect(header().longValue("Content-Length", PDF_BYTES.length))
                .andExpect(header().string("Content-Disposition", containsString("attention.pdf")))
                .andExpect(content().bytes(PDF_BYTES));
        verify(paperObjectStorage).open("knowledge-bases/3001/papers/attention.pdf");
    }

    @Test
    void streamPaperFileReturnsSingleByteRanges() throws Exception {
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                        """,
                4001L, 3001L, 1001L, "attention.pdf", "knowledge-bases/3001/papers/attention.pdf",
                "application/pdf", (long) PDF_BYTES.length, "PARSED"
        );
        when(paperObjectStorage.openRange("knowledge-bases/3001/papers/attention.pdf", 2, 4))
                .thenAnswer(invocation -> new ByteArrayInputStream("DF-1".getBytes(StandardCharsets.UTF_8)));
        when(paperObjectStorage.openRange("knowledge-bases/3001/papers/attention.pdf", 10, 4))
                .thenAnswer(invocation -> new ByteArrayInputStream("est!".getBytes(StandardCharsets.UTF_8)));

        mockMvc.perform(get("/api/v1/papers/{paperId}/file", 4001L)
                        .header("Authorization", "Bearer " + login("demo"))
                        .header("Range", "bytes=2-5"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string("Accept-Ranges", "bytes"))
                .andExpect(header().string("Content-Range", "bytes 2-5/14"))
                .andExpect(header().longValue("Content-Length", 4))
                .andExpect(content().bytes("DF-1".getBytes(StandardCharsets.UTF_8)));
        verify(paperObjectStorage).openRange("knowledge-bases/3001/papers/attention.pdf", 2, 4);

        mockMvc.perform(get("/api/v1/papers/{paperId}/file", 4001L)
                        .header("Authorization", "Bearer " + login("demo"))
                        .header("Range", "bytes=10-"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string("Content-Range", "bytes 10-13/14"))
                .andExpect(content().bytes("est!".getBytes(StandardCharsets.UTF_8)));
        verify(paperObjectStorage).openRange("knowledge-bases/3001/papers/attention.pdf", 10, 4);

        mockMvc.perform(get("/api/v1/papers/{paperId}/file", 4001L)
                        .header("Authorization", "Bearer " + login("demo"))
                        .header("Range", "bytes=-4"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string("Content-Range", "bytes 10-13/14"))
                .andExpect(content().bytes("est!".getBytes(StandardCharsets.UTF_8)));
        verify(paperObjectStorage, org.mockito.Mockito.times(2))
                .openRange("knowledge-bases/3001/papers/attention.pdf", 10, 4);
    }

    @Test
    void streamPaperFileRejectsInvalidOrMultipleRanges() throws Exception {
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                        """,
                4001L, 3001L, 1001L, "attention.pdf", "knowledge-bases/3001/papers/attention.pdf",
                "application/pdf", (long) PDF_BYTES.length, "PARSED"
        );

        for (String range : new String[]{"bytes=14-20", "bytes=0-1,4-5"}) {
            mockMvc.perform(get("/api/v1/papers/{paperId}/file", 4001L)
                            .header("Authorization", "Bearer " + login("demo"))
                            .header("Range", range))
                    .andExpect(status().isRequestedRangeNotSatisfiable())
                    .andExpect(header().string("Accept-Ranges", "bytes"))
                    .andExpect(header().string("Content-Range", "bytes */14"))
                    .andExpect(content().bytes(new byte[0]));
        }
        verifyNoInteractions(paperObjectStorage);
    }

    @Test
    void streamPaperFileRejectsOtherUser() throws Exception {
        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1002L,
                "other",
                passwordEncoder.encode("password123"),
                "ENABLED",
                true,
                true
        );
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                        """,
                4002L,
                3001L,
                1002L,
                "private.pdf",
                "private.pdf",
                "application/pdf",
                8L,
                "PARSED"
        );

        mockMvc.perform(get("/api/v1/papers/{paperId}/file", 4002L)
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(paperObjectStorage);
    }

    @Test
    void streamPaperFileReturns404ForMissingPaper() throws Exception {
        mockMvc.perform(get("/api/v1/papers/{paperId}/file", 99999L)
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isNotFound());
    }

    @Test
    void batchDeleteRejectsMixedOwnershipWithoutDeletingOwnedPaper() throws Exception {
        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1002L, "other", passwordEncoder.encode("password123"), "ENABLED", true, true);
        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                        """,
                3002L, 1002L, "Other Papers", "CV", "Owned by other", "[]", "PRIVATE", "computer-science");
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp),
                               (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                        """,
                4001L, 3001L, 1001L, "owned.pdf", "owned.pdf", "application/pdf", 100L, "PARSED",
                4002L, 3002L, 1002L, "private.pdf", "private.pdf", "application/pdf", 100L, "PARSED");

        mockMvc.perform(post("/api/v1/papers/batch-delete")
                        .header("Authorization", "Bearer " + login("demo"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paperIds\":[4001,4002]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PAPER_FORBIDDEN"));

        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from papers where id in (4001,4002)", Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from deletion_jobs", Integer.class)).isZero();
    }

    private String login(String username) throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "password123"
                        ))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode root = objectMapper.readTree(response);
        return root.get("accessToken").asText();
    }
}
