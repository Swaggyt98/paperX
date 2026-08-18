-- V20: PDF parser v2 — 3 carrying tables + paper_paragraphs/qa_citations column extensions.
--
-- * paper_figures / paper_tables / paper_formulas hold Docling-extracted artefacts.
--   Each row is uniquely keyed by (paper_id, <figure_no|table_no|formula_no>) so the
--   repository can DELETE+INSERT atomically. ON DELETE CASCADE ensures paper deletion
--   clears the artefacts via FK without an explicit DeletionService branch.
-- * paper_paragraphs gains block_type (TEXT/TABLE/CAPTION/LIST/...) and parsed_by
--   (DOCLING/PYMUPDF/...) so downstream consumers can distinguish source blocks.
-- * qa_citations gains kind / target_no / caption so QA can cite figures/tables/
--   formulas in addition to paragraphs (paper_id+target_no validate against the
--   matching carrying table when kind != PARAGRAPH).
-- * papers gains file_etag for parse-callback idempotency: identical etag -> skip
--   re-persisting artefacts.
--
-- V20 is one-shot. Flyway checksum prevents accidental re-runs; idempotency on
-- re-application is intentionally not provided.

create table paper_figures (
    id bigint primary key auto_increment,
    paper_id bigint not null,
    figure_no int not null,
    caption text null,
    page_no int not null,
    bbox_json json not null,
    created_at timestamp not null default current_timestamp,
    unique key uk_paper_figure (paper_id, figure_no),
    constraint fk_paper_figures_paper foreign key (paper_id) references papers (id) on delete cascade
) engine=InnoDB;

create table paper_tables (
    id bigint primary key auto_increment,
    paper_id bigint not null,
    table_no int not null,
    caption text null,
    page_no int not null,
    bbox_json json not null,
    rows_json longtext not null,
    created_at timestamp not null default current_timestamp,
    unique key uk_paper_table (paper_id, table_no),
    constraint fk_paper_tables_paper foreign key (paper_id) references papers (id) on delete cascade
) engine=InnoDB;

create table paper_formulas (
    id bigint primary key auto_increment,
    paper_id bigint not null,
    formula_no int not null,
    page_no int not null,
    bbox_json json not null,
    latex text null,
    display_mode varchar(16) not null default 'display',
    created_at timestamp not null default current_timestamp,
    unique key uk_paper_formula (paper_id, formula_no),
    constraint fk_paper_formulas_paper foreign key (paper_id) references papers (id) on delete cascade
) engine=InnoDB;

alter table paper_paragraphs
    add column block_type varchar(16) not null default 'TEXT',
    add column parsed_by varchar(16) not null default 'DOCLING';

alter table qa_citations
    add column kind varchar(16) not null default 'PARAGRAPH',
    add column target_no int null,
    add column caption text null;

alter table papers
    add column file_etag varchar(64) null;
