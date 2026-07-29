package com.paperx.graph;

import com.paperx.knowledgebase.KnowledgeBaseRepository;
import com.paperx.knowledgebase.KnowledgeBaseResponse;
import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.FORBIDDEN;

@Service
public class GraphService {

    private static final Logger log = LoggerFactory.getLogger(GraphService.class);

    private final GraphRepository repository;
    private final KnowledgeBaseRepository knowledgeBaseRepository;
    private final UserAccountRepository userAccountRepository;

    @Autowired
    public GraphService(GraphRepository repository,
                        KnowledgeBaseRepository knowledgeBaseRepository,
                        UserAccountRepository userAccountRepository) {
        this.repository = repository;
        this.knowledgeBaseRepository = knowledgeBaseRepository;
        this.userAccountRepository = userAccountRepository;
    }

    public GraphResponse getOrGeneratePaperRelations(Long kbId, String username) {
        UserAccount user = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
        verifyKbOwnership(kbId, user.id());

        if (repository.countNodesByKbId(kbId) == 0) {
            deriveAndPersist(kbId);
            List<GraphNode> nodes = repository.findNodesByKbId(kbId);
            List<GraphEdge> edges = repository.findEdgesByKbId(kbId);
            return new GraphResponse(nodes, edges, true);
        }
        List<GraphNode> nodes = repository.findNodesByKbId(kbId);
        List<GraphEdge> edges = repository.findEdgesByKbId(kbId);
        return new GraphResponse(nodes, edges, false);
    }

    private void verifyKbOwnership(Long kbId, Long userId) {
        boolean owned = knowledgeBaseRepository.findByOwnerId(userId).stream()
                .anyMatch(kb -> kb.id().equals(kbId));
        if (!owned) {
            throw new ResponseStatusException(FORBIDDEN, "Knowledge base forbidden.");
        }
    }

    @Transactional
    protected void deriveAndPersist(Long kbId) {
        log.info("deriving paper relations for kb {}", kbId);
        List<GraphRepository.PaperCardRecord> cards = repository.findPaperCardsByKbId(kbId);
        if (cards.size() < 2) {
            log.debug("kb {} has {} cards, skip derivation", kbId, cards.size());
            return;
        }

        java.util.Map<Long, GraphNode> paperIdToNode = new java.util.HashMap<>();
        for (GraphRepository.PaperCardRecord card : cards) {
            GraphNode node = repository.createPaperNode(kbId, card.paperId(), card.label());
            paperIdToNode.put(card.paperId(), node);
        }

        for (int i = 0; i < cards.size(); i++) {
            for (int j = i + 1; j < cards.size(); j++) {
                GraphRepository.PaperCardRecord a = cards.get(i);
                GraphRepository.PaperCardRecord b = cards.get(j);
                GraphNode na = paperIdToNode.get(a.paperId());
                GraphNode nb = paperIdToNode.get(b.paperId());
                if (na == null || nb == null) continue;

                String[] sharedDatasets = sharedTokens(a.datasets(), b.datasets());
                if (sharedDatasets.length > 0) {
                    double weight = sharedDatasets.length;
                    repository.createEdge(na.id(), nb.id(), "SHARES_DATASET", weight);
                }
                if (sameMethod(a.method(), b.method())) {
                    repository.createEdge(na.id(), nb.id(), "SAME_METHOD", 1.0);
                }
                double similarity = jaccardSimilarity(a.researchProblem(), b.researchProblem());
                if (similarity >= 0.5) {
                    repository.createEdge(na.id(), nb.id(), "SIMILAR_PROBLEM", similarity);
                }
            }
        }
    }

    private boolean sameMethod(String a, String b) {
        if (a == null || b == null) return false;
        return a.trim().equalsIgnoreCase(b.trim());
    }

    private String[] sharedTokens(String a, String b) {
        if (a == null || a.isBlank() || b == null || b.isBlank()) return new String[0];
        Set<String> tokensA = splitTokens(a);
        Set<String> tokensB = splitTokens(b);
        tokensA.retainAll(tokensB);
        return tokensA.toArray(new String[0]);
    }

    private Set<String> splitTokens(String raw) {
        if (raw == null || raw.isBlank()) return Collections.emptySet();
        String normalized = raw.replace("[", " ").replace("]", " ").replace("\"", " ").toLowerCase(Locale.ROOT);
        return Arrays.stream(normalized.split("[,;\\s]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty() && s.length() > 1)
                .collect(Collectors.toCollection(HashSet::new));
    }

    private double jaccardSimilarity(String a, String b) {
        if (a == null || b == null) return 0.0;
        Set<String> tokensA = splitTokens(a);
        Set<String> tokensB = splitTokens(b);
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0.0;
        Set<String> intersection = new HashSet<>(tokensA);
        intersection.retainAll(tokensB);
        Set<String> union = new HashSet<>(tokensA);
        union.addAll(tokensB);
        if (union.isEmpty()) return 0.0;
        return (double) intersection.size() / union.size();
    }
}
