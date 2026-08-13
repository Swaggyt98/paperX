alter table qa_citations
    drop foreign key fk_qa_citations_paragraph,
    modify paragraph_id bigint null,
    add constraint fk_qa_citations_paragraph
        foreign key (paragraph_id) references paper_paragraphs (id) on delete set null;
