package com.paperx.citation;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CitationApiTest {
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;
    String ownerToken;
    String otherToken;

    @BeforeEach
    void setUp() throws Exception {
        clearData();
        insertUser(1001, "demo");
        insertUser(1002, "other");
        jdbcTemplate.update("insert into roles (id,code,name) values (2001,'USER','User')");
        jdbcTemplate.update("insert into user_roles (user_id,role_id) values (1001,2001),(1002,2001)");
        jdbcTemplate.update("insert into knowledge_bases (id,owner_id,name,research_area,description,tags_json,visibility,domain) values (3001,1001,'KB','NLP','QA','[]','PRIVATE','cs')");
        jdbcTemplate.update("insert into papers (id,knowledge_base_id,owner_id,original_filename,object_key,content_type,file_size,status) values (4001,3001,1001,'attention.pdf','papers/4001','application/pdf',100,'READY')");
        jdbcTemplate.update("insert into paper_paragraphs (id,paper_id,page_no,paragraph_index,text,location_json,chunk_id) values (7001,4001,3,0,'Current paragraph.',cast(? as json),'chunk-1')", location(144.0));
        jdbcTemplate.update("insert into qa_sessions (id,knowledge_base_id,user_id,title) values (6101,3001,1001,'Session')");
        jdbcTemplate.update("insert into qa_messages (id,session_id,role,content,answer_mode,evidence_level,status) values (6201,6101,'ASSISTANT','Answer','concise','HIGH','SUCCEEDED')");
        jdbcTemplate.update("insert into qa_citations (id,message_id,paper_id,paragraph_id,page_no,quote_text,location_json,support_claim,citation_label) values (6301,6201,4001,7001,3,'Citation snapshot.',cast(? as json),'Claim','C1')", location(72.0));
        jdbcTemplate.update("insert into qa_citations (id,message_id,paper_id,paragraph_id,page_no,quote_text,location_json,support_claim,citation_label) values (6302,6201,4001,7001,3,'No location snapshot.',null,'Claim','C2')");
        ownerToken = login("demo");
        otherToken = login("other");
    }

    @AfterEach void tearDown() { clearData(); }

    @Test
    void citeApi001OwnerGetsCitationOwnedSnapshot() throws Exception {
        mockMvc.perform(get("/api/v1/citations/{citationId}", 6301L).header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citationId").value(6301))
                .andExpect(jsonPath("$.quoteText").value("Citation snapshot."))
                .andExpect(jsonPath("$.paperTitle").value("attention.pdf"))
                .andExpect(jsonPath("$.paragraphId").value(7001))
                .andExpect(jsonPath("$.pageNo").value(3))
                .andExpect(jsonPath("$.location.lineRects[0][0]").value(72.0));
    }

    @Test
    void citationWithoutLocationSnapshotOmitsLocation() throws Exception {
        mockMvc.perform(get("/api/v1/citations/{citationId}", 6302L).header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.location").doesNotExist());
    }

    @Test
    void citationSnapshotSurvivesParagraphReplacement() throws Exception {
        jdbcTemplate.update("delete from paper_paragraphs where id = ?", 7001L);
        jdbcTemplate.update("insert into paper_paragraphs (id,paper_id,page_no,paragraph_index,text,location_json,chunk_id) values (7002,4001,4,0,'Reparsed paragraph.',cast(? as json),'chunk-2')", location(216.0));

        assertThat(jdbcTemplate.queryForObject("select count(*) from qa_citations where id = 6301", Integer.class))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForMap("select paragraph_id,page_no,quote_text,location_json from qa_citations where id = 6301"))
                .containsEntry("paragraph_id", null)
                .containsEntry("page_no", 3)
                .containsEntry("quote_text", "Citation snapshot.");
        assertThat(objectMapper.readTree(jdbcTemplate.queryForObject(
                "select location_json from qa_citations where id = 6301", String.class)))
                .isEqualTo(objectMapper.readTree(location(72.0)));

        mockMvc.perform(get("/api/v1/citations/{citationId}", 6301L).header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quoteText").value("Citation snapshot."))
                .andExpect(jsonPath("$.paragraphId").doesNotExist())
                .andExpect(jsonPath("$.pageNo").value(3))
                .andExpect(jsonPath("$.location.lineRects[0][0]").value(72.0));
    }

    @Test
    void deletingPaperStillDeletesCitationSnapshot() {
        jdbcTemplate.update("delete from paper_paragraphs where paper_id = ?", 4001L);
        jdbcTemplate.update("delete from papers where id = ?", 4001L);

        assertThat(jdbcTemplate.queryForObject("select count(*) from qa_citations where paper_id = 4001", Integer.class))
                .isZero();
    }

    @Test
    void citationForeignKeysMatchSnapshotLifetimes() {
        assertThat(jdbcTemplate.queryForObject(
                "select is_nullable from information_schema.columns where table_schema=database() and table_name='qa_citations' and column_name='paragraph_id'",
                String.class)).isEqualTo("YES");
        assertThat(jdbcTemplate.queryForObject(
                "select delete_rule from information_schema.referential_constraints where constraint_schema=database() and constraint_name='fk_qa_citations_paragraph'",
                String.class)).isEqualTo("SET NULL");
        assertThat(jdbcTemplate.queryForObject(
                "select delete_rule from information_schema.referential_constraints where constraint_schema=database() and constraint_name='fk_qa_citations_paper'",
                String.class)).isEqualTo("CASCADE");
    }

    @Test
    void citeInt001OtherUserCannotReadCitation() throws Exception {
        mockMvc.perform(get("/api/v1/citations/{citationId}", 6301L).header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CITE_NOT_FOUND"));
    }

    @Test
    void unknownCitationReturnsStableNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/citations/{citationId}", 6999L).header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CITE_NOT_FOUND"));
    }

    private void insertUser(long id, String username) {
        jdbcTemplate.update("insert into users (id,username,password_hash,status,paid_enabled,whitelist_enabled,created_at) values (?,?,?,?,?,?,current_timestamp)", id, username, new BCryptPasswordEncoder().encode("password123"), "ENABLED", true, true);
    }
    private String location(double x) {
        return "{\"pageNo\":3,\"pageWidth\":612.0,\"pageHeight\":792.0,\"sourceRotation\":0,\"lineRects\":[[" + x + ",650.0,518.0,665.0]]}";
    }
    private String login(String username) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", "password123"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("accessToken").asText();
    }
    private void clearData() {
        jdbcTemplate.update("delete from retrieval_records"); jdbcTemplate.update("delete from qa_citations");
        jdbcTemplate.update("delete from qa_messages"); jdbcTemplate.update("delete from qa_sessions");
        jdbcTemplate.update("delete from paper_paragraphs"); jdbcTemplate.update("delete from paper_parse_tasks");
        jdbcTemplate.update("delete from papers"); jdbcTemplate.update("delete from graph_nodes"); jdbcTemplate.update("delete from graph_edges"); jdbcTemplate.update("delete from knowledge_bases");
        jdbcTemplate.update("delete from user_roles"); jdbcTemplate.update("delete from login_sessions");
        jdbcTemplate.update("delete from roles"); jdbcTemplate.update("delete from deletion_checks");
        jdbcTemplate.update("delete from deletion_jobs");
        jdbcTemplate.update("delete from users");
    }
}
