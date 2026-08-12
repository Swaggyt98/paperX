package com.paperx.graph;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

@Repository
public class GraphRepository {

    public List<PaperCardRecord> findPaperCardsByKbId(Long kbId) {
        return jdbcTemplate.query(
                "select p.id, p.original_filename, c.method, c.datasets, c.research_problem " +
                        "from papers p left join paper_structured_cards c on c.paper_id = p.id " +
                        "where p.knowledge_base_id = ? and p.status = 'PARSED'",
                (rs, rowNum) -> new PaperCardRecord(
                        rs.getLong("id"),
                        rs.getString("original_filename"),
                        rs.getString("method"),
                        rs.getString("datasets"),
                        rs.getString("research_problem")
                ),
                kbId);
    }

    public record PaperCardRecord(
            Long paperId,
            String label,
            String method,
            String datasets,
            String researchProblem
    ) {}

    private final JdbcTemplate jdbcTemplate;

    public GraphRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public GraphNode findOrCreatePaperNode(Long kbId, Long paperId, String label) {
        Optional<GraphNode> existing = findPaperNodeByKbIdAndPaperId(kbId, paperId);
        if (existing.isPresent()) {
            return existing.get();
        }
        return insertNode(kbId, "PAPER", label, paperId, null);
    }

    public Optional<GraphNode> findPaperNodeByKbIdAndPaperId(Long kbId, Long paperId) {
        try {
            GraphNode node = jdbcTemplate.queryForObject(
                    "select id, kb_id, node_type, label, paper_id, properties_json from graph_nodes where kb_id = ? and paper_id = ? and node_type = 'PAPER' order by id limit 1",
                    (rs, rowNum) -> mapNode(rs),
                    kbId, paperId
            );
            return Optional.ofNullable(node);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            return Optional.empty();
        }
    }


    public GraphNode createPaperNode(Long kbId, Long paperId, String label) {
        return insertNode(kbId, "PAPER", label, paperId, null);
    }

    @Transactional
    public GraphNode createEntityNode(Long kbId, String nodeType, String label, String propertiesJson) {
        if (!Arrays.asList("TOPIC", "METHOD", "TASK", "DATASET").contains(nodeType)) {
            throw new IllegalArgumentException("Unsupported entity node type: " + nodeType);
        }
        return insertNode(kbId, nodeType, label, null, propertiesJson);
    }

