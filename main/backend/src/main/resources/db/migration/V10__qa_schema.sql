create table qa_sessions (
    id bigint primary key auto_increment,
    knowledge_base_id bigint not null,
    user_id bigint not null,
    title varchar(120) not null,
    created_at timestamp not null default current_timestamp,
    updated_at timestamp not null default current_timestamp on update current_timestamp,
    constraint fk_qa_sessions_kb foreign key (knowledge_base_id) references knowledge_bases (id),
    constraint fk_qa_sessions_user foreign key (user_id) references users (id),
    index idx_qa_sessions_kb_user_updated (knowledge_base_id, user_id, updated_at)
);

create table qa_messages (
    id bigint primary key auto_increment,
    session_id bigint not null,
    role varchar(20) not null,
    content longtext not null,
    answer_mode varchar(40) null,
    evidence_level varchar(20) null,
    status varchar(20) not null,
    error_code varchar(80) null,
    uncertainty varchar(2000) null,
    created_at timestamp not null default current_timestamp,
    constraint fk_qa_messages_session foreign key (session_id) references qa_sessions (id) on delete cascade,
    index idx_qa_messages_session_created (session_id, created_at, id)
);

create table qa_citations (
    id bigint primary key auto_increment,
    message_id bigint not null,
    paper_id bigint not null,
    paragraph_id bigint not null,
    page_no int not null,
    quote_text text not null,
    location_json json null,
    support_claim text not null,
    citation_label varchar(20) not null,
    constraint fk_qa_citations_message foreign key (message_id) references qa_messages (id) on delete cascade,
    constraint fk_qa_citations_paper foreign key (paper_id) references papers (id) on delete cascade,
    constraint fk_qa_citations_paragraph foreign key (paragraph_id) references paper_paragraphs (id) on delete cascade,
    constraint uq_qa_citations_message_label unique (message_id, citation_label)
);

create table retrieval_records (
    id bigint primary key auto_increment,
    message_id bigint not null,
    query varchar(4000) not null,
    top_k int not null,
    retrieved_paper_ids json not null,
    retrieved_paragraph_ids json not null,
    fallback_used boolean not null default false,
    created_at timestamp not null default current_timestamp,
    constraint fk_retrieval_records_message foreign key (message_id) references qa_messages (id) on delete cascade,
    constraint uq_retrieval_records_message unique (message_id)
);
