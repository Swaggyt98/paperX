alter table papers
    add column embedding_status varchar(30) not null default 'NOT_STARTED',
    add column embedding_error_code varchar(80) null,
    add column embedding_error_message varchar(1000) null,
    add column indexed_at timestamp null;