    private GraphNode insertNode(Long kbId, String nodeType, String label, Long paperId, String propertiesJson) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "insert into graph_nodes (kb_id, node_type, label, paper_id, properties_json) values (?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, kbId);
            statement.setString(2, nodeType);
            statement.setString(3, label);
            if (paperId == null) {
                statement.setNull(4, java.sql.Types.BIGINT);
            } else {
                statement.setLong(4, paperId);
            }
            if (propertiesJson == null) {
                statement.setNull(5, java.sql.Types.OTHER);
            } else {
                statement.setString(5, propertiesJson);
            }
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Graph node id was not generated.");
        }
        return findNodeById(key.longValue()).orElseThrow();
    }

    public GraphEdge createEdge(Long sourceId, Long targetId, String edgeType, double weight) {
        Long kbId = findNodeById(sourceId).orElseThrow().kbId();
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "insert into graph_edges (kb_id, source_id, target_id, edge_type, weight) values (?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, kbId);
            statement.setLong(2, sourceId);
            statement.setLong(3, targetId);
            statement.setString(4, edgeType);
            statement.setDouble(5, weight);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Graph edge id was not generated.");
        }
        return findEdgeById(key.longValue()).orElseThrow();
    }

    public java.util.Optional<GraphNode> findNodeById(Long id) {
        List<GraphNode> nodes = jdbcTemplate.query(
                "select id, kb_id, node_type, label, paper_id, properties_json from graph_nodes where id = ?",
                (rs, rowNum) -> mapNode(rs),
                id);
        return nodes.stream().findFirst();
    }

    public java.util.Optional<GraphEdge> findEdgeById(Long id) {
        List<GraphEdge> edges = jdbcTemplate.query(
                "select id, kb_id, source_id, target_id, edge_type, evidence_paragraph_id, weight from graph_edges where id = ?",
                (rs, rowNum) -> mapEdge(rs),
                id);
        return edges.stream().findFirst();
    }

    public List<GraphNode> findNodesByKbId(Long kbId) {
        return jdbcTemplate.query(
                "select id, kb_id, node_type, label, paper_id, properties_json from graph_nodes where kb_id = ? order by id",
                (rs, rowNum) -> mapNode(rs),
                kbId);
    }

    public List<GraphEdge> findEdgesByKbId(Long kbId) {
        return jdbcTemplate.query(
                "select id, kb_id, source_id, target_id, edge_type, evidence_paragraph_id, weight from graph_edges where kb_id = ? order by id",
                (rs, rowNum) -> mapEdge(rs),
                kbId);
    }

    public int countNodesByKbId(Long kbId) {
        Integer count = jdbcTemplate.queryForObject(
                "select count(*) from graph_nodes where kb_id = ?", Integer.class, kbId);
        return count == null ? 0 : count;
    }

    public int countNodesByKbIdAndTypes(Long kbId, List<String> nodeTypes) {
        if (nodeTypes == null || nodeTypes.isEmpty()) return 0;
        String placeholders = String.join(",", java.util.Collections.nCopies(nodeTypes.size(), "?"));
        Object[] params = new Object[1 + nodeTypes.size()];
        params[0] = kbId;
        for (int i = 0; i < nodeTypes.size(); i++) params[i + 1] = nodeTypes.get(i);
        Integer count = jdbcTemplate.queryForObject(
                "select count(*) from graph_nodes where kb_id = ? and node_type in (" + placeholders + ")",
                Integer.class,
                params);
        return count == null ? 0 : count;
    }

    @Transactional
    public int deleteNodesByKbIdAndTypes(Long kbId, List<String> nodeTypes) {
        if (nodeTypes == null || nodeTypes.isEmpty()) return 0;
        String placeholders = String.join(",", java.util.Collections.nCopies(nodeTypes.size(), "?"));
        Object[] edgeParams = new Object[2 + nodeTypes.size() * 2];
        edgeParams[0] = kbId;
        for (int i = 0; i < nodeTypes.size(); i++) edgeParams[1 + i] = nodeTypes.get(i);
        edgeParams[1 + nodeTypes.size()] = kbId;
        for (int i = 0; i < nodeTypes.size(); i++) edgeParams[2 + nodeTypes.size() + i] = nodeTypes.get(i);

        jdbcTemplate.update(
                "delete from graph_edges where source_id in (select id from graph_nodes where kb_id = ? and node_type in (" + placeholders + ")) " +
                        "or target_id in (select id from graph_nodes where kb_id = ? and node_type in (" + placeholders + "))",
                edgeParams);

        Object[] delParams = new Object[1 + nodeTypes.size()];
        delParams[0] = kbId;
        for (int i = 0; i < nodeTypes.size(); i++) delParams[i + 1] = nodeTypes.get(i);
        return jdbcTemplate.update(
                "delete from graph_nodes where kb_id = ? and node_type in (" + placeholders + ")",
                delParams);
    }

    public int deleteByPaperId(Long paperId) {
        return jdbcTemplate.update("delete from graph_nodes where paper_id = ?", paperId);
    }

    @Transactional
    public int deleteOrphansByKbId(Long kbId) {
        return jdbcTemplate.update(
                """
                        delete n from graph_nodes n
                        left join graph_edges outgoing on outgoing.source_id = n.id
                        left join graph_edges incoming on incoming.target_id = n.id
                        where n.kb_id = ? and n.paper_id is null
                          and outgoing.id is null and incoming.id is null
                        """,
                kbId);
    }

    @Transactional
    public void deleteByKbId(Long kbId) {
        jdbcTemplate.update("delete from graph_edges where kb_id = ?", kbId);
        jdbcTemplate.update("delete from graph_nodes where kb_id = ?", kbId);
    }

    public List<RelatedPaper> findRelatedPapersForNode(Long nodeId) {
        return jdbcTemplate.query(
                "select p.id, p.original_filename, e.edge_type, e.weight " +
                        "from graph_edges e " +
                        "join graph_nodes s on s.id = e.source_id " +
                        "join graph_nodes t on t.id = e.target_id " +
                        "left join papers p on p.id = case when e.source_id = ? then t.paper_id else s.paper_id end " +
                        "where (e.source_id = ? or e.target_id = ?) and p.id is not null " +
                        "order by e.id",
                (rs, rowNum) -> new RelatedPaper(
                        rs.getLong("id"),
                        rs.getString("original_filename"),
                        rs.getString("edge_type"),
                        rs.getDouble("weight")
                ),
                nodeId, nodeId, nodeId);
    }

    public List<RelatedParagraph> findRelatedParagraphsForNode(Long nodeId, int limit) {
        return jdbcTemplate.query(
                "select pp.id, pp.paper_id, pp.page_no, pp.text, e.edge_type " +
                        "from graph_edges e " +
                        "left join paper_paragraphs pp on pp.id = e.evidence_paragraph_id " +
                        "where (e.source_id = ? or e.target_id = ?) and pp.id is not null " +
                        "order by e.id limit ?",
                (rs, rowNum) -> new RelatedParagraph(
                        rs.getLong("id"),
                        rs.getLong("paper_id"),
                        rs.getObject("page_no") == null ? null : rs.getInt("page_no"),
                        rs.getString("text"),
                        rs.getString("edge_type")
                ),
                nodeId, nodeId, limit);
    }

    private GraphNode mapNode(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new GraphNode(
                rs.getLong("id"),
                rs.getLong("kb_id"),
                rs.getString("node_type"),
                rs.getString("label"),
                rs.getObject("paper_id") == null ? null : rs.getLong("paper_id"),
                rs.getString("properties_json")
        );
    }

    private GraphEdge mapEdge(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new GraphEdge(
                rs.getLong("id"),
                rs.getLong("kb_id"),
                rs.getLong("source_id"),
                rs.getLong("target_id"),
                rs.getString("edge_type"),
                rs.getObject("evidence_paragraph_id") == null ? null : rs.getLong("evidence_paragraph_id"),
                rs.getDouble("weight")
        );
    }
}
