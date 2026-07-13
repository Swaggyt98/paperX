create table knowledge_bases (
    id bigint primary key auto_increment,
    owner_id bigint not null,
    name varchar(120) not null,
    research_area varchar(120) not null,
    description varchar(1000),
    tags_json json not null,
    visibility varchar(30) not null,
    domain varchar(120) not null,
    created_at timestamp not null default current_timestamp,
    updated_at timestamp not null default current_timestamp on update current_timestamp,
    constraint fk_knowledge_bases_owner foreign key (owner_id) references users (id),
    constraint uk_knowledge_bases_owner_name unique (owner_id, name)
);
