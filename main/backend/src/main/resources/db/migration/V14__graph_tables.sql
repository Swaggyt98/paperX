CREATE TABLE graph_nodes (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    kb_id BIGINT NOT NULL,
    node_type VARCHAR(30) NOT NULL,
    label VARCHAR(500) NOT NULL,
    paper_id BIGINT NULL,
    properties_json JSON NULL,
    CONSTRAINT fk_graph_nodes_kb FOREIGN KEY (kb_id) REFERENCES knowledge_bases(id),
    CONSTRAINT fk_graph_nodes_paper FOREIGN KEY (paper_id) REFERENCES papers(id) ON DELETE CASCADE,
    INDEX idx_graph_nodes_kb (kb_id)
);

CREATE TABLE graph_edges (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    kb_id BIGINT NOT NULL,
    source_id BIGINT NOT NULL,
    target_id BIGINT NOT NULL,
    edge_type VARCHAR(30) NOT NULL,
    evidence_paragraph_id BIGINT NULL,
    weight DOUBLE NOT NULL DEFAULT 1.0,
    CONSTRAINT fk_graph_edges_kb FOREIGN KEY (kb_id) REFERENCES knowledge_bases(id),
    CONSTRAINT fk_graph_edges_source FOREIGN KEY (source_id) REFERENCES graph_nodes(id) ON DELETE CASCADE,
    CONSTRAINT fk_graph_edges_target FOREIGN KEY (target_id) REFERENCES graph_nodes(id) ON DELETE CASCADE,
    INDEX idx_graph_edges_kb (kb_id)
);
