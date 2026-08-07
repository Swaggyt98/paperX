package com.paperx.knowledgebase;

import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Composes the dashboard counters that {@link KnowledgeBaseController}
 * exposes under {@code GET /api/v1/knowledge-bases/{id}/stats}.
 *
 * <p>All inputs come from {@link KnowledgeBaseStatsRepository} and the
 * owner check delegates to {@link KnowledgeBaseRepository#findByOwnerId}
 * so the controller does not need to know the rule. Rates are rounded to
 * four decimals to keep the JSON stable across cultures.
 */
@Service
public class KnowledgeBaseStatsService {
    private final UserAccountRepository userAccountRepository;
    private final KnowledgeBaseRepository knowledgeBaseRepository;
    private final KnowledgeBaseStatsRepository statsRepository;

    public KnowledgeBaseStatsService(
            UserAccountRepository userAccountRepository,
            KnowledgeBaseRepository knowledgeBaseRepository,
            KnowledgeBaseStatsRepository statsRepository
    ) {
        this.userAccountRepository = userAccountRepository;
        this.knowledgeBaseRepository = knowledgeBaseRepository;
        this.statsRepository = statsRepository;
    }

    public KnowledgeBaseStatsResponse compute(String username, Long knowledgeBaseId) {
        UserAccount user = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
        boolean owned = knowledgeBaseRepository.findByOwnerId(user.id()).stream()
                .anyMatch(kb -> kb.id().equals(knowledgeBaseId));
        if (!owned) {
            throw new KnowledgeBaseForbiddenException();
        }

        KnowledgeBaseStatsRepository.PaperBreakdown papers = statsRepository.countPapersByStatus(knowledgeBaseId);
        long qaSessionsTotal = statsRepository.countQaSessions(knowledgeBaseId);
        long retrievalHits7d = statsRepository.countRetrievalHitsLast7Days(knowledgeBaseId);
        KnowledgeBaseStatsRepository.CitationWindow citationWindow = statsRepository.countCitationWindowLast7Days(knowledgeBaseId);

        double parseSuccessRate = roundRate(papers.parsed(), Math.max(papers.total(), 1L));
        double citationHitRate7d = roundRate(citationWindow.withCitation(), Math.max(citationWindow.total(), 1L));

        return new KnowledgeBaseStatsResponse(
                papers.total(),
                papers.parsed(),
                papers.processing(),
                papers.failed(),
                parseSuccessRate,
                qaSessionsTotal,
                retrievalHits7d,
                citationHitRate7d
        );
    }

    private static double roundRate(long numerator, long denominator) {
        if (denominator <= 0L) {
            return 0.0;
        }
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), 4, RoundingMode.HALF_UP)
                .doubleValue();
    }
}