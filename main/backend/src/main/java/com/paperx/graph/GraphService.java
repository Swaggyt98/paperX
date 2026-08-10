package com.paperx.graph;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paperx.knowledgebase.KnowledgeBaseRepository;
import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
public class GraphService {

    private static final Logger log = LoggerFactory.getLogger(GraphService.class);

    private static final List<String> TOPIC_TYPES = List.of("PAPER", "TOPIC");
    private static final List<String> MTD_TYPES = List.of("PAPER", "METHOD", "TASK", "DATASET");
    private static final List<String> PAPER_RELATIONS_TYPES = List.of("PAPER");
    // Count checks must use the *derived* types only, otherwise existing
    // PAPER nodes make the count non-zero and derivation is skipped.
    private static final List<String> TOPIC_DERIVED_TYPES = List.of("TOPIC");
    private static final List<String> MTD_DERIVED_TYPES = List.of("METHOD", "TASK", "DATASET");

    private static final double TOPIC_CLUSTER_THRESHOLD = 0.3;
    private static final int TOPIC_CLUSTER_LABEL_TOKENS = 5;
    private static final int RELATED_PARAGRAPH_LIMIT = 5;

    private static final Set<String> STOPWORDS = Set.of(
            "the", "a", "an", "and", "or", "of", "in", "on", "to", "for", "with", "by",
            "is", "are", "was", "were", "be", "been", "being", "this", "that", "these",
            "those", "we", "our", "their", "its", "as", "at", "from", "into", "but", "not"
    );

    private final GraphRepository repository;
    private final KnowledgeBaseRepository knowledgeBaseRepository;
    private final UserAccountRepository userAccountRepository;
    private final ObjectMapper objectMapper;

    @Autowired
    public GraphService(GraphRepository repository,
                        KnowledgeBaseRepository knowledgeBaseRepository,
                        UserAccountRepository userAccountRepository,
                        ObjectMapper objectMapper) {
        this.repository = repository;
        this.knowledgeBaseRepository = knowledgeBaseRepository;
        this.userAccountRepository = userAccountRepository;
        this.objectMapper = objectMapper;
    }

    public GraphResponse getOrGeneratePaperRelations(Long kbId, String username) {
        UserAccount user = lookupUser(username);
        verifyKbOwnership(kbId, user.id());

        if (repository.countNodesByKbIdAndTypes(kbId, PAPER_RELATIONS_TYPES) == 0) {
            deriveAndPersistPaperRelations(kbId);
            return readGraph(kbId, PAPER_RELATIONS_TYPES, true);
        }
        return readGraph(kbId, PAPER_RELATIONS_TYPES, false);
    }

    public GraphResponse getOrGenerateTopicClusters(Long kbId, String username) {
        UserAccount user = lookupUser(username);
        verifyKbOwnership(kbId, user.id());

        if (repository.countNodesByKbIdAndTypes(kbId, TOPIC_DERIVED_TYPES) == 0) {
            deriveAndPersistTopicClusters(kbId);
            return readGraph(kbId, TOPIC_TYPES, true);
        }
        return readGraph(kbId, TOPIC_TYPES, false);
    }

    public GraphResponse getOrGenerateMethodTaskDataset(Long kbId, String username) {
        UserAccount user = lookupUser(username);
        verifyKbOwnership(kbId, user.id());

        if (repository.countNodesByKbIdAndTypes(kbId, MTD_DERIVED_TYPES) == 0) {
            deriveAndPersistMtd(kbId);
            return readGraph(kbId, MTD_TYPES, true);
        }
        return readGraph(kbId, MTD_TYPES, false);
    }

