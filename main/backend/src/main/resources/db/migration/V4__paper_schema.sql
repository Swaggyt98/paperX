create table papers (
    id bigint primary key auto_increment,
    knowledge_base_id bigint not null,
    owner_id bigint not null,
    original_filename varchar(255) not null,
    object_key varchar(500) not null,
    content_type varchar(120) not null,
    file_size bigint not null,
    status varchar(30) not null,
    created_at timestamp not null default current_timestamp,
    constraint fk_papers_knowledge_base foreign key (knowledge_base_id) references knowledge_bases (id),
    constraint fk_papers_owner foreign key (owner_id) references users (id)
);

create table paper_parse_tasks (
    id bigint primary key auto_increment,
    paper_id bigint not null,
    status varchar(30) not null,
    created_at timestamp not null default current_timestamp,
    constraint fk_paper_parse_tasks_paper foreign key (paper_id) references papers (id)
);
