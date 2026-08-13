create table paper_paragraphs (
    id bigint primary key auto_increment,
    paper_id bigint not null,
    page_no int not null,
    paragraph_index int not null,
    text text not null,
    location_json json null,
    token_count int null,
    chunk_id varchar(120) null,
    created_at timestamp not null default current_timestamp,
    constraint fk_paper_paragraphs_paper foreign key (paper_id) references papers (id),
    constraint uq_paper_paragraphs_position unique (paper_id, page_no, paragraph_index)
);
