package com.paperx.paper;

import com.paperx.config.SecurityConfig;
import com.paperx.config.InternalServiceTokenFilter;
import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Import({SecurityConfig.class, InternalServiceTokenFilter.class})
class CardOrchestrationServiceTest {

    private static final long PAPER_ID = 4501L;
    private static final long KB_ID = 3501L;

    @Autowired
    CardOrchestrationService service;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockBean
    PaperRepository paperRepository;

    @MockBean
    CardGenerationPublisher cardGenerationPublisher;

    @MockBean
    UserAccountRepository userAccountRepository;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from paper_structured_cards");
        jdbcTemplate.update("delete from paper_paragraphs");
        jdbcTemplate.update("delete from paper_parse_tasks");
        jdbcTemplate.update("delete from papers");
        jdbcTemplate.update("delete from knowledge_bases");
        jdbcTemplate.update("delete from user_roles");
        jdbcTemplate.update("delete from login_sessions");
        jdbcTemplate.update("delete from roles");
        jdbcTemplate.update("delete from deletion_checks");
        jdbcTemplate.update("delete from deletion_jobs");
        jdbcTemplate.update("delete from users");

        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1001L, "demo", "hash", "ENABLED", true, true);
        jdbcTemplate.update("insert into roles (id, code, name) values (?, ?, ?)", 2001L, "USER", "User");
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (?, ?)", 1001L, 2001L);
        jdbcTemplate.update(
                "insert into knowledge_bases (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)",
                KB_ID, 1001L, "kb", "ml", null, "[]", "PRIVATE", "ml");
        jdbcTemplate.update(
                "insert into papers (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, page_count, created_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)",
                PAPER_ID, KB_ID, 1001L, "p.pdf", "k/p.pdf", "application/pdf", 100L, "PARSED", 1);
    }

    @Test
    void initCardRowWritesPendingRowBeforeCommit() {
        when(paperRepository.findById(PAPER_ID))
                .thenReturn(Optional.of(new PaperResponse(PAPER_ID, KB_ID, 1001L, "p.pdf", "application/pdf", 100L, "PARSED", 1, null, null)));

        service.initCardRow(new PaperParsedEvent(PAPER_ID));
        Integer pendingCount = jdbcTemplate.queryForObject(
                "select count(*) from paper_structured_cards where paper_id = ? and status = 'PENDING'",
                Integer.class,
                PAPER_ID
        );
        assertThat(pendingCount).isEqualTo(1);
    }

    @Test
    void publishCardGenerationRunsAfterCommitWithStatusChecked() {
        when(paperRepository.findById(PAPER_ID))
                .thenReturn(Optional.of(new PaperResponse(PAPER_ID, KB_ID, 1001L, "p.pdf", "application/pdf", 100L, "PARSED", 1, null, null)));

        service.initCardRow(new PaperParsedEvent(PAPER_ID));
        service.publishCardGeneration(new PaperParsedEvent(PAPER_ID));

        verify(cardGenerationPublisher, times(1)).publishCardGeneration(PAPER_ID, KB_ID);
    }

    @Test
    void publishCardGenerationSkipsWhenPaperNotParsed() {
        jdbcTemplate.update("update papers set status = 'PROCESSING' where id = ?", PAPER_ID);
        when(paperRepository.findById(PAPER_ID))
                .thenReturn(Optional.of(new PaperResponse(PAPER_ID, KB_ID, 1001L, "p.pdf", "application/pdf", 100L, "PROCESSING", null, null, null)));

        service.initCardRow(new PaperParsedEvent(PAPER_ID));
        service.publishCardGeneration(new PaperParsedEvent(PAPER_ID));

        verifyNoInteractions(cardGenerationPublisher);
    }

    @Test
    void publishCardGenerationSkipsWhenPaperMissing() {
        when(paperRepository.findById(PAPER_ID)).thenReturn(Optional.empty());

        service.publishCardGeneration(new PaperParsedEvent(PAPER_ID));

        verifyNoInteractions(cardGenerationPublisher);
    }
}