    public GraphNodeDetail getNodeDetail(Long nodeId, String username) {
        UserAccount user = lookupUser(username);
        GraphNode node = repository.findNodeById(nodeId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Graph node not found."));
        verifyKbOwnership(node.kbId(), user.id());

        List<RelatedPaper> relatedPapers = repository.findRelatedPapersForNode(nodeId);
        List<RelatedParagraph> relatedParagraphs = repository.findRelatedParagraphsForNode(nodeId, RELATED_PARAGRAPH_LIMIT);
        return new GraphNodeDetail(
                node.id(), node.kbId(), node.nodeType(), node.label(),
                node.paperId(), node.propertiesJson(),
                relatedPapers, relatedParagraphs
        );
    }

    private GraphResponse readGraph(Long kbId, List<String> nodeTypes, boolean generated) {
        List<GraphNode> nodes = repository.findNodesByKbId(kbId).stream()
                .filter(n -> nodeTypes.contains(n.nodeType()))
                .collect(Collectors.toList());
        Set<Long> nodeIds = nodes.stream().map(GraphNode::id).collect(Collectors.toSet());
        List<GraphEdge> edges = repository.findEdgesByKbId(kbId).stream()
                .filter(e -> nodeIds.contains(e.sourceId()) && nodeIds.contains(e.targetId()))
                .collect(Collectors.toList());
        return new GraphResponse(nodes, edges, generated);
    }

    private void verifyKbOwnership(Long kbId, Long userId) {
        boolean owned = knowledgeBaseRepository.findByOwnerId(userId).stream()
                .anyMatch(kb -> kb.id().equals(kbId));
        if (!owned) {
            throw new ResponseStatusException(FORBIDDEN, "Knowledge base forbidden.");
        }
    }

    private UserAccount lookupUser(String username) {
        return userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
    }

    @Transactional
    protected void deriveAndPersistPaperRelations(Long kbId) {
        log.info("deriving paper relations for kb {}", kbId);
        List<GraphRepository.PaperCardRecord> cards = repository.findPaperCardsByKbId(kbId);
        if (cards.size() < 2) {
            log.debug("kb {} has {} cards, skip paper-relations derivation", kbId, cards.size());
            return;
        }

        Map<Long, GraphNode> paperIdToNode = new HashMap<>();
        for (GraphRepository.PaperCardRecord card : cards) {
            GraphNode node = repository.findOrCreatePaperNode(kbId, card.paperId(), card.label());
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
                    repository.createEdge(na.id(), nb.id(), "SHARES_DATASET", sharedDatasets.length);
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

    @Transactional
    protected void deriveAndPersistTopicClusters(Long kbId) {
        log.info("deriving topic clusters for kb {}", kbId);
        List<GraphRepository.PaperCardRecord> cards = repository.findPaperCardsByKbId(kbId);
        if (cards.size() < 2) {
            log.debug("kb {} has {} papers, skip topic clusters", kbId, cards.size());
            return;
        }

        List<Long> paperNodeIds = new ArrayList<>();
        List<Long> paperIds = new ArrayList<>();
        List<Set<String>> paperTokens = new ArrayList<>();
        for (GraphRepository.PaperCardRecord card : cards) {
            GraphNode node = repository.findOrCreatePaperNode(kbId, card.paperId(), card.label());
            paperIds.add(card.paperId());
            paperNodeIds.add(node.id());
            paperTokens.add(splitTokens(card.method() + " " + card.researchProblem()));
        }

        List<TopicCluster> clusters = new ArrayList<>();
        for (int i = 0; i < cards.size(); i++) {
            Long pid = paperIds.get(i);
            Long paperNodeId = paperNodeIds.get(i);
            Set<String> tokens = paperTokens.get(i);

            TopicCluster best = null;
            double bestSim = 0.0;
            for (TopicCluster c : clusters) {
                double sim = jaccard(tokens, c.tokens);
                if (sim > bestSim) {
                    bestSim = sim;
                    best = c;
                }
            }
            if (best != null && bestSim >= TOPIC_CLUSTER_THRESHOLD) {
                best.paperIds.add(pid);
                best.paperNodeIds.add(paperNodeId);
                best.tokens.addAll(tokens);
                best.bestSimilarities.put(pid, bestSim);
            } else {
                TopicCluster fresh = new TopicCluster();
                fresh.paperIds.add(pid);
                fresh.paperNodeIds.add(paperNodeId);
                fresh.tokens.addAll(tokens);
                fresh.bestSimilarities.put(pid, 1.0);
                clusters.add(fresh);
            }
        }

        for (TopicCluster c : clusters) {
            String label = pickTopTokensLabel(c.tokens, TOPIC_CLUSTER_LABEL_TOKENS);
            String props = serializeProperties(c.paperIds);
            GraphNode topicNode = repository.createEntityNode(kbId, "TOPIC", label, props);
            for (int i = 0; i < c.paperIds.size(); i++) {
                Long pid = c.paperIds.get(i);
                Long paperNodeId = c.paperNodeIds.get(i);
                double weight = c.bestSimilarities.getOrDefault(pid, 1.0);
                repository.createEdge(paperNodeId, topicNode.id(), "BELONGS_TO_TOPIC", weight);
            }
        }
    }

    @Transactional
    protected void deriveAndPersistMtd(Long kbId) {
        log.info("deriving method-task-dataset graph for kb {}", kbId);
        List<GraphRepository.PaperCardRecord> cards = repository.findPaperCardsByKbId(kbId);
        if (cards.isEmpty()) {
            return;
        }

        Map<Long, GraphNode> paperIdToNode = new HashMap<>();
        Map<String, List<Long>> methodPapers = new LinkedHashMap<>();
        Map<String, List<Long>> taskPapers = new LinkedHashMap<>();
        Map<String, List<Long>> datasetPapers = new LinkedHashMap<>();

        for (GraphRepository.PaperCardRecord card : cards) {
            GraphNode paperNode = repository.findOrCreatePaperNode(kbId, card.paperId(), card.label());
            paperIdToNode.put(card.paperId(), paperNode);

            for (String tok : splitTokens(card.method())) {
                methodPapers.computeIfAbsent(tok, k -> new ArrayList<>()).add(card.paperId());
            }
            for (String tok : splitTokens(card.datasets())) {
                datasetPapers.computeIfAbsent(tok, k -> new ArrayList<>()).add(card.paperId());
            }
            for (String tok : splitTokens(card.researchProblem())) {
                taskPapers.computeIfAbsent(tok, k -> new ArrayList<>()).add(card.paperId());
            }
        }

        for (Map.Entry<String, List<Long>> e : methodPapers.entrySet()) {
            String props = serializeProperties(e.getValue());
            GraphNode entity = repository.createEntityNode(kbId, "METHOD", e.getKey(), props);
            for (Long pid : e.getValue()) {
                repository.createEdge(paperIdToNode.get(pid).id(), entity.id(), "USES_METHOD", 1.0);
            }
        }
        for (Map.Entry<String, List<Long>> e : taskPapers.entrySet()) {
            String props = serializeProperties(e.getValue());
            GraphNode entity = repository.createEntityNode(kbId, "TASK", e.getKey(), props);
            for (Long pid : e.getValue()) {
                repository.createEdge(paperIdToNode.get(pid).id(), entity.id(), "ADDRESSES_TASK", 1.0);
            }
        }
        for (Map.Entry<String, List<Long>> e : datasetPapers.entrySet()) {
            String props = serializeProperties(e.getValue());
            GraphNode entity = repository.createEntityNode(kbId, "DATASET", e.getKey(), props);
            for (Long pid : e.getValue()) {
                repository.createEdge(paperIdToNode.get(pid).id(), entity.id(), "USES_DATASET", 1.0);
            }
        }
    }

    private String serializeProperties(List<Long> paperIds) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("paperIds", paperIds);
        try {
            return objectMapper.writeValueAsString(m);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize graph node properties", e);
        }
    }

    private String pickTopTokensLabel(Set<String> tokens, int k) {
        List<String> sorted = tokens.stream().sorted().limit(k).collect(Collectors.toList());
        return String.join(" ", sorted);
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
                .filter(s -> !s.isEmpty() && s.length() > 2 && !STOPWORDS.contains(s))
                .collect(Collectors.toCollection(HashSet::new));
    }

    private double jaccardSimilarity(String a, String b) {
        return jaccard(splitTokens(a), splitTokens(b));
    }

    private double jaccard(Set<String> a, Set<String> b) {
        if (a == null || a.isEmpty() || b == null || b.isEmpty()) return 0.0;
        Set<String> intersection = new HashSet<>(a);
        intersection.retainAll(b);
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        if (union.isEmpty()) return 0.0;
        return (double) intersection.size() / union.size();
    }

    private static class TopicCluster {
        final List<Long> paperIds = new ArrayList<>();
        final List<Long> paperNodeIds = new ArrayList<>();
        final Set<String> tokens = new HashSet<>();
        final Map<Long, Double> bestSimilarities = new HashMap<>();
    }
}