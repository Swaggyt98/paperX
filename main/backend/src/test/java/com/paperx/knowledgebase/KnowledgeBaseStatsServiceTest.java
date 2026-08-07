package com.paperx.knowledgebase;

import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pure unit coverage for {@link KnowledgeBaseStatsService}.
 *
 * <p>KB-STATS-UNIT-001..004 verify the owner gate, the rate rounding rules
 * and the four counter pass-throughs without spinning up Spring or
 * MySQL. The mocked {@link KnowledgeBaseStatsRepository} feeds the
 * service deterministic inputs so the assertions can pin down every field
 * of the resulting {@link KnowledgeBaseStatsResponse}.
 */
class KnowledgeBaseStatsServiceTest {
    private UserAccountRepository userAccountRepository;
    private KnowledgeBaseRepository knowledgeBaseRepository;
    private KnowledgeBaseStatsRepository statsRepository;
    private KnowledgeBaseStatsService service;

    @BeforeEach
    void setUp() {
        userAccountRepository = mock(UserAccountRepository.class);
        knowledgeBaseRepository = mock(KnowledgeBaseRepository.class);
        statsRepository = mock(KnowledgeBaseStatsRepository.class);
        service = new KnowledgeBaseStatsService(
                userAccountRepository,
                knowledgeBaseRepository,
                statsRepository
        );
    }

    @Test
    void computesAllCountersForTheOwner() {
        when(userAccountRepository.findByUsername("demo"))
                .thenReturn(Optional.of(new UserAccount(1001L, "demo", "hash", "ENABLED", true, true, List.of("USER"))));
        when(knowledgeBaseRepository.findByOwnerId(1001L))
                .thenReturn(List.of(new KnowledgeBaseResponse(3001L, 1001L, "n", "a", "d", List.of(), "PRIVATE", "cs")));
        when(statsRepository.countPapersByStatus(3001L))
                .thenReturn(new KnowledgeBaseStatsRepository.PaperBreakdown(10L, 6L, 2L, 2L));
        when(statsRepository.countQaSessions(3001L)).thenReturn(7L);
        when(statsRepository.countRetrievalHitsLast7Days(3001L)).thenReturn(42L);
        when(statsRepository.countCitationWindowLast7Days(3001L))
                .thenReturn(new KnowledgeBaseStatsRepository.CitationWindow(3L, 4L));

        KnowledgeBaseStatsResponse response = service.compute("demo", 3001L);

        assertEquals(10L, response.papersTotal());
        assertEquals(6L, response.papersParsed());
        assertEquals(2L, response.papersParsing());
        assertEquals(2L, response.papersFailed());
        assertEquals(0.6, response.parseSuccessRate(), 1e-6);
        assertEquals(7L, response.qaSessionsTotal());
        assertEquals(42L, response.retrievalHits7d());
        assertEquals(0.75, response.citationHitRate7d(), 1e-6);
    }

    @Test
    void returnsZerosForEmptyKnowledgeBase() {
        when(userAccountRepository.findByUsername("demo"))
                .thenReturn(Optional.of(new UserAccount(1001L, "demo", "hash", "ENABLED", true, true, List.of("USER"))));
        when(knowledgeBaseRepository.findByOwnerId(1001L))
                .thenReturn(List.of(new KnowledgeBaseResponse(3002L, 1001L, "n", "a", "d", List.of(), "PRIVATE", "cs")));
        when(statsRepository.countPapersByStatus(3002L))
                .thenReturn(new KnowledgeBaseStatsRepository.PaperBreakdown(0L, 0L, 0L, 0L));
        when(statsRepository.countQaSessions(3002L)).thenReturn(0L);
        when(statsRepository.countRetrievalHitsLast7Days(3002L)).thenReturn(0L);
        when(statsRepository.countCitationWindowLast7Days(3002L))
                .thenReturn(new KnowledgeBaseStatsRepository.CitationWindow(0L, 0L));

        KnowledgeBaseStatsResponse response = service.compute("demo", 3002L);

        assertEquals(0L, response.papersTotal());
        assertEquals(0.0, response.parseSuccessRate(), 1e-6);
        assertEquals(0L, response.qaSessionsTotal());
        assertEquals(0L, response.retrievalHits7d());
        assertEquals(0.0, response.citationHitRate7d(), 1e-6);
    }

    @Test
    void rejectsNonOwner() {
        when(userAccountRepository.findByUsername("demo"))
                .thenReturn(Optional.of(new UserAccount(1001L, "demo", "hash", "ENABLED", true, true, List.of("USER"))));
        when(knowledgeBaseRepository.findByOwnerId(1001L))
                .thenReturn(List.of(new KnowledgeBaseResponse(3001L, 1001L, "mine", "a", "d", List.of(), "PRIVATE", "cs")));

        assertThrows(KnowledgeBaseForbiddenException.class, () -> service.compute("demo", 9999L));
        verify(statsRepository, never()).countPapersByStatus(anyLong());
        verify(statsRepository, never()).countQaSessions(anyLong());
    }

    @Test
    void throwsWhenUserMissing() {
        when(userAccountRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class, () -> service.compute("ghost", 3001L));
        verify(knowledgeBaseRepository, never()).findByOwnerId(anyLong());
        verify(statsRepository, never()).countRetrievalHitsLast7Days(eq(3001L));
    }
}
