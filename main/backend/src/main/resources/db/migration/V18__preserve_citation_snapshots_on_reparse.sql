alter table qa_citations drop foreign key fk_qa_citations_paragraph;  
  
alter table qa_citations modify column paragraph_id bigint null;  
  
alter table qa_citations  
    add constraint fk_qa_citations_paragraph foreign key (paragraph_id) references paper_paragraphs (id) on delete set null;  
