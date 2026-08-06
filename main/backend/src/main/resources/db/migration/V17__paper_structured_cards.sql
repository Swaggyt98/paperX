-- V17: introduce paper_structured_cards for structured reading cards (MVP).
--
-- Schema:
--   * One row per paper; UPSERT semantics keyed on paper_id.
--   * Nine content fields (research_problem / method / experiment_setup /
--     datasets / baselines / results / conclusions / limitations /
--     recommended_questions) are TEXT NULL. The generator may leave any
--     field blank when the paper does not provide that section.
--   * status state machine: PENDING -> SUCCEEDED | FAILED; an external
--     regenerate path may flip back to PENDING but never directly from a
--     terminal state without an explicit user action.
--   * error_code / error_message populated only when status = FAILED.
--   * ON DELETE CASCADE on paper_id means paper deletion clears cards
--     without an explicit DeletionService branch (FK only).
--   * CHECK constraint enforces the status enum so accidental writes of
--     e.g. 'success' or empty strings fail at the database boundary.

create table paper_structured_cards (
    id bigint not null auto_increment primary key,
    paper_id bigint not null,
    research_problem text null,
    method text null,
    experiment_setup text null,
    datasets text null,
    baselines text null,
    results text null,
    conclusions text null,
    limitations text null,
    recommended_questions text null,
    status varchar(20) not null,
    error_code varchar(64) null,
    error_message varchar(1000) null,
    generated_at timestamp null,
    updated_at timestamp not null default current_timestamp on update current_timestamp,
    constraint fk_paper_structured_cards_paper
        foreign key (paper_id) references papers (id) on delete cascade,
    constraint uq_paper_structured_cards_paper
        unique (paper_id),
    constraint chk_paper_structured_cards_status
        check (status in ('PENDING', 'SUCCEEDED', 'FAILED'))
);

create index idx_paper_structured_cards_paper
    on paper_structured_cards (paper_id);