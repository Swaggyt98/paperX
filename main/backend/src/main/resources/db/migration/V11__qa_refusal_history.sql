alter table qa_messages
    add column missing_evidence_json json null after uncertainty,
    add column suggested_paper_directions_json json null after missing_evidence_json;
