package com.paperx.graph;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Types;
import java.util.List;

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

    @Transactional
    public GraphNode createPaperNode(Long kbId, Long paperId, String label) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "insert into graph_nodes (kb_id, node_type, label, paper_id) values (?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, kbId);
            statement.setString(2, "PAPER");
            statement.setString(3, label);
            statement.setLong(4, paperId);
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

    public int deleteByPaperId(Long paperId) {
        return jdbcTemplate.update("delete from graph_nodes where paper_id = ?", paperId);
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
