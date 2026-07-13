alter table paper_parse_tasks
    add column error_code varchar(80),
    add column error_message varchar(1000),
    add column started_at timestamp null,
    add column finished_at timestamp null;
